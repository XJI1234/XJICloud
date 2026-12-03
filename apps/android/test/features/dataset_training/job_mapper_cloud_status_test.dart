import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/job_mapper.dart';

import 'sse_parser_test.dart' show id;

/// Builds a complete REST response that each case can modify.
Map<String, dynamic> response() => {
  'id': id,
  'projectId': id,
  'name': 'scan',
  'status': 'RUNNING',
  'progress': 40,
  'stage': 'training',
  'message': 'working',
  'downloadUrl': null,
  'errorMessage': null,
  'createdAt': '2026-11-11T00:00:00Z',
  'updatedAt': '2026-11-11T00:10:00Z',
  'computeStatus': 'CREATING',
  'cloudStatus': 'STARTING',
  'computeStatusReason': 'pulling image',
  'cancellationPending': true,
  'cleanupPending': true,
};

const cloudKeys = [
  'computeStatus',
  'cloudStatus',
  'computeStatusReason',
  'cancellationPending',
  'cleanupPending',
];

void main() {
  test('maps all five ECI cloud fields from a complete JobResponse', () {
    final job = JobMapper.job(response());
    expect(job.computeStatus, 'CREATING');
    expect(job.cloudStatus, 'STARTING');
    expect(job.computeStatusReason, 'pulling image');
    expect(job.cancellationPending, isTrue);
    expect(job.cleanupPending, isTrue);
    expect(job.updatedAt, DateTime.utc(2026, 11, 11, 0, 10));
  });
  test('false flags and unrecognized strings are kept verbatim', () {
    final job = JobMapper.job(
      response()
        ..['cancellationPending'] = false
        ..['cleanupPending'] = false
        ..['computeStatus'] = ''
        ..['cloudStatus'] = 'SOMETHING_NEW'
        ..['computeStatusReason'] = '',
    );
    expect(job.cancellationPending, isFalse);
    expect(job.cleanupPending, isFalse);
    expect(job.computeStatus, '');
    expect(job.cloudStatus, 'SOMETHING_NEW');
    expect(job.computeStatusReason, '');
  });
  test('missing and null cloud fields default to null and false', () {
    for (final explicitNull in [false, true]) {
      final data = response();
      for (final key in cloudKeys) {
        if (explicitNull) {
          data[key] = null;
        } else {
          data.remove(key);
        }
      }
      final job = JobMapper.job(data);
      expect(job.status, JobStatus.running);
      expect(
        (job.computeStatus, job.cloudStatus, job.computeStatusReason),
        (null, null, null),
      );
      expect((job.cancellationPending, job.cleanupPending), (false, false));
    }
  });
  test('rejects malformed cloud fields and invalid required fields', () {
    for (final (key, value) in <(String, Object)>[
      ('computeStatus', 1),
      ('cloudStatus', <String, dynamic>{}),
      ('computeStatusReason', <Object?>[]),
      ('cancellationPending', 'true'),
      ('cancellationPending', 0),
      ('cleanupPending', 1),
      ('cleanupPending', 0),
      ('progress', 101),
      ('createdAt', 'yesterday'),
      ('updatedAt', 'yesterday'),
      ('updatedAt', 5),
    ]) {
      expect(
        () => JobMapper.job(response()..[key] = value),
        throwsFormatException,
        reason: '$key: $value',
      );
    }
    expect(
      () => JobMapper.job(response()..remove('status')),
      throwsFormatException,
    );
  });
  test('cloud text keeps the existing 16384 character limit', () {
    expect(
      () => JobMapper.job(response()..['computeStatusReason'] = 'x' * 16385),
      throwsFormatException,
    );
    expect(
      JobMapper.job(response()..['computeStatusReason'] = 'x' * 16384)
          .computeStatusReason,
      hasLength(16384),
    );
  });
}
