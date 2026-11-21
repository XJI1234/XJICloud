enum JobStatus {
  pending,
  uploading,
  queued,
  running,
  completed,
  failed,
  cancelled,
}

enum DatasetStatus { uploading, ready }

/// Project-scoped upload and its optional training job.
final class Dataset {
  const Dataset({
    required this.id,
    required this.projectId,
    required this.name,
    required this.status,
    required this.imageCount,
    required this.sizeBytes,
    required this.createdAt,
    required this.updatedAt,
    this.job,
  });
  final String id, projectId, name;
  final DatasetStatus status;
  final int imageCount, sizeBytes;
  final DateTime createdAt, updatedAt;
  final TrainingJob? job;

  /// Returns the same dataset with a freshly accepted training job.
  Dataset withJob(TrainingJob value) => Dataset(
    id: id,
    projectId: projectId,
    name: name,
    status: status,
    imageCount: imageCount,
    sizeBytes: sizeBytes,
    createdAt: createdAt,
    updatedAt: updatedAt,
    job: value,
  );
}

final class TrainingJob {
  const TrainingJob({
    required this.id,
    required this.projectId,
    required this.name,
    required this.status,
    required this.progress,
    this.stage = '',
    this.message = '',
    this.downloadUrl,
    this.errorMessage,
    this.computeStatus,
    this.cloudStatus,
    this.computeStatusReason,
    this.cancellationPending = false,
    this.cleanupPending = false,
    required this.createdAt,
    required this.updatedAt,
  });
  final String id, projectId, name, stage, message;
  final String? downloadUrl, errorMessage;

  /// ECI 云任务/实例投影，缺失为 null；不能覆盖业务 [status]。
  final String? computeStatus, cloudStatus, computeStatusReason;

  /// 取消仍在收敛；由服务端返回，不在按下按钮时本地伪造。
  final bool cancellationPending;

  /// 云资源清理尚未确认；不代表此刻应展示“正在清理云端资源”。
  final bool cleanupPending;
  final JobStatus status;
  final int progress;
  final DateTime createdAt, updatedAt;

  /// 合并 SSE 事件：缺失的可空字段不覆盖完整快照，产物/错误/创建时间始终保留。
  TrainingJob progressUpdate(JobProgress event) => TrainingJob(
    id: id,
    projectId: projectId,
    name: name,
    status: event.status,
    progress: event.progress,
    stage: event.stage,
    message: event.message,
    downloadUrl: downloadUrl,
    errorMessage: errorMessage,
    computeStatus: event.computeStatus ?? computeStatus,
    cloudStatus: event.cloudStatus ?? cloudStatus,
    computeStatusReason: event.computeStatusReason ?? computeStatusReason,
    cancellationPending: event.cancellationPending,
    cleanupPending: event.cleanupPending,
    createdAt: createdAt,
    updatedAt: event.updatedAt ?? updatedAt,
  );
}

final class JobProgress {
  const JobProgress({
    required this.jobId,
    required this.status,
    required this.progress,
    this.stage = '',
    this.message = '',
    this.computeStatus,
    this.cloudStatus,
    this.computeStatusReason,
    this.cancellationPending = false,
    this.cleanupPending = false,
    this.updatedAt,
  });
  final String jobId, stage, message;

  /// 与 REST 同名的 ECI 云状态字段；旧帧缺失时按 null / false 兼容。
  final String? computeStatus, cloudStatus, computeStatusReason;
  final bool cancellationPending, cleanupPending;

  /// 事件对应的服务端状态更新时间；旧帧缺失为 null，不覆盖既有时间。
  final DateTime? updatedAt;
  final JobStatus status;
  final int progress;
}
