import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/app/session_coordinator.dart';
import 'package:xjicloud_mobile/features/dataset_training/infrastructure/http_training_job_repository.dart';
import 'package:xjicloud_mobile/features/dataset_training/presentation/training_job_panel.dart';
import 'package:xjicloud_mobile/features/dataset_training/presentation/upload_controller.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';
import 'package:xjicloud_mobile/shared/infrastructure/api_client.dart';
import 'package:xjicloud_mobile/shared/l10n/app_localizations.dart';

import '../identity/session_policy_test.dart' show MemoryStore, session;
import 'submit_dataset_test.dart' show Journal, Storage, Sources, manifest;
import 'training_job_cloud_status_panel_test.dart' show PanelEvents;

const project = '11111111-1111-1111-1111-111111111111';
const dataset = '22222222-2222-2222-2222-222222222222';
const job = '33333333-3333-3333-3333-333333333333';

/// 模拟后端 HTTP 边界并记录请求。
class DatasetServer implements HttpClientAdapter {
  final requests = <String>[];
  bool started = false;
  Map<String, Object?> get row => {
    'id': dataset,
    'projectId': project,
    'name': 'Courtyard',
    'status': 'READY',
    'imageCount': 2,
    'sizeBytes': 200,
    'createdAt': '2026-11-21T00:00:00Z',
    'updatedAt': '2026-11-21T00:00:00Z',
    'job': started ? jobResponse : null,
  };
  Map<String, Object?> get jobResponse => {
    'id': job,
    'projectId': project,
    'datasetId': dataset,
    'datasetName': 'Courtyard',
    'name': 'Courtyard',
    'status': 'QUEUED',
    'progress': 0,
    'stage': '',
    'message': '',
    'createdAt': '2026-11-21T00:00:00Z',
    'updatedAt': '2026-11-21T00:00:00Z',
  };
  @override
  Future<ResponseBody> fetch(
    RequestOptions request,
    Stream<Uint8List>? body,
    Future<void>? cancel,
  ) async {
    final key = '${request.method} ${request.uri.path}';
    requests.add(key);
    Object? data;
    var status = 200;
    if (key == 'POST /api/v1/projects/$project/datasets') {
      data = {
        'datasetId': dataset,
        'manifestUploadUrl': 'https://oss.test/manifest',
        'uploads': [
          {
            'archivedName': '0001.jpg',
            'uploadUrl': 'https://oss.test/1',
            'contentType': 'image/jpeg',
          },
          {
            'archivedName': '0002.jpg',
            'uploadUrl': 'https://oss.test/2',
            'contentType': 'image/jpeg',
          },
        ],
      };
    } else if (key == 'GET /api/v1/projects/$project/datasets') {
      data = [row];
    } else if (key == 'POST /api/v1/datasets/$dataset/complete') {
      data = row;
    } else if (key == 'POST /api/v1/datasets/$dataset/training') {
      started = true;
      data = jobResponse;
    } else if (key == 'DELETE /api/v1/datasets/$dataset') {
      data = null;
    } else if (key == 'GET /api/v1/jobs/$job') {
      data = jobResponse;
    } else {
      status = 404;
    }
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

/// 创建隔离的真实仓储与用户会话。
Future<(SessionCoordinator, ApiClient, DatasetServer)> setup() async {
  final sessions = SessionCoordinator(MemoryStore());
  await sessions.activate(session());
  final server = DatasetServer();
  final api = ApiClient(
    origin: 'https://api.test',
    sessions: sessions,
    dio: Dio()..httpClientAdapter = server,
  );
  return (sessions, api, server);
}

void main() {
  test('create accepts datasetId without a training job', () async {
    final (sessions, api, server) = await setup();
    addTearDown(sessions.dispose);
    addTearDown(api.close);
    final result = await HttpTrainingJobRepository(api)
        .create(project, 'Courtyard', manifest(), sessions.generation);
    expect(result, isA<Success>());
    expect(server.requests, ['POST /api/v1/projects/$project/datasets']);
  });
  test(
    'upload completion targets dataset and does not start training',
    () async {
      final (sessions, api, server) = await setup();
      addTearDown(sessions.dispose);
      addTearDown(api.close);
      final result = await HttpTrainingJobRepository(api)
          .complete(project, dataset, sessions.generation);
      expect(server.requests, ['POST /api/v1/datasets/$dataset/complete']);
      expect(result, isA<Success>());
      expect(server.started, isFalse);
    },
  );
  test('deleting a dataset uses its dataset endpoint', () async {
    final (sessions, api, server) = await setup();
    addTearDown(sessions.dispose);
    addTearDown(api.close);
    final result = await HttpTrainingJobRepository(api)
        .delete(dataset, sessions.generation);
    expect(server.requests, ['DELETE /api/v1/datasets/$dataset']);
    expect(result, isA<Success>());
  });
  testWidgets('untrained dataset appears once and starts training on request', (
    tester,
  ) async {
    final (sessions, api, server) = await setup();
    final controller = UploadController(
      HttpTrainingJobRepository(api),
      Sources(),
      Storage(),
      Journal(),
      PanelEvents(),
      sessions,
    )..synchronize();
    try {
      await tester.pumpWidget(
        MaterialApp(
          locale: const Locale('zh'),
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: Scaffold(
            body: SingleChildScrollView(
              child: TrainingJobPanel(
                controller: controller,
                projectId: project,
              ),
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(
        server.requests,
        contains('GET /api/v1/projects/$project/datasets'),
      );
      expect(find.text('Courtyard'), findsOneWidget);
      expect(find.text('开始训练'), findsOneWidget);
      expect(server.requests.where((r) => r.contains('/events')), isEmpty);
      await tester.tap(find.text('开始训练'));
      await tester.pumpAndSettle();
      expect(
        server.requests,
        contains('POST /api/v1/datasets/$dataset/training'),
      );
      expect(find.text('排队中'), findsOneWidget);
    } finally {
      await tester.pumpWidget(const SizedBox());
      controller.dispose();
      api.close();
      sessions.dispose();
    }
  });
}
