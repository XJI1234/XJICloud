package com.xjicloud.job;

import com.xjicloud.auth.UserAccount;
import com.xjicloud.admin.TrainingSettingsService;
import com.xjicloud.common.BusinessException;
import com.xjicloud.job.dto.*;
import com.xjicloud.oss.OssStorageService;
import com.xjicloud.project.ProjectService;
import com.xjicloud.queue.RedisQueueService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Coordinates dataset upload and explicit training. */
@Service
public class DatasetService {
    private final DatasetRepository datasets;
    private final DatasetAssetRepository assets;
    private final TrainingJobRepository jobs;
    private final TrainingJobService jobService;
    private final ProjectService projects;
    private final OssStorageService oss;
    private final RedisQueueService queue;
    private TrainingSettingsService settings;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void configureTrainingSettings(TrainingSettingsService settings) { this.settings = settings; }

    public DatasetService(DatasetRepository datasets, DatasetAssetRepository assets, TrainingJobRepository jobs,
            TrainingJobService jobService, ProjectService projects, OssStorageService oss, RedisQueueService queue) {
        this.datasets = datasets; this.assets = assets; this.jobs = jobs; this.jobService = jobService;
        this.projects = projects; this.oss = oss; this.queue = queue;
    }

    /** Creates upload metadata without creating or queuing a job. */
    @Transactional
    public CreateDatasetResponse create(UserAccount user, UUID projectId, CreateDatasetRequest request) {
        projects.requireOwnedProjectForUpdate(user, projectId);
        Dataset dataset = new Dataset();
        dataset.id = UUID.randomUUID(); dataset.projectId = projectId; dataset.name = request.name().trim();
        dataset.ossPrefix = oss.buildDatasetPrefix(projectId, dataset.id); dataset.status = "UPLOADING";
        dataset.imageCount = request.files().size(); dataset.sizeBytes = request.files().stream().mapToLong(DatasetFileRequest::sizeBytes).sum();
        dataset.createdAt = Instant.now(); dataset.updatedAt = dataset.createdAt;
        datasets.save(dataset);
        List<PresignedUploadItem> uploads = new ArrayList<>();
        for (DatasetFileRequest file : request.files()) {
            if (!List.of("image/jpeg", "image/jpg", "image/png", "image/webp").contains(file.contentType().toLowerCase(Locale.ROOT))
                    || !file.archivedName().toLowerCase(Locale.ROOT).matches("\\d{4}\\.(jpg|jpeg|png|webp)")) {
                throw new BusinessException("不支持的图片类型或归档文件名");
            }
            String key = oss.buildDatasetImageKey(projectId, dataset.id, file.archivedName());
            uploads.add(new PresignedUploadItem(file.archivedName(), key, oss.presignPutUrl(key, file.contentType()), file.contentType()));
            DatasetAsset asset = new DatasetAsset();
            asset.setDatasetId(dataset.id); asset.setFileName(file.originalName());
            asset.setOssKey(key); asset.setSizeBytes(file.sizeBytes()); asset.setContentType(file.contentType());
            assets.save(asset);
        }
        String manifest = oss.presignPutUrl(dataset.ossPrefix + "manifest.json", "application/json");
        return new CreateDatasetResponse(dataset.id, manifest, uploads);
    }

    /** Marks an uploaded dataset ready without starting training. */
    @Transactional
    public Row complete(UserAccount user, UUID id) {
        Dataset dataset = owned(user, id);
        if (!dataset.status.equals("UPLOADING")) throw new BusinessException("数据集状态不允许完成上传");
        dataset.status = "READY"; dataset.updatedAt = Instant.now(); datasets.save(dataset);
        return row(dataset);
    }

    /** Lists a project's datasets and their optional job. */
    @Transactional(readOnly = true)
    public List<Row> list(UserAccount user, UUID projectId) {
        projects.requireOwnedProject(user, projectId);
        return datasets.findByProjectIdOrderByCreatedAtDesc(projectId).stream().map(this::row).toList();
    }

    /** Starts or restarts one job with the default provider while holding the dataset lock. */
    @Transactional
    public JobResponse start(UserAccount user, UUID id) {
        return start(user, id, null);
    }

