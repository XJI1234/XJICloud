import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/job_mapper.dart';

import 'sse_parser_test.dart' show id;

/// Builds an SSE payload for mapping and merging into a snapshot.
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

/// Builds a full job whose REST-only details must survive SSE updates.
TrainingJob snapshot() => TrainingJob(
  id: id,
  projectId: '22222222-2222-2222-2222-222222222222',
  name: 'scan',
  status: JobStatus.queued,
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
  test('mapped SSE updates the job while preserving full snapshot details', () {
    final job = snapshot();
    final event = JobMapper.progress(frame());
    final next = job.progressUpdate(event);
    expect(
      (next.status, next.progress, next.stage, next.message),
      (JobStatus.running, 60, 'training', 'iter 600'),
    );
    expect(
      (next.computeStatus, next.cloudStatus, next.computeStatusReason),
      ('RUNNING', 'ACTIVE', 'instance ready'),
    );
    expect((next.cancellationPending, next.cleanupPending), (true, true));
    expect(next.updatedAt, DateTime.utc(2026, 11, 11, 1));
    expect(
      (next.id, next.projectId, next.name, next.createdAt),
      (job.id, job.projectId, job.name, job.createdAt),
    );
    expect(
      (next.downloadUrl, next.errorMessage),
      (job.downloadUrl, job.errorMessage),
    );
  });

  test('missing and null SSE fields preserve snapshot text and time', () {
    final job = snapshot();
    for (final explicitNull in [false, true]) {
      final data = frame();
      for (final key in [...cloudKeys, 'updatedAt']) {
        if (explicitNull) {
          data[key] = null;
        } else {
          data.remove(key);
        }
      }
      final event = JobMapper.progress(data);
      expect(
        (
          event.computeStatus,
          event.cloudStatus,
          event.computeStatusReason,
          event.updatedAt,
        ),
        (null, null, null, null),
      );
      final next = job.progressUpdate(event);
      expect(
        (
          next.computeStatus,
          next.cloudStatus,
          next.computeStatusReason,
          next.updatedAt,
        ),
        (
          job.computeStatus,
          job.cloudStatus,
          job.computeStatusReason,
          job.updatedAt,
        ),
      );
      expect((next.cancellationPending, next.cleanupPending), (false, false));
    }
  });

  test('rejects invalid SSE field types and timestamps', () {
    for (final (key, value) in <(String, Object)>[
      ('cleanupPending', 'false'),
      ('computeStatus', 3),
      ('updatedAt', 'not-a-time'),
      ('updatedAt', 1710000000),
    ]) {
      expect(
        () => JobMapper.progress(frame()..[key] = value),
        throwsFormatException,
        reason: '$key: $value',
      );
    }
  });
}
