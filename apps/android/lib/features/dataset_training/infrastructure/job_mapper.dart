import '../domain/training_job.dart';
import '../domain/training_job_repository.dart';

abstract final class JobMapper {
  static final _id = RegExp(
    r'^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$',
  );
  static bool validId(String id) => _id.hasMatch(id);
  static JobStatus status(Object? value) {
    if (value is! String) throw const FormatException('status');
    return JobStatus.values.firstWhere(
      (s) => s.name.toUpperCase() == value,
      orElse: () => throw const FormatException('status'),
    );
  }

  static String text(Object? value, {bool optional = false}) {
    if (value == null && optional) return '';
    if (value is! String || value.length > 16384) {
      throw const FormatException('text');
    }
    return value;
  }

  /// 云状态文本：缺失或显式 null 保持 null，类型错误与超长按协议错误拒绝。
  static String? cloudText(Object? value) => value == null ? null : text(value);

  /// 云状态布尔：缺失或显式 null 归一化为 false，其它非 bool 一律拒绝。
  static bool flag(Object? value) {
    if (value == null) return false;
    if (value is! bool) throw const FormatException('flag');
    return value;
  }

  /// SSE 可空时间：缺失或 null 允许，出现时必须可解析。
  static DateTime? optionalTime(Object? value) {
    if (value == null) return null;
    final parsed = DateTime.tryParse(text(value));
    if (parsed == null) throw const FormatException('time');
    return parsed;
  }

  /// Maps a dataset row while preserving its optional training job.
  static Dataset dataset(Object? data) {
    if (data is! Map<String, dynamic> ||
        data['id'] is! String ||
        !validId(data['id']) ||
        data['projectId'] is! String ||
        !validId(data['projectId']) ||
        data['imageCount'] is! int ||
        data['sizeBytes'] is! int ||
        data['imageCount'] < 0 ||
        data['sizeBytes'] < 0) {
      throw const FormatException('dataset');
    }
    final created = DateTime.tryParse(text(data['createdAt']));
    final updated = DateTime.tryParse(text(data['updatedAt']));
    final status = switch (data['status']) {
      'UPLOADING' => DatasetStatus.uploading,
      'READY' => DatasetStatus.ready,
      _ => throw const FormatException('dataset status'),
    };
    if (created == null || updated == null) throw const FormatException('time');
    final jobValue = data['job'] == null ? null : job(data['job']);
    if (jobValue != null && jobValue.projectId != data['projectId']) {
      throw const FormatException('owner');
    }
    return Dataset(
      id: data['id'],
      projectId: data['projectId'],
      name: text(data['name']),
      status: status,
      imageCount: data['imageCount'],
      sizeBytes: data['sizeBytes'],
      createdAt: created,
      updatedAt: updated,
      job: jobValue,
    );
  }

  static TrainingJob job(Object? data) {
    if (data is! Map<String, dynamic> ||
        data['id'] is! String ||
        !validId(data['id']) ||
        data['projectId'] is! String ||
        !validId(data['projectId']) ||
        data['progress'] is! int ||
        data['progress'] < 0 ||
        data['progress'] > 100) {
      throw const FormatException('job');
    }
    final created = DateTime.tryParse(text(data['createdAt'])),
        updated = DateTime.tryParse(text(data['updatedAt']));
    if (created == null || updated == null) throw const FormatException('time');
    return TrainingJob(
      id: data['id'],
      projectId: data['projectId'],
      name: text(data['name']),
      status: status(data['status']),
      progress: data['progress'],
      stage: text(data['stage'], optional: true),
      message: text(data['message'], optional: true),
      downloadUrl: data['downloadUrl'] == null
          ? null
          : text(data['downloadUrl']),
      errorMessage: data['errorMessage'] == null
          ? null
          : text(data['errorMessage']),
      computeStatus: cloudText(data['computeStatus']),
      cloudStatus: cloudText(data['cloudStatus']),
      computeStatusReason: cloudText(data['computeStatusReason']),
      cancellationPending: flag(data['cancellationPending']),
      cleanupPending: flag(data['cleanupPending']),
      createdAt: created,
      updatedAt: updated,
    );
  }

  static JobProgress progress(Object? data) {
    if (data is! Map<String, dynamic> ||
        data['jobId'] is! String ||
        !validId(data['jobId']) ||
        data['progress'] is! int ||
        data['progress'] < 0 ||
        data['progress'] > 100) {
      throw const FormatException('progress');
    }
    return JobProgress(
      jobId: data['jobId'],
      status: status(data['status']),
      progress: data['progress'],
      stage: text(data['stage'], optional: true),
      message: text(data['message'], optional: true),
      computeStatus: cloudText(data['computeStatus']),
      cloudStatus: cloudText(data['cloudStatus']),
      computeStatusReason: cloudText(data['computeStatusReason']),
      cancellationPending: flag(data['cancellationPending']),
      cleanupPending: flag(data['cleanupPending']),
      updatedAt: optionalTime(data['updatedAt']),
    );
  }

  static Uri signedUrl(String value) {
    final uri = Uri.tryParse(value);
    if (uri == null ||
        uri.scheme != 'https' ||
        !uri.hasAuthority ||
        uri.userInfo.isNotEmpty ||
        uri.hasFragment) {
      throw const FormatException('signed URL');
    }
    return uri;
  }

  static DatasetTicket ticket(Object? data) {
    if (data is! Map<String, dynamic> ||
        data['datasetId'] is! String ||
        !validId(data['datasetId']) ||
        data['uploads'] is! List) {
      throw const FormatException('ticket');
    }
    final uploads = <String, SignedUpload>{};
    var expires = DateTime.now().add(const Duration(minutes: 10));
    void add(String name, String url, String type) {
      final uri = signedUrl(url);
      if (name != 'manifest.json' &&
          !RegExp(r'^\d{4}\.(jpg|jpeg|png|webp)$').hasMatch(name)) {
        throw const FormatException('archive');
      }
      final old = uploads[name];
      if (old != null && (old.url != url || old.contentType != type)) {
        throw const FormatException('duplicate');
      }
      uploads[name] = SignedUpload(name, url, type);
      final epoch = int.tryParse(uri.queryParameters['Expires'] ?? '');
      if (epoch != null) {
        final time = DateTime.fromMillisecondsSinceEpoch(
          epoch * 1000,
          isUtc: true,
        );
        if (time.isBefore(expires)) expires = time;
      }
    }

    for (final item in data['uploads']) {
      if (item is! Map<String, dynamic>) throw const FormatException('upload');
      add(
        text(item['archivedName']),
        text(item['uploadUrl']),
        text(item['contentType']),
      );
    }
    final manifest = data['manifestUploadUrl'];
    if (manifest is String && manifest.isNotEmpty) {
      add('manifest.json', manifest, 'application/json');
    }
    if (!uploads.containsKey('manifest.json')) {
      throw const FormatException('manifest');
    }
    return DatasetTicket(data['datasetId'], uploads, expires);
  }
}
