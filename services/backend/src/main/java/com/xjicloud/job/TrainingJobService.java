package com.xjicloud.job;

import com.xjicloud.auth.UserAccount;
import com.xjicloud.common.BusinessException;
import com.xjicloud.job.dto.JobResponse;
import com.xjicloud.oss.OssStorageService;
import com.xjicloud.project.ProjectService;
import com.xjicloud.queue.RedisQueueService;
import com.xjicloud.sse.JobProgressSseService;
import java.time.Instant;
import java.util.List;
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

    private final TrainingJobRepository trainingJobRepository;
    private final ProjectService projectService;
    private final OssStorageService ossStorageService;
    private final RedisQueueService redisQueueService;
    private final JobProgressSseService jobProgressSseService;

    public TrainingJobService(
            TrainingJobRepository trainingJobRepository,
            ProjectService projectService,
            OssStorageService ossStorageService,
            RedisQueueService redisQueueService,
            JobProgressSseService jobProgressSseService,
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactions
    ) {
        this.trainingJobRepository = trainingJobRepository;
        this.projectService = projectService;
        this.ossStorageService = ossStorageService;
        this.redisQueueService = redisQueueService;
        this.jobProgressSseService = jobProgressSseService;
        TrainingJobSchemaUpgrade.applyH2LegacyEvidenceBackfill(jdbcTemplate, transactions);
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
        return retryJob(jobId, TrainingProvider.ALIYUN);
    }

    /** 重试：为数据集开启新的当前执行，并记录本次选择的云服务商。 */
    @Transactional
    public JobResponse retryJob(UUID jobId, TrainingProvider provider) {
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
        String executionId = UUID.randomUUID().toString();
        job.setClientRequestId(executionId);
        job.setProvider(provider);
        if (job.getDatasetId() != null) {
            // 新执行使用独立产物路径，旧执行的模型不再属于本次证据。
            job.setOutputOssKey(ossStorageService.buildOutputKey(
                    job.getProjectId(), job.getDatasetId(), jobId, executionId));
        }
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
                // 当前执行身份：开始或重试时生成，重试后与上一次不同
                job.getClientRequestId(),
                job.getProvider(),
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

}
