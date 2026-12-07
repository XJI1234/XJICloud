import 'training_job.dart';

/// 活跃业务状态：还在排队、上传或训练。
const activeJobStatuses = {
  JobStatus.pending,
  JobStatus.uploading,
  JobStatus.queued,
  JobStatus.running,
};

bool isActiveJob(JobStatus status) => activeJobStatuses.contains(status);

/// 活动且未在取消中才可再次取消（对齐 web2 canCancelJob）。
bool canCancelJob(TrainingJob job) =>
    isActiveJob(job.status) && !job.cancellationPending;

/// 终态且取消/清理均已收敛才可删除（对齐 web2 canDeleteJob）。
bool canDeleteJob(TrainingJob job) =>
    !isActiveJob(job.status) && !job.cancellationPending && !job.cleanupPending;

/// 需要持续观察：活动，或取消/清理仍待收敛（对齐 web2 shouldWatchJob）。
bool shouldWatchJob(TrainingJob job) =>
    isActiveJob(job.status) || job.cancellationPending || job.cleanupPending;

/// 展示“正在清理云端资源”：清理未确认且已接受取消或已终态（对齐 web2）。
bool isCleanupPending(TrainingJob job) =>
    job.cleanupPending && (job.cancellationPending || !isActiveJob(job.status));

enum ComputeStatusCategory {
  waiting,
  starting,
  running,
  succeeded,
  failed,
  cancelled,
}

/// 云任务/实例状态分类：先 computeStatus 后 cloudStatus，只做大小写转换。
ComputeStatusCategory? computeStatusCategory(
  String? computeStatus,
  String? cloudStatus,
) {
  for (final candidate in [computeStatus, cloudStatus]) {
    switch (candidate?.toUpperCase()) {
      case 'PENDING' ||
          'QUEUED' ||
          'CREATE_PENDING' ||
          'WAITING' ||
          'WAITING_FOR_CREATE':
        return ComputeStatusCategory.waiting;
      case 'STARTING' || 'CREATING' || 'PROVISIONING':
        return ComputeStatusCategory.starting;
      case 'RUNNING' || 'ACTIVE':
        return ComputeStatusCategory.running;
      case 'SUCCEEDED':
        return ComputeStatusCategory.succeeded;
      case 'FAILED':
        return ComputeStatusCategory.failed;
      case 'CANCELLED':
        return ComputeStatusCategory.cancelled;
    }
  }
  return null;
}