    /** 开始或重试训练：每次调用只为数据集建立唯一的当前执行，并记录本次选择的云服务商。 */
    @Transactional
    public JobResponse start(UserAccount user, UUID id, TrainingProvider provider) {
        Dataset dataset = owned(user, id);
        if (!dataset.status.equals("READY")) throw new BusinessException("数据集尚未就绪");
        provider = settings == null ? (provider == null ? TrainingProvider.ALIYUN : provider)
                : settings.resolveProvider(settings.get(), provider);
        TrainingJob job = jobs.findByDatasetId(id).orElse(null);
        if (job != null) {
            requireCurrentExecutionFinished(job);
            return jobService.retryJob(job.getId(), provider);
        }
        job = new TrainingJob(); job.setId(UUID.randomUUID()); job.setDatasetId(id); job.setProjectId(dataset.projectId);
        job.setUserId(user.getId()); job.setName(dataset.name); job.setProvider(provider); job.setStatus(JobStatus.QUEUED);
        job.setStage("queued"); job.setMessage("已入队，等待算力容器"); job.setDispatchAttempt(1);
        job.setClientRequestId(UUID.randomUUID().toString()); job.setDispatchEnqueuedAt(Instant.now());
        job.setOutputOssKey(oss.buildOutputKey(dataset.projectId, id, job.getId(), job.getClientRequestId()));
        jobs.save(job);
        UUID jobId = job.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { queue.enqueue(jobId); }
        });
        return jobService.toResponse(job);
    }

    /** Removes cloud objects before deleting the dataset and its metadata. */
    @Transactional
    public void delete(UserAccount user, UUID id) {
        Dataset dataset = owned(user, id);
        TrainingJob job = jobs.findForUpdateByDatasetId(id).orElse(null);
        requireDeletable(job);
        try {
            oss.deletePrefix(oss.buildDatasetPrefix(dataset.projectId, dataset.id));
        } catch (RuntimeException ex) {
            throw new BusinessException("云端数据清理失败，请重试", HttpStatus.SERVICE_UNAVAILABLE);
        }
        assets.deleteByDatasetId(id);
        if (job != null) jobs.delete(job);
        datasets.delete(dataset);
    }

    /** 当前执行仍在排队或运行时，再次开始训练必须被拒绝，而不是形成第二个并行执行。 */
    private static void requireCurrentExecutionFinished(TrainingJob job) {
        if (job.getStatus() != JobStatus.COMPLETED && job.getStatus() != JobStatus.FAILED
                && job.getStatus() != JobStatus.CANCELLED) {
            throw new BusinessException("该数据集已有进行中的训练，请先等待完成或取消后再开始", HttpStatus.CONFLICT);
        }
    }

    /** Rejects deletion while training or cloud cleanup remains active. */
    public static void requireDeletable(TrainingJob job) {
        if (job != null && (job.getStatus() == JobStatus.QUEUED || job.getStatus() == JobStatus.RUNNING
                || job.getStatus() == JobStatus.PENDING || job.isEciCancellationPending() || job.isEciCleanupPending())) {
            throw new BusinessException("训练进行中或云端资源尚未清理，请先停止并等待清理完成", HttpStatus.CONFLICT);
        }
    }

    /** Locks project before dataset to serialize creation, training and deletion. */
    private Dataset owned(UserAccount user, UUID id) {
        Dataset snapshot = datasets.findById(id).orElseThrow(() -> new BusinessException("数据集不存在", HttpStatus.NOT_FOUND));
        projects.requireOwnedProjectForUpdate(user, snapshot.projectId);
        return datasets.findForUpdate(id).orElseThrow(() -> new BusinessException("数据集不存在", HttpStatus.NOT_FOUND));
    }

    /** Projects a dataset and its optional training summary. */
    private Row row(Dataset dataset) {
        JobResponse job = jobs.findByDatasetId(dataset.id).map(jobService::toResponse).orElse(null);
        return new Row(dataset.id, dataset.projectId, dataset.name, dataset.status, dataset.imageCount,
                dataset.sizeBytes, dataset.createdAt, dataset.updatedAt, job);
    }
    public record Row(UUID id, UUID projectId, String name, String status, int imageCount, long sizeBytes,
            Instant createdAt, Instant updatedAt, JobResponse job) { }
}
