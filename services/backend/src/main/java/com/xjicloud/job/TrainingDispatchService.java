package com.xjicloud.job;
import com.xjicloud.admin.EciManagerClient;
import com.xjicloud.admin.EciManagerTaskRequest;
import com.xjicloud.admin.EciManagerTaskResponse;
import com.xjicloud.admin.TrainingSettingsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.config.EciManagerProperties;
import com.xjicloud.common.BusinessException;
import com.xjicloud.oss.OssStorageService;
import com.xjicloud.queue.RedisQueueService;
import com.xjicloud.sse.JobProgressSseService;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
@Service
public class TrainingDispatchService {
    private static final Logger log = LoggerFactory.getLogger(TrainingDispatchService.class);
    private static final long QUEUE_WAIT_SECONDS = 1;
    private static final Duration CLAIM_LEASE = Duration.ofMinutes(2);
    private static final Duration RECOVERY_INTERVAL = Duration.ofSeconds(30);
    private static final Duration RETRY_BACKOFF = Duration.ofSeconds(30);
    private static final List<JobStatus> BOUND = List.of(
            JobStatus.QUEUED, JobStatus.RUNNING, JobStatus.COMPLETED, JobStatus.FAILED, JobStatus.CANCELLED);
    private final TrainingJobRepository jobs;
    private final DatasetAssetRepository assets;
    private final RedisQueueService queue;
    private final EciManagerClient eci;
    private final OssStorageService oss;
    private final EciManagerProperties properties;
    private final JobProgressSseService sse;
    private final ResourceLoader resources;
    private final TransactionTemplate tx;
    private final TrainingCloudDefaultsReader cloudDefaults;
    private final ObjectMapper snapshotMapper = new ObjectMapper();
    private TrainingSettingsService trainingSettingsService;
    private TrainingSettingsService settingsOverride;
    @Autowired(required = false)
    public void configureTrainingSettings(TrainingSettingsService service) { this.trainingSettingsService = service; }
    void setTrainingSettingsService(TrainingSettingsService service) { this.settingsOverride = service; }
    @Value("${training.clouds.autodl.max-steps:15000}")
    private int autodlMaxSteps = 15000;
    @Autowired
    public TrainingDispatchService(TrainingJobRepository jobs, DatasetAssetRepository assets,
            RedisQueueService queue, EciManagerClient eci, OssStorageService oss,
            EciManagerProperties properties, JobProgressSseService sse,
            Map<String, ResourceLoader> resourceLoaders, PlatformTransactionManager transactions,
            JdbcTemplate jdbcTemplate, TrainingCloudDefaultsReader cloudDefaults) {
        this(jobs, assets, queue, eci, oss, properties, sse,
                resourceLoaders.values().stream().filter(r -> !(r instanceof ApplicationContext)).findFirst()
                        .orElseGet(DefaultResourceLoader::new), new TransactionTemplate(transactions), cloudDefaults);
        TrainingJobSchemaUpgrade.applyH2LegacyEvidenceBackfill(jdbcTemplate, transactions);
    }
    TrainingDispatchService(TrainingJobRepository jobs, DatasetAssetRepository assets,
            RedisQueueService queue, EciManagerClient eci, OssStorageService oss, EciManagerProperties properties,
            JobProgressSseService sse, ResourceLoader resources, TransactionTemplate tx,
            TrainingCloudDefaultsReader cloudDefaults) {
        this.jobs = jobs; this.assets = assets; this.queue = queue; this.eci = eci; this.oss = oss;
        this.properties = properties; this.sse = sse; this.resources = resources; this.tx = tx;
        this.cloudDefaults = cloudDefaults;
    }
    public void dispatchNext() {
        UUID id = queue.dequeueBlocking(QUEUE_WAIT_SECONDS);
        if (id == null) return;
        if (!properties.hasApiKey()) {
            transact(() -> {
                TrainingJob job = locked(id);
                Instant now = Instant.now();
                if (dispatchable(job) && !blocked(job, now)) {
                    job.setDispatchEnqueuedAt(null);
                    job.setDispatchNextAttemptAt(now.plus(RETRY_BACKOFF));
                    job.setMessage(job.getStatus() == JobStatus.CANCELLED
                            ? "等待 eci-manager 配置以完成取消收敛" : "eci-manager 配置缺失，任务等待重试");
                    save(job, now);
                }
                return null;
            });
            return;
        }
        DispatchClaim claim = transact(() -> {
            TrainingJob job = locked(id);
            Instant now = Instant.now();
            if (!dispatchable(job) || blocked(job, now)) return null;
            Instant previousRequestSentAt = job.getDispatchRequestSentAt();
            if (job.getDispatchAttempt() < 1) job.setDispatchAttempt(1);
            if (job.getClientRequestId() == null || job.getClientRequestId().isBlank()) {
                job.setClientRequestId(UUID.randomUUID().toString());
            }
            String output = job.getOutputOssKey();
            if (output == null || output.isBlank()) {
                if (job.getDatasetId() == null) throw new IllegalStateException("训练任务缺少数据集");
                output = oss.buildOutputKey(job.getProjectId(), job.getDatasetId(), id, job.getClientRequestId());
                job.setOutputOssKey(output);
            }
            UUID token = UUID.randomUUID();
            job.setDispatchClaimActive(true); job.setDispatchClaimToken(token); job.setDispatchClaimedAt(now);
            job.setDispatchNextAttemptAt(null);
            save(job, now);
            List<String> inputs = assets.findByDatasetIdOrderByFileNameAsc(job.getDatasetId()).stream().map(DatasetAsset::getOssKey).toList();
            TrainingProvider provider = job.getProvider() == null ? TrainingProvider.ALIYUN : job.getProvider();
            return new DispatchClaim(id, job.getDispatchAttempt(), job.getClientRequestId(), token, inputs, output,
                    previousRequestSentAt, provider, job.getDispatchRequestSnapshot());
        });
        if (claim == null) return;
        if (claim.previousRequestSentAt() != null && claim.requestSnapshot() == null) {
            reconcileLegacyRequest(claim);
            return;
        }
        List<String> args;
        try {
            if (claim.requestSnapshot() != null) {
                args = List.of();
            } else {
            Resource resource = resources.getResource("classpath:3dgs-bootstrap.py");
            if (!resource.exists() || !resource.isReadable()) throw new IllegalStateException("3DGS bootstrap resource is unavailable");
            try (var input = resource.getInputStream()) {
                String encoded = Base64.getEncoder().encodeToString(input.readAllBytes());
                args = List.of("shell", "python3 -c 'import base64; exec(base64.b64decode(\"" + encoded + "\").decode())'");
            }
            }
        } catch (IOException | RuntimeException ex) {
            log.warn("Unable to load 3DGS bootstrap for training job {} ({})", id,
                    ex.getClass().getSimpleName());
            retry(claim, false);
            return;
        }
        EciManagerTaskRequest request;
        try {
            request = claim.requestSnapshot() == null ? buildTaskRequest(claim, args)
                    : snapshotMapper.readValue(claim.requestSnapshot(), EciManagerTaskRequest.class);
        } catch (IOException ex) {
            log.warn("Training dispatch defaults or request snapshot unavailable for job {} ({})", id, ex.getClass().getSimpleName());
            retry(claim, false, "训练配置或派发快照不可用，请检查服务日志");
            return;
        } catch (IllegalStateException | IllegalArgumentException | BusinessException ex) {
            log.warn("Training dispatch defaults unavailable for job {} ({})", id, ex.getClass().getSimpleName());
            retry(claim, false, claim.requestSnapshot() == null ? "默认配置不可用: " + ex.getMessage()
                    : "派发快照不可用，请检查服务日志");
            return;
        }
        TrainingJobProgress requestProgress = markCreateRequestSent(claim, request);
        if (requestProgress == null) return;
        requestProgress.publish(sse);
        EciManagerTaskResponse response;
        try {
            response = eci.createTask(request);
        } catch (RuntimeException ex) {
            log.warn("ECI dispatch failed for training job {} ({})", id, ex.getClass().getSimpleName());
            retry(claim, true);
            return;
        }
        if (response == null || response.id() == null || response.status() == null) { retry(claim, true); return; }
        DispatchResult result = transact(() -> {
            TrainingJob job = locked(claim.jobId());
            if (job == null || job.getDispatchAttempt() != claim.attempt()
                    || !claim.clientRequestId().equals(job.getClientRequestId())) return new DispatchResult(true, null);
            if (job.getEciTaskId() != null) {
                return job.getEciTaskId().equals(response.id())
                        ? new DispatchResult(false, null) : new DispatchResult(true, null);
            }
            if (!job.isDispatchClaimActive() || !claim.claimToken().equals(job.getDispatchClaimToken())
                    || !dispatchable(job)) return new DispatchResult(false, null);
            job.setEciTaskId(response.id()); job.setDispatchClaimActive(false); job.setDispatchClaimToken(null); job.setDispatchClaimedAt(null);
            job.setDispatchEnqueuedAt(null); job.setDispatchNextAttemptAt(null);
            applySnapshot(job, response);
            save(job, Instant.now());
            return new DispatchResult(false, TrainingJobProgress.from(job));
        });
        if (result != null && result.orphaned()) {
            try {
                eci.cancelTask(response.id());
            } catch (RuntimeException ex) {
                log.warn("Unable to cancel stale ECI task {} ({})", response.id(), ex.getClass().getSimpleName());
            }
        } else if (result != null && result.progress() != null) {
            result.progress().publish(sse);
        }
    }

