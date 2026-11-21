package com.xjicloud.job;

import com.xjicloud.auth.UserAccount;
import com.xjicloud.common.BusinessException;
import com.xjicloud.job.dto.CreateDatasetRequest;
import com.xjicloud.job.dto.CreateDatasetResponse;
import com.xjicloud.job.dto.DatasetFileRequest;
import com.xjicloud.job.dto.JobResponse;
import com.xjicloud.job.dto.PresignedUploadItem;
import com.xjicloud.oss.OssStorageService;
import com.xjicloud.project.ProjectService;
import com.xjicloud.queue.RedisQueueService;
import com.xjicloud.sse.JobProgressSseService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class TrainingJobService {

    private static final Logger log = LoggerFactory.getLogger(TrainingJobService.class);

    private static final List<String> ALLOWED_IMAGE_TYPES = List.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp"
    );

    private final TrainingJobRepository trainingJobRepository;
    private final DatasetAssetRepository datasetAssetRepository;
    private final ProjectService projectService;
    private final OssStorageService ossStorageService;
    private final RedisQueueService redisQueueService;
    private final JobProgressSseService jobProgressSseService;

    public TrainingJobService(
            TrainingJobRepository trainingJobRepository,
            DatasetAssetRepository datasetAssetRepository,
            ProjectService projectService,
            OssStorageService ossStorageService,
            RedisQueueService redisQueueService,
            JobProgressSseService jobProgressSseService,
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactions
    ) {
        this.trainingJobRepository = trainingJobRepository;
        this.datasetAssetRepository = datasetAssetRepository;
        this.projectService = projectService;
        this.ossStorageService = ossStorageService;
        this.redisQueueService = redisQueueService;
        this.jobProgressSseService = jobProgressSseService;
        TrainingJobSchemaUpgrade.applyH2LegacyEvidenceBackfill(jdbcTemplate, transactions);
    }

    @Transactional
    public CreateDatasetResponse createDataset(UserAccount user, UUID projectId, CreateDatasetRequest request) {
        projectService.requireOwnedProject(user, projectId);
        validateFiles(request.files());

        UUID jobId = UUID.randomUUID();
        String inputPrefix = ossStorageService.buildDatasetPrefix(jobId);

        TrainingJob job = new TrainingJob();
        job.setId(jobId);
        job.setProjectId(projectId);
        job.setUserId(user.getId());
        job.setName(request.name().trim());
        job.setStatus(JobStatus.UPLOADING);
        job.setStage("upload");
        job.setMessage("等待图片上传");
        job.setInputOssPrefix(inputPrefix);
        job.setOutputOssKey(ossStorageService.buildOutputKey(jobId));
        trainingJobRepository.save(job);

        List<PresignedUploadItem> uploads = new ArrayList<>();
        for (DatasetFileRequest file : request.files()) {
            String ossKey = ossStorageService.buildDatasetImageKey(jobId, file.archivedName());
            String uploadUrl = ossStorageService.presignPutUrl(ossKey, file.contentType());
            uploads.add(new PresignedUploadItem(file.archivedName(), ossKey, uploadUrl, file.contentType()));

            DatasetAsset asset = new DatasetAsset();
            asset.setJobId(jobId);
            asset.setFileName(file.originalName());
            asset.setOssKey(ossKey);
            asset.setSizeBytes(file.sizeBytes());
            asset.setContentType(file.contentType());
            datasetAssetRepository.save(asset);
        }

        String manifestKey = inputPrefix + "manifest.json";
        String manifestUploadUrl = ossStorageService.presignPutUrl(manifestKey, "application/json");
        uploads.add(new PresignedUploadItem("manifest.json", manifestKey, manifestUploadUrl, "application/json"));

        return new CreateDatasetResponse(jobId, manifestUploadUrl, uploads);
    }

    @Transactional
    public JobResponse completeDataset(UserAccount user, UUID projectId, UUID jobId) {
        TrainingJob job = requireOwnedJob(user, projectId, jobId);
        if (job.getStatus() != JobStatus.UPLOADING) {
            throw new BusinessException("任务状态不允许完成上传");
        }

        job.setStatus(JobStatus.QUEUED);
        job.setProgress(0);
        job.setStage("queued");
        job.setMessage("已入队，等待算力容器");
        if (job.getDispatchAttempt() < 1) {
            job.setDispatchAttempt(1);
            job.setClientRequestId(UUID.randomUUID().toString());
        }
        job.setDispatchEnqueuedAt(Instant.now());
        job.setUpdatedAt(Instant.now());
        trainingJobRepository.save(job);

        redisQueueService.enqueue(jobId);
        publishProgress(job);
        return toResponse(job);
    }

    public List<JobResponse> listProjectJobs(UserAccount user, UUID projectId) {
        projectService.requireOwnedProject(user, projectId);
        return trainingJobRepository.findByProjectIdOrderByCreatedAtDesc(projectId).stream()
                .map(this::toResponse)
                .toList();
    }

    public JobResponse getJob(UserAccount user, UUID jobId) {
        TrainingJob job = requireOwnedJob(user, jobId);
        return toResponse(job);
    }

    public TrainingJob requireJob(UUID jobId) {
        return trainingJobRepository.findById(jobId)
                .orElseThrow(() -> new BusinessException("任务不存在", HttpStatus.NOT_FOUND));
    }

    public TrainingJob requireOwnedJob(UserAccount user, UUID jobId) {
        TrainingJob job = requireJob(jobId);
        if (!job.getUserId().equals(user.getId())) {
            throw new BusinessException("无权访问该任务", HttpStatus.FORBIDDEN);
        }
        projectService.requireOwnedProject(user, job.getProjectId());
        return job;
    }

    private TrainingJob requireOwnedJob(UserAccount user, UUID projectId, UUID jobId) {
        TrainingJob job = requireOwnedJob(user, jobId);
        if (!job.getProjectId().equals(projectId)) {
            throw new BusinessException("任务不属于该项目", HttpStatus.BAD_REQUEST);
        }
        return job;
    }

    private TrainingJob requireJobForUpdate(UUID jobId) {
        return trainingJobRepository.findForUpdateById(jobId)
                .orElseThrow(() -> new BusinessException("任务不存在", HttpStatus.NOT_FOUND));
    }

    @Transactional
    public void updateProgress(UUID jobId, JobStatus status, int progress, String stage, String message) {
        TrainingJob job = requireJob(jobId);
        job.setStatus(status);
        job.setProgress(progress);
        job.setStage(stage);
        job.setMessage(message);
        job.setUpdatedAt(Instant.now());
        trainingJobRepository.save(job);
        publishProgress(job);
    }

    @Transactional
    public void markRunning(UUID jobId, UUID workerId) {
        TrainingJob job = requireJob(jobId);
        job.setStatus(JobStatus.RUNNING);
        job.setWorkerId(workerId);
        job.setStage("training");
        job.setMessage("算力容器已开始训练");
        job.setUpdatedAt(Instant.now());
        trainingJobRepository.save(job);
        publishProgress(job);
    }

    @Transactional
    public JobResponse markCompleted(UUID jobId, String outputOssKey) {
        TrainingJob job = requireJob(jobId);
        job.setStatus(JobStatus.COMPLETED);
        job.setProgress(100);
        job.setStage("completed");
        job.setMessage("训练完成");
        job.setOutputOssKey(outputOssKey);
        job.setOutputDownloadUrl(ossStorageService.presignGetUrl(outputOssKey));
        job.setUpdatedAt(Instant.now());
        trainingJobRepository.save(job);
        publishProgress(job);
        return toResponse(job);
    }

    @Transactional
    public JobResponse markFailed(UUID jobId, String errorMessage) {
        TrainingJob job = requireJob(jobId);
        job.setStatus(JobStatus.FAILED);
        job.setStage("failed");
        job.setMessage("训练失败");
        job.setErrorMessage(errorMessage);
        job.setUpdatedAt(Instant.now());
        trainingJobRepository.save(job);
        publishProgress(job);
        return toResponse(job);
    }

    @Transactional
    public JobResponse retryJob(UUID jobId) {
        TrainingJob job = requireJobForUpdate(jobId);
        if (job.getStatus() != JobStatus.FAILED && job.getStatus() != JobStatus.CANCELLED && job.getStatus() != JobStatus.COMPLETED) {
            throw new BusinessException("仅已完成、失败或已取消的任务可重试");
        }
        if (job.isEciCancellationPending()) {
            throw new BusinessException("ECI 实例取消尚未收敛，暂不能重试");
        }
        if (job.isEciCleanupPending()) {
            throw new BusinessException("ECI 实例清理尚未确认，暂不能重试");
        }
        job.setStatus(JobStatus.QUEUED);
        job.setProgress(0);
        job.setStage("queued");
        job.setMessage("已重新入队");
        job.setErrorMessage(null);
        job.setOutputDownloadUrl(null);
        job.setWorkerId(null);
        job.setDispatchAttempt(job.getDispatchAttempt() + 1);
        job.setClientRequestId(UUID.randomUUID().toString());
        job.setEciTaskId(null);
        job.setDispatchClaimActive(false);
        job.setDispatchClaimToken(null);
        job.setDispatchClaimedAt(null);
        job.setDispatchRequestSentAt(null);
        job.setDispatchEnqueuedAt(Instant.now());
        job.setDispatchNextAttemptAt(null);
        job.setEciCancellationPending(false);
        job.setComputeStatus(null);
        job.setCloudStatus(null);
        job.setComputeStatusReason(null);
        job.setEciCleanupConfirmed(false);
        job.setUpdatedAt(Instant.now());
        trainingJobRepository.save(job);
        afterCommit(() -> redisQueueService.enqueue(jobId));
        publishProgress(job);
        return toResponse(job);
    }

    /** 取消任务并记录需要由调度器收敛的 ECI 取消意向。 */
    @Transactional
    public JobResponse cancelJob(UUID jobId) {
        TrainingJob job = requireJobForUpdate(jobId);
        if (job.getStatus() == JobStatus.COMPLETED) {
            throw new BusinessException("已完成的任务无法取消");
        }
        if (job.isEciCleanupPending()) {
            job.setEciCancellationPending(true);
        } else if (job.isEciCleanupConfirmed()) {
            job.setEciCancellationPending(false);
        }
        if (!job.isEciCancellationPending()) {
            job.setDispatchNextAttemptAt(null);
        }
        if (job.getStatus() != JobStatus.FAILED) {
            job.setStatus(JobStatus.CANCELLED);
            job.setStage("cancelled");
            job.setMessage(job.isEciCancellationPending() ? "正在取消 ECI 任务" : "任务已取消");
        }
        job.setUpdatedAt(Instant.now());
        trainingJobRepository.save(job);
        afterCommit(() -> {
            try {
                redisQueueService.remove(jobId);
            } catch (RuntimeException ex) {
                log.warn("Unable to remove cancelled training job {} from Redis queue ({})",
                        jobId, ex.getClass().getSimpleName());
            }
        });
        publishProgress(job);
        return toResponse(job);
    }

    /** 用户侧取消：校验所有权后复用取消逻辑 */
    @Transactional
    public JobResponse cancelOwnedJob(UserAccount user, UUID jobId) {
        requireOwnedJob(user, jobId);
        return cancelJob(jobId);
    }

    /** 用户侧删除记录：仅终态（完成/失败/已取消）可删除 */
    @Transactional
    public void deleteOwnedJob(UserAccount user, UUID jobId) {
        TrainingJob owned = requireOwnedJob(user, jobId);
        TrainingJob job = requireJobForUpdate(owned.getId());
        if (!job.getUserId().equals(user.getId())) {
            throw new BusinessException("无权访问该任务", HttpStatus.FORBIDDEN);
        }
        if (job.isEciCancellationPending() || job.isEciCleanupPending()) {
            throw new BusinessException("ECI 实例清理尚未确认，暂不能删除");
        }
        if (job.getStatus() == JobStatus.PENDING || job.getStatus() == JobStatus.UPLOADING
                || job.getStatus() == JobStatus.QUEUED || job.getStatus() == JobStatus.RUNNING) {
            throw new BusinessException("进行中的任务请先取消，再删除");
        }
        redisQueueService.remove(jobId);
        datasetAssetRepository.deleteByJobId(jobId);
        trainingJobRepository.delete(job);
    }

    public List<JobResponse> listAllJobs() {
        return trainingJobRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toResponse)
                .toList();
    }

    private void publishProgress(TrainingJob job) {
        TrainingJobProgress progress = TrainingJobProgress.from(job);
        afterCommit(() -> progress.publish(jobProgressSseService));
    }

    private void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    public JobResponse toResponse(TrainingJob job) {
        String downloadUrl = job.getOutputDownloadUrl();
        if (downloadUrl == null && job.getOutputOssKey() != null && job.getStatus() == JobStatus.COMPLETED) {
            downloadUrl = ossStorageService.presignGetUrl(job.getOutputOssKey());
        }
        return new JobResponse(
                job.getId(),
                job.getProjectId(),
                job.getDatasetId(),
                job.getName(),
                job.getName(),
                job.getStatus(),
                job.getProgress(),
                job.getStage(),
                job.getMessage(),
                downloadUrl,
                job.getErrorMessage(),
                job.getCreatedAt(),
                job.getUpdatedAt(),
                job.getComputeStatus(),
                job.getCloudStatus(),
                job.getComputeStatusReason(),
                job.isEciCancellationPending(),
                job.isEciCleanupPending()
        );
    }

    private void validateFiles(List<DatasetFileRequest> files) {
        for (DatasetFileRequest file : files) {
            String contentType = file.contentType().toLowerCase(Locale.ROOT);
            if (!ALLOWED_IMAGE_TYPES.contains(contentType)) {
                throw new BusinessException("不支持的图片类型: " + file.contentType());
            }
            String lowerName = file.archivedName().toLowerCase(Locale.ROOT);
            if (!lowerName.matches("\\d{4}\\.(jpg|jpeg|png|webp)")) {
                throw new BusinessException("归档文件名格式无效: " + file.archivedName());
            }
        }
    }
}
