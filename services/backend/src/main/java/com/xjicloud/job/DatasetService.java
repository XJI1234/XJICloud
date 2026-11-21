package com.xjicloud.job;

import com.xjicloud.auth.UserAccount;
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

    /** Starts or restarts one job while holding the dataset lock. */
    @Transactional
    public JobResponse start(UserAccount user, UUID id) {
        Dataset dataset = owned(user, id);
        if (!dataset.status.equals("READY")) throw new BusinessException("数据集尚未就绪");
        TrainingJob job = jobs.findByDatasetId(id).orElse(null);
        if (job != null) return jobService.retryJob(job.getId());
        job = new TrainingJob(); job.setId(UUID.randomUUID()); job.setDatasetId(id); job.setProjectId(dataset.projectId);
        job.setUserId(user.getId()); job.setName(dataset.name); job.setStatus(JobStatus.QUEUED);
        job.setStage("queued"); job.setMessage("已入队，等待算力容器"); job.setDispatchAttempt(1);
        job.setClientRequestId(UUID.randomUUID().toString()); job.setDispatchEnqueuedAt(Instant.now());
        job.setOutputOssKey(oss.buildOutputKey(dataset.projectId, id, job.getId()));
        jobs.save(job);
        UUID jobId = job.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { queue.enqueue(jobId); }
        });
        return jobService.toResponse(job);
    }

    /** Verifies dataset ownership and serializes concurrent mutations. */
    private Dataset owned(UserAccount user, UUID id) {
        Dataset dataset = datasets.findForUpdate(id).orElseThrow(() -> new BusinessException("数据集不存在", HttpStatus.NOT_FOUND));
        projects.requireOwnedProject(user, dataset.projectId);
        return dataset;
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