    private void reconcileLegacyRequest(DispatchClaim claim) {
        EciManagerTaskResponse found;
        try { found = eci.getTaskByClientRequestId(claim.clientRequestId()); }
        catch (RuntimeException ex) {
            retry(claim, true, "历史派发请求缺少快照，暂无法确认云端任务，请人工核对");
            return;
        }
        if (found == null || found.id() == null || found.status() == null) {
            retry(claim, true, "历史派发请求缺少快照，暂无法确认云端任务，请人工核对");
            return;
        }
        TrainingJobProgress progress = transact(() -> {
            TrainingJob job = locked(claim.jobId());
            if (job == null || job.getDispatchAttempt() != claim.attempt()
                    || !claim.clientRequestId().equals(job.getClientRequestId()) || !job.isDispatchClaimActive()
                    || !claim.claimToken().equals(job.getDispatchClaimToken()) || !dispatchable(job)) return null;
            job.setEciTaskId(found.id());
            job.setDispatchClaimActive(false); job.setDispatchClaimToken(null); job.setDispatchClaimedAt(null);
            job.setDispatchEnqueuedAt(null); job.setDispatchNextAttemptAt(null);
            applySnapshot(job, found);
            save(job, Instant.now());
            return TrainingJobProgress.from(job);
        });
        if (progress != null) progress.publish(sse);
    }
    public void recoverPendingJobs() {
        List<TrainingJob> candidates = new ArrayList<>(jobs.findByStatusIn(List.of(JobStatus.QUEUED))); candidates.addAll(jobs.findByEciCancellationPendingTrueAndEciTaskIdIsNull());
        for (TrainingJob job : candidates) {
            UUID id = job.getId();
            boolean enqueue = transact(() -> {
                TrainingJob current = locked(id);
                Instant now = Instant.now();
                if (!dispatchable(current)) return false;
                if (current.isDispatchClaimActive()) {
                    if (current.getDispatchClaimedAt() != null && current.getDispatchClaimedAt().isAfter(now.minus(CLAIM_LEASE))) return false;
                    current.setDispatchClaimActive(false); current.setDispatchClaimToken(null); current.setDispatchClaimedAt(null);
                }
                if (current.getDispatchNextAttemptAt() != null && current.getDispatchNextAttemptAt().isAfter(now)) {
                    save(current, now); return false;
                }
                if (current.getDispatchAttempt() < 1) current.setDispatchAttempt(1);
                if (current.getClientRequestId() == null || current.getClientRequestId().isBlank()) {
                    current.setClientRequestId(UUID.randomUUID().toString());
                }
                if (current.getDispatchEnqueuedAt() != null && current.getDispatchEnqueuedAt().isAfter(now.minus(RECOVERY_INTERVAL))) {
                    save(current, now); return false;
                }
                current.setDispatchEnqueuedAt(now);
                save(current, now);
                return true;
            });
            if (enqueue) queue.enqueue(id);
        }
    }
    private void reportPollFailure(TrainingJob snapshot, UUID taskId) {
        transact(() -> {
            TrainingJob job = locked(snapshot.getId());
            if (job != null && matchesSnapshot(job, snapshot, taskId) && !job.isEciCleanupConfirmed()) {
                String reason = "训练管理器请求失败，正在重试。请检查管理器健康状态和接口密钥";
                if (!reason.equals(job.getComputeStatusReason())) {
                    job.setComputeStatusReason(reason);
                    save(job, Instant.now());
                }
            }
            return null;
        });
    }

