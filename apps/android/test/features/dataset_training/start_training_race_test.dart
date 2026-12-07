import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/app/session_coordinator.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/presentation/training_job_panel.dart';
import 'package:xjicloud_mobile/features/dataset_training/presentation/upload_controller.dart';
import 'package:xjicloud_mobile/shared/domain/cancellation.dart';
import 'package:xjicloud_mobile/shared/domain/domain_error.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';
import 'package:xjicloud_mobile/shared/l10n/app_localizations.dart';

import '../identity/session_policy_test.dart' show MemoryStore, session;
import 'job_policy_test.dart' show Events;
import 'submit_dataset_test.dart' show Jobs, Journal, Storage, Sources, job;
import 'training_job_cloud_status_panel_test.dart' show datasetForJob;

/// 控制列表失败或延迟，同时让任务状态来自独立的服务端快照。
class RaceJobs extends Jobs {
  RaceJobs({this.previouslyTrained = false});
  final bool previouslyTrained;
  int lists = 0;
  bool initialActive = false;
  bool failNextList = false;
  Completer<Result<List<Dataset>>>? heldList;
  JobStatus serverStatus = JobStatus.queued;

  Dataset get readyRow => Dataset(
    id: 'j',
    projectId: 'p',
    name: 'scan',
    status: DatasetStatus.ready,
    imageCount: 2,
    sizeBytes: 2,
    createdAt: DateTime.utc(2026),
    updatedAt: DateTime.utc(2026),
    job: previouslyTrained ? job(JobStatus.completed) : null,
  );

  @override
  Future<Result<List<Dataset>>> list(String project, int generation) async {
    lists++;
    if (heldList case final pending?) return pending.future;
    if (failNextList) return const Failure(DomainError('network'));
    if (starts > 0 || (initialActive && lists == 1)) {
      return Success([datasetForJob(job(JobStatus.queued))]);
    }
    return Success([readyRow]);
  }

  @override
  Future<Result<TrainingJob>> get(String id, int generation) async {
    gets++;
    return Success(job(serverStatus));
  }
}

/// 记录外部事件订阅，并让取消正常关闭流。
class RaceEvents extends Events {
  final tokens = <Cancellation>[];
  @override
  Stream<JobProgress> subscribe(String id, int generation, Cancellation token) {
    tokens.add(token);
    return super.subscribe(id, generation, token);
  }

  int get active => tokens.where((token) => !token.isCancelled).length;
}

/// 装载真实训练面板和控制器。
Future<(UploadController, SessionCoordinator)> mount(
  WidgetTester tester,
  RaceJobs repo,
  RaceEvents events,
) async {
  final sessions = SessionCoordinator(MemoryStore());
  await sessions.activate(session());
  final controller = UploadController(
    repo,
    Sources(),
    Storage(),
    Journal(),
    events,
    sessions,
  )..synchronize();
  await tester.pumpWidget(
    MaterialApp(
      locale: const Locale('en'),
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: Scaffold(
        body: SingleChildScrollView(
          child: TrainingJobPanel(controller: controller, projectId: 'p'),
        ),
      ),
    ),
  );
  await tester.pumpAndSettle();
  return (controller, sessions);
}

/// 先卸载面板，再释放观察和会话定时器。
Future<void> cleanup(
  WidgetTester tester,
  (UploadController, SessionCoordinator) mounted,
) async {
  await tester.pumpWidget(const SizedBox());
  mounted.$1.dispose();
  mounted.$2.dispose();
}

void main() {
  testWidgets('successful start survives list failure and remains stoppable', (
    tester,
  ) async {
    final repo = RaceJobs(), events = RaceEvents();
    final mounted = await mount(tester, repo, events);
    try {
      expect(find.text('Ready · Not trained'), findsOneWidget);
      repo.failNextList = true;
      await tester.tap(find.text('Start training'));
      await tester.pumpAndSettle();
      expect(repo.starts, 1);
      expect(repo.lists, 2);
      expect(find.text('Queued'), findsOneWidget);
      expect(find.text('Cancel job'), findsOneWidget);
      expect(find.text('Start training'), findsNothing);
      expect(events.active, 1);
    } finally {
      await cleanup(tester, mounted);
    }
  });

  testWidgets('old in-flight dataset list cannot erase a successful start', (
    tester,
  ) async {
    final repo = RaceJobs(), events = RaceEvents();
    final mounted = await mount(tester, repo, events);
    try {
      final pending = Completer<Result<List<Dataset>>>();
      repo.heldList = pending;
      final refresh = mounted.$1.refresh('p');
      await tester.pump();
      expect(repo.lists, 2);
      await tester.tap(find.text('Start training'));
      await tester.pump();
      expect(repo.starts, 1);
      pending.complete(Success([repo.readyRow]));
      repo.heldList = null;
      await refresh;
      await tester.pumpAndSettle();
      expect(find.text('Queued'), findsOneWidget);
      expect(find.text('Cancel job'), findsOneWidget);
      expect(find.text('Start training'), findsNothing);
      expect(events.active, 1);
    } finally {
      await cleanup(tester, mounted);
    }
  });

  testWidgets('retraining same job restarts finished observation', (
    tester,
  ) async {
    final repo = RaceJobs(previouslyTrained: true), events = RaceEvents();
    repo.initialActive = true;
    repo.serverStatus = JobStatus.completed;
    final mounted = await mount(tester, repo, events);
    try {
      // An active list established a lease; terminal GET has finished its watcher.
      expect(repo.gets, 1);
      expect(events.active, 0);
      await mounted.$1.refresh('p');
      await tester.pump();
      expect(find.text('Completed'), findsOneWidget);
      repo.serverStatus = JobStatus.queued;
      await tester.tap(find.text('Start training'));
      await tester.pumpAndSettle();
      expect(repo.starts, 1);
      expect(find.text('Queued'), findsOneWidget);
      expect(find.text('Cancel job'), findsOneWidget);
      expect(repo.gets, 2);
      expect(events.active, 1);
    } finally {
      await cleanup(tester, mounted);
    }
  });
}
