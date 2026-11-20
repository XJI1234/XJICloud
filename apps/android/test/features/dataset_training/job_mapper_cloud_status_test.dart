import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/job_mapper.dart';

import 'sse_parser_test.dart' show id;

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
  test('missing cloud fields fall back to null and false', () {
    final data = response();
    for (final key in cloudKeys) {
      data.remove(key);
    }
    final job = JobMapper.job(data);
    expect(job.computeStatus, isNull);
    expect(job.cloudStatus, isNull);
    expect(job.computeStatusReason, isNull);
    expect(job.cancellationPending, isFalse);
    expect(job.cleanupPending, isFalse);
    expect(job.status, JobStatus.running);
  });
  test('explicit null cloud fields fall back to null and false', () {
    final data = response();
    for (final key in cloudKeys) {
      data[key] = null;
    }
    final job = JobMapper.job(data);
    expect(job.computeStatus, isNull);
    expect(job.cloudStatus, isNull);
    expect(job.computeStatusReason, isNull);
    expect(job.cancellationPending, isFalse);
    expect(job.cleanupPending, isFalse);
  });
  test('wrong cloud field types are rejected instead of inferred', () {
    final wrong = <String, Object?>{
      'computeStatus': 1,
      'cloudStatus': <String, dynamic>{},
      'computeStatusReason': <Object?>[],
      'cancellationPending': 'true',
      'cleanupPending': 1,
    };
    for (final entry in wrong.entries) {
      expect(
        () => JobMapper.job(response()..[entry.key] = entry.value),
        throwsFormatException,
        reason: entry.key,
      );
    }
    expect(
      () => JobMapper.job(response()..['cleanupPending'] = 0),
      throwsFormatException,
    );
    expect(
      () => JobMapper.job(response()..['cancellationPending'] = 0),
      throwsFormatException,
    );
  });
  test('existing required validation is unchanged', () {
    expect(
      () => JobMapper.job(response()..remove('status')),
      throwsFormatException,
    );
    expect(
      () => JobMapper.job(response()..['progress'] = 101),
      throwsFormatException,
    );
    expect(
      () => JobMapper.job(response()..['createdAt'] = 'yesterday'),
      throwsFormatException,
    );
    expect(
      () => JobMapper.job(response()..['updatedAt'] = 'yesterday'),
      throwsFormatException,
    );
    expect(
      () => JobMapper.job(response()..['updatedAt'] = 5),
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
