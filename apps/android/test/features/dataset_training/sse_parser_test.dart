import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/sse_job_event_adapter.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/job_mapper.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';

const id = '11111111-1111-1111-1111-111111111111';
void main() {
  test('half frames, UTF8 byte splits, CRLF, comments and multiline data', () async {
    final text =
        ':keep alive\r\nevent: progress\r\ndata: {"jobId":"$id",\r\ndata: "status":"RUNNING","progress":25,"message":"训练中"}\r\n\r\n';
    final bytes = utf8.encode(text);
    final result = await parseJobEvents(
      Stream.fromIterable([
        for (final b in bytes) [b],
      ]),
    ).toList();
    expect(result.length, 1);
    expect(result.single.message, '训练中');
    expect(result.single.status, JobStatus.running);
  });
  test(
    'incomplete frames do not emit and oversized frames are bounded',
    () async {
      expect(
        await parseJobEvents(Stream.value(utf8.encode('data: {"status":')))
            .toList(),
        isEmpty,
      );
      await expectLater(
        parseJobEvents(Stream.value(List.filled(65537, 97))).drain<void>(),
        throwsFormatException,
      );
    },
  );
  test(
    'manifest URL appears exactly once and inconsistent duplicate rejected',
    () {
      final payload = {
        'datasetId': id,
        'manifestUploadUrl': 'https://oss.test/manifest',
        'uploads': [
          {
            'archivedName': '0001.jpg',
            'uploadUrl': 'https://oss.test/image',
            'contentType': 'image/jpeg',
          },
          {
            'archivedName': 'manifest.json',
            'uploadUrl': 'https://oss.test/manifest',
            'contentType': 'application/json',
          },
        ],
      };
      final ticket = JobMapper.ticket(payload);
      expect(ticket.uploads.length, 2);
      expect(ticket.uploads.keys.where((k) => k == 'manifest.json').length, 1);
      (payload['uploads'] as List).add({
        'archivedName': 'manifest.json',
        'uploadUrl': 'https://oss.test/other',
        'contentType': 'application/json',
      });
      expect(() => JobMapper.ticket(payload), throwsFormatException);
    },
  );
  test('progress frames carry the five cloud fields and updatedAt', () async {
    final text =
        'event: progress\r\n'
        'data: {"jobId":"$id","status":"CANCELLED","progress":40,'
        '"computeStatus":"CANCELLED","cloudStatus":"CANCELLED",'
        '"computeStatusReason":"user cancel","cancellationPending":true,'
        '"cleanupPending":true,"updatedAt":"2026-11-11T01:00:00Z"}\r\n\r\n';
    final events = await parseJobEvents(Stream.value(utf8.encode(text)))
        .toList();
    expect(events, hasLength(1));
    final event = events.single;
    expect(event.status, JobStatus.cancelled);
    expect(event.computeStatus, 'CANCELLED');
    expect(event.cloudStatus, 'CANCELLED');
    expect(event.computeStatusReason, 'user cancel');
    expect(event.cancellationPending, isTrue);
    expect(event.cleanupPending, isTrue);
    expect(event.updatedAt, DateTime.utc(2026, 11, 11, 1));
  });
  test('a frame split across UTF8 chunks keeps the cloud fields', () async {
    final text =
        'event: progress\n'
        'data: {"jobId":"$id","status":"RUNNING","progress":5,'
        '"computeStatus":"ACTIVE","cancellationPending":true,'
        '"updatedAt":"2026-11-11T02:00:00Z"}\n\n';
    final bytes = utf8.encode(text);
    final events = await parseJobEvents(
      Stream.fromIterable([
        bytes.sublist(0, 40),
        bytes.sublist(40, 95),
        bytes.sublist(95),
      ]),
    ).toList();
    expect(events, hasLength(1));
    expect(events.single.computeStatus, 'ACTIVE');
    expect(events.single.cloudStatus, isNull);
    expect(events.single.cancellationPending, isTrue);
    expect(events.single.cleanupPending, isFalse);
    expect(events.single.updatedAt, DateTime.utc(2026, 11, 11, 2));
  });
  test('old frames without cloud fields emit once with defaults', () async {
    final text =
        'event: progress\n'
        'data: {"jobId":"$id","status":"UPLOADING","progress":5}\n\n';
    final events = await parseJobEvents(Stream.value(utf8.encode(text)))
        .toList();
    expect(events, hasLength(1));
    expect(events.single.status, JobStatus.uploading);
    expect(events.single.computeStatus, isNull);
    expect(events.single.computeStatusReason, isNull);
    expect(events.single.cancellationPending, isFalse);
    expect(events.single.cleanupPending, isFalse);
    expect(events.single.updatedAt, isNull);
  });
  test('bad cloud field types fail the stream instead of faking a value', () async {
    final wrongFlag =
        'event: progress\n'
        'data: {"jobId":"$id","status":"RUNNING","progress":5,"cleanupPending":"true"}\n\n';
    await expectLater(
      parseJobEvents(Stream.value(utf8.encode(wrongFlag))).drain<void>(),
      throwsFormatException,
    );
    final badTime =
        'event: progress\n'
        'data: {"jobId":"$id","status":"RUNNING","progress":5,"updatedAt":"soon"}\n\n';
    await expectLater(
      parseJobEvents(Stream.value(utf8.encode(badTime))).drain<void>(),
      throwsFormatException,
    );
    final wrongText =
        'event: progress\n'
        'data: {"jobId":"$id","status":"RUNNING","progress":5,"computeStatus":7}\n\n';
    await expectLater(
      parseJobEvents(Stream.value(utf8.encode(wrongText))).drain<void>(),
      throwsFormatException,
    );
  });
}