    public void pollBoundJobs() {
        for (TrainingJob snapshot : jobs.findByEciTaskIdNotNullAndStatusIn(BOUND)) {
            UUID taskId = snapshot.getEciTaskId();
            if (snapshot.isEciCleanupConfirmed() && snapshot.getStatus() != JobStatus.QUEUED
                    && snapshot.getStatus() != JobStatus.RUNNING) continue;
            EciManagerTaskResponse response;
            try {
                response = snapshot.isEciCancellationPending()
                        ? eci.cancelTask(taskId)
                        : eci.getTask(taskId);
            } catch (RuntimeException ex) {
                if (!snapshot.isEciCancellationPending()) {
                    reportPollFailure(snapshot, taskId);
                    log.warn("ECI status poll failed for training job {} ({})", snapshot.getId(),
                            ex.getClass().getSimpleName());
                    continue;
                }
                try {
                    response = eci.getTask(taskId);
                } catch (RuntimeException readFailure) {
                    reportPollFailure(snapshot, taskId);
                    log.warn("Unable to confirm cancellation for ECI task {} (cancel={}, get={})", taskId,
                            ex.getClass().getSimpleName(), readFailure.getClass().getSimpleName());
                    continue;
                }
            }
            if (response == null || response.id() == null || !taskId.equals(response.id())
                    || response.status() == null) continue;
            EciManagerTaskResponse polledResponse = response;
            TrainingJobProgress progress = transact(() -> {
                TrainingJob job = locked(snapshot.getId());
                if (job == null || !matchesSnapshot(job, snapshot, taskId)) return null;
                var before = TrainingJobProgress.from(job);
                boolean confirmed = job.isEciCleanupConfirmed();
                applySnapshot(job, polledResponse);
                if (job.getStatus() == JobStatus.CANCELLED && confirmed == job.isEciCleanupConfirmed()
                        && before.equals(TrainingJobProgress.from(job))) return null;
                save(job, Instant.now());
                return TrainingJobProgress.from(job);
            });
            if (progress != null) progress.publish(sse);
        }
    }
    /** 按 job 的 provider 组装请求：阿里云用 ECI 规格默认值，AutoDL 用官方 container_template 默认值。 */
    private EciManagerTaskRequest buildTaskRequest(DispatchClaim claim, List<String> args) {
        TrainingSettingsService service = settingsOverride != null ? settingsOverride : trainingSettingsService;
        if (service != null && (settingsOverride != null || "database".equals(service.view().source()))) {
            var settings = service.get();
            service.validateProvider(settings, claim.provider());
            return buildConfiguredRequest(claim, args, settings);
        }
        String name = "training-" + claim.jobId().toString().substring(0, 8) + "-" + claim.attempt();
        if (claim.provider() == TrainingProvider.AUTODL && autodlMaxSteps <= 0) {
            throw new IllegalArgumentException("AutoDL 默认配置非法: max-steps 必须大于 0");
        }
        Map<String, String> env = Map.of("ROOT_DIR", "/data", "BUILDING", "job-" + claim.jobId(),
                "MAX_STEPS", claim.provider() == TrainingProvider.AUTODL ? Integer.toString(autodlMaxSteps) : "15000",
                "DATA_FACTOR", "1", "PACKED", "1", "ANTIALIASED", "1",
                "MAX_LONG_EDGE", "2048", "EXPECTED_DRIVER_MAJOR", "550");
        EciManagerTaskRequest.Storage storage =
                new EciManagerTaskRequest.Storage("keys", claim.inputKeys(), claim.outputOssKey());
        if (claim.provider() == TrainingProvider.AUTODL) {
            TrainingCloudDefaultsReader.AutodlDefaults defaults = cloudDefaults.autodl();
            return new EciManagerTaskRequest(name, defaults.imageUuid(),
                    List.of("/opt/3dgs/docker/entrypoint.sh"), args, null, null, null, null, null, null,
                    "Never", defaults.maxRuntimeSeconds(), env, claim.clientRequestId(), storage,
                    TrainingProvider.AUTODL.name(),
                    new EciManagerTaskRequest.Autodl(defaults.imageUuid(), defaults.gpuNameSet(),
                            defaults.cudaVersion(), defaults.gpuCount(), defaults.cpuNumFrom(), defaults.cpuNumTo(),
                            defaults.memorySizeFromGiB(), defaults.memorySizeToGiB(), defaults.priceFromMilli(),
                            defaults.priceToMilli(), defaults.deploymentType(), defaults.reuseContainer()));
        }
        if (properties.trainingImage().isBlank()) {
            throw new IllegalStateException("ECI 训练镜像未配置（XJICLOUD_ECI_MANAGER_TRAINING_IMAGE）");
        }
        TrainingCloudDefaultsReader.AliyunDefaults defaults = cloudDefaults.aliyun();
        return new EciManagerTaskRequest(name, properties.trainingImage().trim(),
                List.of("/opt/3dgs/docker/entrypoint.sh"), args, defaults.cpu(), defaults.memoryGib(),
                defaults.gpu(), defaults.instanceType(), blankToNull(defaults.imageSnapshotId()),
                defaults.shmSize(), "Never", defaults.maxRuntimeSeconds(), env, claim.clientRequestId(), storage,
                "ECI", null);
    }

