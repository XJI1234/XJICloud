import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/job_mapper.dart';

import 'sse_parser_test.dart' show id;

Map<String, dynamic> frame() => {
  'jobId': id,
  'status': 'RUNNING',
  'progress': 60,
  'stage': 'training',
  'message': 'iter 600',
  'computeStatus': 'RUNNING',
  'cloudStatus': 'ACTIVE',
  'computeStatusReason': 'instance ready',
  'cancellationPending': true,
  'cleanupPending': true,
  'updatedAt': '2026-11-11T01:00:00Z',
};

const cloudKeys = [
  'computeStatus',
  'cloudStatus',
  'computeStatusReason',
  'cancellationPending',
  'cleanupPending',
];

TrainingJob snapshot() => TrainingJob(
  id: id,
  projectId: '22222222-2222-2222-2222-222222222222',
  name: 'scan',
  status: JobStatus.running,
  progress: 10,
  stage: 'upload',
  message: 'queued',
  downloadUrl: 'https://oss.test/output',
  errorMessage: 'old error',
  computeStatus: 'CREATING',
  cloudStatus: 'STARTING',
  computeStatusReason: 'pulling image',
  createdAt: DateTime.utc(2026, 11, 10),
  updatedAt: DateTime.utc(2026, 11, 10, 23),
);

void main() {
  test('maps the five cloud fields and updatedAt from a progress event', () {
    final event = JobMapper.progress(frame());
    expect(event.status, JobStatus.running);
    expect(event.progress, 60);
    expect(event.computeStatus, 'RUNNING');
    expect(event.cloudStatus, 'ACTIVE');
    expect(event.computeStatusReason, 'instance ready');
    expect(event.cancellationPending, isTrue);
    expect(event.cleanupPending, isTrue);
    expect(event.updatedAt, DateTime.utc(2026, 11, 11, 1));
  });
  test('old progress frames without cloud fields stay usable', () {
    final data = frame();
    for (final key in [...cloudKeys, 'updatedAt']) {
      data.remove(key);
    }
    final event = JobMapper.progress(data);
    expect(event.status, JobStatus.running);
    expect(event.computeStatus, isNull);
    expect(event.cloudStatus, isNull);
    expect(event.computeStatusReason, isNull);
    expect(event.cancellationPending, isFalse);
    expect(event.cleanupPending, isFalse);
    expect(event.updatedAt, isNull);
  });
  test('explicit null cloud fields normalize and wrong types are rejected', () {
    final data = frame();
    for (final key in cloudKeys) {
      data[key] = null;
    }
    final event = JobMapper.progress(data);
    expect(event.computeStatus, isNull);
    expect(event.cancellationPending, isFalse);
    expect(
      () => JobMapper.progress(frame()..['cleanupPending'] = 'false'),
      throwsFormatException,
    );
    expect(
      () => JobMapper.progress(frame()..['computeStatus'] = 3),
      throwsFormatException,
    );
    expect(
      () => JobMapper.progress(frame()..['updatedAt'] = 'not-a-time'),
      throwsFormatException,
    );
    expect(
      () => JobMapper.progress(frame()..['updatedAt'] = 1710000000),
      throwsFormatException,
    );
  });
  test('progressUpdate keeps full snapshot details and omitted fields', () {
    final job = snapshot();
    final next = job.progressUpdate(
      JobProgress(
        jobId: id,
        status: JobStatus.queued,
        progress: 50,
        stage: 'queue',
        message: 'waiting',
        updatedAt: DateTime.utc(2026, 11, 11, 2),
      ),
    );
    expect(next.status, JobStatus.queued);
    expect(next.progress, 50);
    expect(next.stage, 'queue');
    expect(next.message, 'waiting');
    expect(next.id, job.id);
    expect(next.projectId, job.projectId);
    expect(next.name, job.name);
    expect(next.createdAt, job.createdAt);
    expect(next.downloadUrl, job.downloadUrl);
    expect(next.errorMessage, job.errorMessage);
    expect(next.computeStatus, 'CREATING');
    expect(next.cloudStatus, 'STARTING');
    expect(next.computeStatusReason, 'pulling image');
    expect(next.cancellationPending, isFalse);
    expect(next.cleanupPending, isFalse);
    expect(next.updatedAt, DateTime.utc(2026, 11, 11, 2));
  });
  test(
    'progressUpdate adopts explicit cloud values and keeps time when omitted',
    () {
      final job = snapshot();
      final next = job.progressUpdate(
        JobProgress(
          jobId: id,
          status: JobStatus.running,
          progress: 70,
          computeStatus: 'RUNNING',
          cloudStatus: 'ACTIVE',
          computeStatusReason: 'ready',
          cancellationPending: true,
          cleanupPending: true,
        ),
      );
      expect(next.computeStatus, 'RUNNING');
      expect(next.cloudStatus, 'ACTIVE');
      expect(next.computeStatusReason, 'ready');
      expect(next.cancellationPending, isTrue);
      expect(next.cleanupPending, isTrue);
      expect(next.updatedAt, job.updatedAt);
      expect(next.downloadUrl, job.downloadUrl);
      expect(next.errorMessage, job.errorMessage);
    },
  );
  test('a mapped frame that omits cloud text keeps the snapshot values', () {
    final job = snapshot();
    final data = frame();
    for (final key in ['computeStatus', 'cloudStatus', 'computeStatusReason']) {
      data.remove(key);
    }
    final next = job.progressUpdate(JobMapper.progress(data));
    expect(next.computeStatus, 'CREATING');
    expect(next.cloudStatus, 'STARTING');
    expect(next.computeStatusReason, 'pulling image');
    expect(next.updatedAt, DateTime.utc(2026, 11, 11, 1));
    expect(next.downloadUrl, job.downloadUrl);
  });
}
