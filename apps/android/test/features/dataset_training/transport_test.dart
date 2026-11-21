import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/app/session_coordinator.dart';
import 'package:xjicloud_mobile/shared/infrastructure/api_client.dart';
import 'package:xjicloud_mobile/shared/domain/cancellation.dart';
import 'package:xjicloud_mobile/shared/domain/domain_error.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/sse_job_event_adapter.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/http_training_job_repository.dart';

import '../identity/session_policy_test.dart' show MemoryStore, session;
import 'sse_parser_test.dart' show id;

class ApiTransport implements HttpClientAdapter {
  int status = 200;
  Object? data;
  RequestOptions? sent;
  @override
  Future<ResponseBody> fetch(
    RequestOptions o,
    Stream<Uint8List>? s,
    Future<void>? cancel,
  ) async {
    sent = o;
    return ResponseBody.fromString(
      jsonEncode({'success': status == 200, 'data': data}),
      status,
      headers: {
        'content-type': ['application/json'],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}

Map<String, dynamic> jobJson() => {
  'id': id,
  'projectId': id,
  'name': 'scan',
  'status': 'CANCELLED',
  'progress': 55,
  'stage': 'cleanup',
  'message': 'cancelled by user',
  'downloadUrl': null,
  'errorMessage': null,
  'createdAt': '2026-10-19T00:00:00Z',
  'updatedAt': '2026-10-19T01:00:00Z',
  'computeStatus': 'CANCELLED',
  'cloudStatus': 'CANCELLED',
  'computeStatusReason': 'user cancel',
  'cancellationPending': true,
  'cleanupPending': true,
};

void assertCloudFields(TrainingJob job) {
  expect(job.computeStatus, 'CANCELLED');
  expect(job.cloudStatus, 'CANCELLED');
  expect(job.computeStatusReason, 'user cancel');
  expect(job.cancellationPending, isTrue);
  expect(job.cleanupPending, isTrue);
}

void main() {
  test('SSE controlled 401 invalidates account exactly once and emits mapped error', () async {
    final store = MemoryStore(), s = SessionCoordinator(store);
    await s.activate(session());
    addTearDown(s.dispose);
    final transport = ApiTransport()..status = 401,
        api = ApiClient(
          origin: 'https://api.test',
          sessions: s,
          dio: Dio()..httpClientAdapter = transport,
        );
    addTearDown(api.close);
    await expectLater(
      SseJobEventAdapter(api)
          .subscribe(id, s.generation, Cancellation())
          .toList(),
      throwsA(isA<DomainError>().having((e) => e.code, 'code', 'unauthorized')),
    );
    expect(s.session, isNull);
    expect(store.clears, 1);
    expect(transport.sent!.followRedirects, isFalse);
    expect(transport.sent!.headers['Authorization'], 'Bearer secret');
  });
  test(
    'GET dataset list preserves job summary and rejects wrong project',
    () async {
      final s = SessionCoordinator(MemoryStore());
      await s.activate(session());
      addTearDown(s.dispose);
      final transport = ApiTransport()
            ..data = [
              {
                'id': id,
                'projectId': id,
                'name': 'scan',
                'status': 'READY',
                'imageCount': 2,
                'sizeBytes': 42,
                'createdAt': '2026-10-19T00:00:00Z',
                'updatedAt': '2026-10-19T01:00:00Z',
                'job': {
                  ...jobJson(),
                  'status': 'FAILED',
                  'errorMessage': 'worker error',
                },
              },
            ],
          api = ApiClient(
            origin: 'https://api.test',
            sessions: s,
            dio: Dio()..httpClientAdapter = transport,
          );
      addTearDown(api.close);
      final repo = HttpTrainingJobRepository(api),
          result = await repo.list(id, s.generation);
      expect(result, isA<Success>());
      final dynamic rows = (result as Success).value;
      expect(rows.single.job.errorMessage, 'worker error');
      expect(transport.sent!.uri.path, '/api/v1/projects/$id/datasets');
      final wrong = await repo.list(
        '22222222-2222-2222-2222-222222222222',
        s.generation,
      );
      expect((wrong as Failure).error.code, 'protocol');
      expect(
        (await repo.get('../admin', s.generation) as Failure).error.code,
        'request',
      );
    },
  );
  test('older responses without cloud fields stay readable', () async {
    final s = SessionCoordinator(MemoryStore());
    await s.activate(session());
    addTearDown(s.dispose);
    final payload = jobJson()
      ..remove('computeStatus')
      ..remove('cloudStatus')
      ..remove('computeStatusReason')
      ..remove('cancellationPending')
      ..remove('cleanupPending');
    final transport = ApiTransport()..data = payload,
        api = ApiClient(
          origin: 'https://api.test',
          sessions: s,
          dio: Dio()..httpClientAdapter = transport,
        );
    addTearDown(api.close);
    final result = await HttpTrainingJobRepository(api).get(id, s.generation);
    final job = (result as Success<TrainingJob>).value;
    expect(job.status, JobStatus.cancelled);
    expect(job.computeStatus, isNull);
    expect(job.cloudStatus, isNull);
    expect(job.computeStatusReason, isNull);
    expect(job.cancellationPending, isFalse);
    expect(job.cleanupPending, isFalse);
  });
  test('get, cancel and dataset list preserve job cloud fields', () async {
    final s = SessionCoordinator(MemoryStore());
    await s.activate(session());
    addTearDown(s.dispose);
    final transport = ApiTransport()..data = jobJson(),
        api = ApiClient(
          origin: 'https://api.test',
          sessions: s,
          dio: Dio()..httpClientAdapter = transport,
        );
    addTearDown(api.close);
    final repo = HttpTrainingJobRepository(api);
    for (final result in [
      await repo.get(id, s.generation),
      await repo.cancel(id, s.generation),
    ]) {
      assertCloudFields((result as Success<TrainingJob>).value);
    }
    transport.data = [
      {
        'id': id,
        'projectId': id,
        'name': 'scan',
        'status': 'READY',
        'imageCount': 2,
        'sizeBytes': 42,
        'createdAt': '2026-10-19T00:00:00Z',
        'updatedAt': '2026-10-19T01:00:00Z',
        'job': jobJson(),
      },
    ];
    final listed = await repo.list(id, s.generation);
    final dynamic rows = (listed as Success).value;
    assertCloudFields(rows.single.job as TrainingJob);
  });
  test(
    'a wrong cloud field type is a protocol failure, not a fake default',
    () async {
      final s = SessionCoordinator(MemoryStore());
      await s.activate(session());
      addTearDown(s.dispose);
      final transport = ApiTransport()..data = jobJson(),
          api = ApiClient(
            origin: 'https://api.test',
            sessions: s,
            dio: Dio()..httpClientAdapter = transport,
          );
      addTearDown(api.close);
      final repo = HttpTrainingJobRepository(api);
      for (final entry in <String, Object?>{
        'cleanupPending': 'yes',
        'cancellationPending': 1,
        'computeStatus': 5,
      }.entries) {
        transport.data = jobJson()..[entry.key] = entry.value;
        final result = await repo.get(id, s.generation);
        expect(
          (result as Failure<TrainingJob>).error.code,
          'protocol',
          reason: entry.key,
        );
      }
    },
  );
}