    private EciManagerTaskRequest buildConfiguredRequest(DispatchClaim claim, List<String> args,
            TrainingSettingsService.Settings settings) {
        String name = "training-" + claim.jobId().toString().substring(0, 8) + "-" + claim.attempt();
        Map<String, String> env = Map.of("ROOT_DIR", "/data", "BUILDING", "job-" + claim.jobId(),
                "MAX_STEPS", Integer.toString(claim.provider() == TrainingProvider.AUTODL
                        ? settings.autodl().maxSteps() : settings.maxSteps()), "DATA_FACTOR", "1", "PACKED", "1",
                "ANTIALIASED", "1", "MAX_LONG_EDGE", "2048", "EXPECTED_DRIVER_MAJOR", "550");
        var storage = new EciManagerTaskRequest.Storage("keys", claim.inputKeys(), claim.outputOssKey());
        if (claim.provider() == TrainingProvider.AUTODL) {
            var d = settings.autodl();
            return new EciManagerTaskRequest(name, d.imageUuid(), List.of("/opt/3dgs/docker/entrypoint.sh"),
                    args, null, null, null, null, null, null, "Never", d.maxRuntimeSeconds(), env,
                    claim.clientRequestId(), storage, "AUTODL", new EciManagerTaskRequest.Autodl(d.imageUuid(),
                    d.gpuNameSet(), d.cudaVersion(), d.gpuCount(), d.cpuNumFrom(), d.cpuNumTo(),
                    d.memorySizeFromGib(), d.memorySizeToGib(), d.priceFromMilli(), d.priceToMilli(),
                    d.deploymentType(), d.reuseContainer()));
        }
        var a = settings.aliyun();
        return new EciManagerTaskRequest(name, a.image(), List.of("/opt/3dgs/docker/entrypoint.sh"), args,
                a.cpu(), a.memoryGib(), a.gpu(), a.instanceType(), blankToNull(a.imageSnapshotId()),
                a.shmSizeGib() + "Gi", "Never", a.maxRuntimeSeconds(), env, claim.clientRequestId(), storage,
                "ECI", null);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private void retry(DispatchClaim claim, boolean requestMayHaveBeenAccepted) {
        retry(claim, requestMayHaveBeenAccepted, null);
    }

    private void retry(DispatchClaim claim, boolean requestMayHaveBeenAccepted, String reason) {
        transact(() -> {
            TrainingJob job = locked(claim.jobId());
            if (job == null || job.getDispatchAttempt() != claim.attempt()
                    || !claim.clientRequestId().equals(job.getClientRequestId()) || !job.isDispatchClaimActive()
                    || !claim.claimToken().equals(job.getDispatchClaimToken())) return null;
            Instant now = Instant.now();
            job.setDispatchClaimActive(false); job.setDispatchClaimToken(null);
            if (!requestMayHaveBeenAccepted) {
                job.setDispatchClaimedAt(null);
                job.setDispatchRequestSentAt(claim.previousRequestSentAt());
                if (claim.previousRequestSentAt() == null) job.setEciCancellationPending(false);
            }
            job.setDispatchEnqueuedAt(null);
            boolean retry = dispatchable(job);
            job.setDispatchNextAttemptAt(retry ? now.plus(RETRY_BACKOFF) : null);
            if (retry) job.setMessage(reason != null ? reason : job.getStatus() == JobStatus.CANCELLED
                    ? "正在确认并取消云端任务" : "派发暂不可用，稍后重试");
            save(job, now);
            return null;
        });
    }
    private TrainingJobProgress markCreateRequestSent(DispatchClaim claim, EciManagerTaskRequest request) {
        final String serialized;
        try { serialized = snapshotMapper.writeValueAsString(request); }
        catch (IOException ex) { throw new IllegalStateException("无法保存派发请求", ex); }
        return transact(() -> {
            TrainingJob job = locked(claim.jobId());
            if (job == null || job.getDispatchAttempt() != claim.attempt()
                    || !claim.clientRequestId().equals(job.getClientRequestId())
                    || !job.isDispatchClaimActive() || !claim.claimToken().equals(job.getDispatchClaimToken())) {
                return null;
            }
            if (!dispatchable(job)) {
                job.setDispatchClaimActive(false);
                job.setDispatchClaimToken(null);
                job.setDispatchClaimedAt(null);
                save(job, Instant.now());
                return null;
            }
            job.setDispatchRequestSentAt(Instant.now());
            job.setDispatchRequestSnapshot(serialized);
            save(job, Instant.now());
            return TrainingJobProgress.from(job);
        });
    }
    private boolean matchesSnapshot(TrainingJob job, TrainingJob snapshot, UUID taskId) {
        return taskId.equals(job.getEciTaskId())
                && job.getDispatchAttempt() == snapshot.getDispatchAttempt()
                && Objects.equals(job.getClientRequestId(), snapshot.getClientRequestId());
    }
    private void applySnapshot(TrainingJob job, EciManagerTaskResponse response) {
        String computeStatus = response.status().toUpperCase(java.util.Locale.ROOT);
        boolean locallyCancelled = job.getStatus() == JobStatus.CANCELLED;
        boolean locallyFailed = job.getStatus() == JobStatus.FAILED;
        boolean locallyCompleted = job.getStatus() == JobStatus.COMPLETED;
        boolean locallyRunning = job.getStatus() == JobStatus.RUNNING;
        boolean cancellationPending = job.isEciCancellationPending();

        job.setComputeStatus(response.status());
        job.setCloudStatus(response.cloudStatus());
        String reason = nonBlank(response.statusReason()) ? response.statusReason() : null;
        job.setComputeStatusReason(reason);
        if (response.cleanupConfirmed()) job.setEciCleanupConfirmed(true);
        if (job.isEciCleanupConfirmed()) job.setEciCancellationPending(false);

        if (locallyCancelled) {
            markCancelled(job, job.isEciCancellationPending() ? "正在确认云资源清理" : "任务已取消");
            return;
        }
        if (locallyFailed) {
            job.setStage("failed");
            job.setMessage("训练失败");
            if ("FAILED".equals(computeStatus)) {
                job.setErrorMessage(nonBlank(reason) ? reason : "训练失败");
            }
            return;
        }
        if (locallyCompleted) return;

        switch (computeStatus) {
            case "RUNNING" -> {
                job.setStatus(JobStatus.RUNNING);
                job.setStage("training");
                job.setMessage("算力容器已开始训练");
            }
            case "SUCCEEDED" -> {
                // 本次执行正常退出还不够：云资源清理未确认时不得显示最终成功。
                if (!job.isEciCleanupConfirmed()) {
                    job.setStage("cleaning");
                    job.setMessage("训练结束，正在确认云资源清理");
                    return;
                }
                job.setStatus(JobStatus.COMPLETED);
                job.setProgress(100);
                job.setStage("completed");
                job.setMessage("训练完成");
                if (job.getOutputOssKey() != null) {
                    job.setOutputDownloadUrl(oss.presignGetUrl(job.getOutputOssKey()));
                }
            }
            case "FAILED" -> {
                job.setStatus(JobStatus.FAILED);
                job.setStage("failed");
                job.setMessage("训练失败");
                job.setErrorMessage(nonBlank(reason) ? reason : "训练失败");
            }
            case "CANCELLED" -> {
                markCancelled(job, job.isEciCancellationPending() ? "正在确认云资源清理" : "任务已取消");
            }
            case "QUEUED", "PENDING", "STARTING" -> {
                if (cancellationPending) {
                    markCancelled(job, "正在取消 ECI 任务");
                } else if (locallyRunning) {
                    return;
                } else {
                    job.setStatus(JobStatus.QUEUED);
                    job.setStage("STARTING".equals(computeStatus) ? "starting" : "queued");
                    job.setMessage("STARTING".equals(computeStatus)
                            ? (nonBlank(reason) ? reason : "算力实例正在启动")
                            : "已入队，等待算力容器");
                }
            }
            default -> {
                if (cancellationPending) {
                    markCancelled(job, "正在确认云资源清理");
                } else if (job.getStatus() != JobStatus.RUNNING) {
                    job.setStatus(JobStatus.QUEUED);
                    job.setStage("starting");
                    job.setMessage(nonBlank(reason) ? reason : "正在确认云端任务状态");
                }
            }
        }
    }
    private boolean nonBlank(String value) {
        return value != null && !value.isBlank();
    }
    private void markCancelled(TrainingJob job, String message) {
        job.setStatus(JobStatus.CANCELLED);
        job.setStage("cancelled");
        job.setMessage(message);
    }
    private boolean dispatchable(TrainingJob job) {
        return job != null && job.getEciTaskId() == null && ((job.getStatus() == JobStatus.QUEUED && !job.isEciCancellationPending())
                || (job.getStatus() == JobStatus.CANCELLED && job.isEciCancellationPending()));
    }
    private boolean blocked(TrainingJob job, Instant now) {
        return (job.getDispatchNextAttemptAt() != null && job.getDispatchNextAttemptAt().isAfter(now))
                || (job.isDispatchClaimActive() && job.getDispatchClaimedAt() != null && job.getDispatchClaimedAt().isAfter(now.minus(CLAIM_LEASE)));
    }
    private TrainingJob locked(UUID id) { return tx == null ? jobs.findById(id).orElse(null) : jobs.findForUpdateById(id).orElse(null); }
    private void save(TrainingJob job, Instant now) { job.setUpdatedAt(now); jobs.save(job); }
    private <T> T transact(Supplier<T> action) { return tx == null ? action.get() : tx.execute(status -> action.get()); }
    private record DispatchResult(boolean orphaned, TrainingJobProgress progress) { }
    private record DispatchClaim(UUID jobId, int attempt, String clientRequestId, UUID claimToken,
            List<String> inputKeys, String outputOssKey, Instant previousRequestSentAt,
            TrainingProvider provider, String requestSnapshot) { }
}
