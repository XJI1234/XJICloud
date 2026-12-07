import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/app/app.dart';
import 'package:xjicloud_mobile/app/router.dart';
import 'package:xjicloud_mobile/app/session_coordinator.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/presentation/training_job_panel.dart';
import 'package:xjicloud_mobile/features/dataset_training/presentation/upload_controller.dart';
import 'package:xjicloud_mobile/shared/domain/cancellation.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';

import '../identity/session_policy_test.dart' show MemoryStore, session;
import 'job_policy_test.dart' show Events;
import 'submit_dataset_test.dart' show Jobs, Journal, Storage, Sources;
import 'training_job_cloud_status_panel_test.dart' show datasetForJob;

class _CountedJobs extends Jobs {
  int lists = 0;
  @override
  Future<Result<List<Dataset>>> list(String project, int generation) {
    lists++;
    return super.list(project, generation);
  }
}

class _CountedEvents extends Events {
  final connections = <Cancellation>[];
  int get active => connections.where((c) => !c.isCancelled).length;
  @override
  Stream<JobProgress> subscribe(String id, int generation, Cancellation c) {
    connections.add(c);
    return super.subscribe(id, generation, c);
  }
}

/// 单任务仓储：返回同一个可切换的完整对象，用于终态 pending 的可见性与唤醒回归。
class _CloudJobs extends Jobs {
  _CloudJobs(this.value, {this.datasetId});
  final String? datasetId;
  final deletedIds = <String>[];
  Future<Result<TrainingJob>>? detail;
  TrainingJob value;
  int lists = 0;
  @override
  Future<Result<TrainingJob>> get(String id, int generation) async {
    gets++;
    final pending = detail;
    return pending == null ? Success(value) : await pending;
  }

  @override
  Future<Result<List<Dataset>>> list(String project, int generation) async {
    lists++;
    return Success([datasetForJob(value, datasetId: datasetId)]);
  }

  /// Records the dataset ID passed to the delete endpoint.
  @override
  Future<Result<void>> delete(String id, int generation) async {
    deletedIds.add(id);
    return const Success(null);
  }
}

/// 取消返回另一个完整对象，用于验证取消后的立即校正。
class _CancelCloudJobs extends _CloudJobs {
  _CancelCloudJobs(super.value, this.cancelled);
  final TrainingJob cancelled;
  @override
  Future<Result<TrainingJob>> cancel(String id, int generation) async {
    cancels++;
    return Success(value = cancelled);
  }
}

TrainingJob cloudJob(
  JobStatus status, {
  bool cancellationPending = false,
  bool cleanupPending = false,
  DateTime? updatedAt,
}) => TrainingJob(
  id: 'j',
  projectId: 'p',
  name: 'scan',
  status: status,
  progress: 100,
  cancellationPending: cancellationPending,
  cleanupPending: cleanupPending,
  createdAt: DateTime.utc(2026),
  updatedAt: updatedAt ?? DateTime.utc(2026),
);

void main() {
  for (final summary in [false, true]) {
    for (final degraded in [false, true]) {
      testWidgets(
        'indexed shell hides ${summary ? 'Home summary' : 'project panel'} and stops ${degraded ? 'degraded' : 'healthy'} observation, returning reconciles once',
        (tester) async {
          final sessions = SessionCoordinator(MemoryStore());
          await sessions.activate(session());
          final repo = _CountedJobs()..status = JobStatus.queued;
          final events = _CountedEvents();
          final c = UploadController(
            repo,
            Sources(),
            Storage(),
            Journal(),
            events,
            sessions,
          )..synchronize();
          Widget panel() => SingleChildScrollView(
            child: TrainingJobPanel(
              controller: c,
              projectId: 'p',
              summary: summary,
            ),
          );
          final branch = summary ? 'home' : 'projects';
          final router = createAppRouter(
            initialLocation: '/$branch',
            routes: [
              createMobileShellRoute(
                destinations: ShellDestinations(
                  home: (_, _) => summary ? panel() : const Text('Home'),
                  projects: (_, _) =>
                      summary ? const Text('Projects') : panel(),
                  viewer: (_, _) => const Text('Viewer'),
                  account: (_, _) => const Text('Account'),
                ),
                onUpload: (_) {},
              ),
            ],
          );
          try {
            await tester.pumpWidget(
              XjiCloudApp(router: router, locale: const Locale('en')),
            );
            await tester.pumpAndSettle();
            expect(repo.gets, 1);
            expect(repo.lists, 1);
            expect(events.connections.length, 1);
            expect(events.active, 1);
            if (degraded) {
              events.streams.last.addError(StateError('disconnect'));
              await tester.pumpAndSettle();
            }
            await tester.tap(find.byKey(const Key('nav-account')));
            await tester.pumpAndSettle();
            final beforeGets = repo.gets, beforeLists = repo.lists;
            expect(events.active, 0);
            await tester.pump(const Duration(seconds: 30));
            await tester.pump();
            expect(repo.gets, beforeGets);
            expect(repo.lists, beforeLists);
            repo.status = JobStatus.running;
            await tester.tap(find.byKey(Key('nav-$branch')));
            await tester.pumpAndSettle();
            expect(repo.gets, beforeGets + 1);
            expect(repo.lists, beforeLists + 1);
            expect(events.connections.length, 2);
            expect(events.active, 1);
            expect(c.jobsFor('p').single.status, JobStatus.running);
            expect(find.text('Running'), findsOneWidget);
            expect(tester.takeException(), isNull);
          } finally {
            await tester.pumpWidget(const SizedBox());
            router.dispose();
            c.dispose();
            sessions.dispose();
          }
        },
      );
    }
  }

  testWidgets(
    'hidden branch releases only its consumer while a visible panel keeps the deduplicated watcher',
    (tester) async {
      final sessions = SessionCoordinator(MemoryStore());
      await sessions.activate(session());
      final repo = _CountedJobs()
        ..datasetStatus = DatasetStatus.ready
        ..status = JobStatus.queued;
      final events = _CountedEvents();
      final c = UploadController(
        repo,
        Sources(),
        Storage(),
        Journal(),
        events,
        sessions,
      )..synchronize();
      final showRoot = ValueNotifier(true);
      final router = createAppRouter(
        initialLocation: '/projects',
        routes: [
          createMobileShellRoute(
            destinations: ShellDestinations(
              home: (_, _) => const Text('Home'),
              projects: (_, _) => SingleChildScrollView(
                child: TrainingJobPanel(controller: c, projectId: 'p'),
              ),
              viewer: (_, _) => const Text('Viewer'),
              account: (_, _) => const Text('Account'),
            ),
            onUpload: (_) {},
          ),
        ],
      );
      try {
        await tester.pumpWidget(
          XjiCloudApp(
            router: router,
            locale: const Locale('en'),
            builder: (_, child) => ValueListenableBuilder(
              valueListenable: showRoot,
              builder: (_, visible, _) => Column(
                children: [
                  if (visible)
                    SizedBox(
                      height: 220,
                      child: SingleChildScrollView(
                        child: TrainingJobPanel(
                          controller: c,
                          projectId: 'p',
                          summary: true,
                        ),
                      ),
                    ),
                  Expanded(child: child!),
                ],
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();
        expect(repo.gets, 1);
        expect(events.connections.length, 1);
        await tester.tap(find.byKey(const Key('nav-account')));
        await tester.pumpAndSettle();
        expect(events.active, 1);
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, 2);
        expect(events.connections.length, 1);
        showRoot.value = false;
        await tester.pumpAndSettle();
        expect(events.active, 0);
        final before = repo.gets;
        await tester.pump(const Duration(seconds: 30));
        expect(repo.gets, before);
        expect(tester.takeException(), isNull);
      } finally {
        await tester.pumpWidget(const SizedBox());
        router.dispose();
        showRoot.dispose();
        c.dispose();
        sessions.dispose();
      }
    },
  );

  testWidgets(
    'list refresh wakes a finished watcher for C-only, L-only and active states',
    (tester) async {
      final sessions = SessionCoordinator(MemoryStore());
      await sessions.activate(session());
      final repo = _CloudJobs(cloudJob(JobStatus.running));
      final events = _CountedEvents();
      final c = UploadController(
        repo,
        Sources(),
        Storage(),
        Journal(),
        events,
        sessions,
      )..synchronize();
      final release = c.retainProject('p');
      try {
        await tester.pump();
        expect(repo.lists, 1);
        expect(repo.gets, 1);
        expect(events.connections.length, 1);
        expect(events.active, 1);
        // 完整终态且两项 pending 为 false：15 秒校正后结束观察。
        repo.value = cloudJob(JobStatus.completed);
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, 2);
        expect(events.active, 0);
        // 同一终态列表：不建立新观察，重复刷新不新增 GET/SSE。
        await c.refresh('p');
        await c.refresh('p');
        await tester.pump();
        expect(repo.gets, 2);
        expect(events.connections.length, 1);
        // C-only：列表唤醒已结束的 watcher，立即 GET 并按 15 秒继续。
        repo.value = cloudJob(JobStatus.cancelled, cancellationPending: true);
        await c.refresh('p');
        await tester.pump();
        expect(repo.gets, 3);
        expect(events.connections.length, 1);
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, 4);
        // 归零后停止。
        repo.value = cloudJob(JobStatus.cancelled);
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, 5);
        await tester.pump(const Duration(seconds: 30));
        expect(repo.gets, 5);
        // L-only：再次唤醒并继续观察，归零后停止。
        repo.value = cloudJob(JobStatus.completed, cleanupPending: true);
        await c.refresh('p');
        await tester.pump();
        expect(repo.gets, 6);
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, 7);
        repo.value = cloudJob(JobStatus.completed);
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, 8);
        await tester.pump(const Duration(seconds: 30));
        expect(repo.gets, 8);
        // 活动状态：唤醒后立即 GET 并恢复一次 SSE。
        repo.value = cloudJob(JobStatus.running);
        await c.refresh('p');
        await tester.pump();
        expect(repo.gets, 9);
        expect(events.connections.length, 2);
        expect(events.active, 1);
        // 健康的共享观察不被列表刷新重建或重置：刷新落在 15 秒节奏中间也应按原时点 GET。
        await tester.pump(const Duration(seconds: 10));
        await c.refresh('p');
        await c.refresh('p');
        await tester.pump();
        expect(repo.gets, 9);
        expect(events.connections.length, 2);
        await tester.pump(const Duration(seconds: 5));
        await tester.pump();
        expect(repo.gets, 10);
        expect(events.connections.length, 2);
        release();
        final idle = repo.gets;
        await tester.pump(const Duration(seconds: 30));
        expect(repo.gets, idle);
        expect(events.active, 0);
      } finally {
        await tester.pumpWidget(const SizedBox());
        c.dispose();
        sessions.dispose();
      }
    },
  );

  for (final pending in <String, (TrainingJob, String)>{
    'cancellation only': (
      cloudJob(JobStatus.cancelled, cancellationPending: true),
      'Cancellation in progress',
    ),
    'cleanup only': (
      cloudJob(JobStatus.completed, cleanupPending: true),
      'Cleaning up cloud resources',
    ),
  }.entries) {
    testWidgets(
      'indexed shell stops terminal ${pending.key} polling and resumes on return',
      (tester) async {
        final sessions = SessionCoordinator(MemoryStore());
        await sessions.activate(session());
        final repo = _CloudJobs(pending.value.$1);
        final events = _CountedEvents();
        final c = UploadController(
          repo,
          Sources(),
          Storage(),
          Journal(),
          events,
          sessions,
        )..synchronize();
        final router = createAppRouter(
          initialLocation: '/projects',
          routes: [
            createMobileShellRoute(
              destinations: ShellDestinations(
                home: (_, _) => const Text('Home'),
                projects: (_, _) => SingleChildScrollView(
                  child: TrainingJobPanel(controller: c, projectId: 'p'),
                ),
                viewer: (_, _) => const Text('Viewer'),
                account: (_, _) => const Text('Account'),
              ),
              onUpload: (_) {},
            ),
          ],
        );
        try {
          await tester.pumpWidget(
            XjiCloudApp(router: router, locale: const Locale('en')),
          );
          await tester.pumpAndSettle();
          expect(repo.gets, 1);
          expect(repo.lists, 1);
          expect(events.connections, isEmpty);
          expect(find.text(pending.value.$2), findsOneWidget);
          // 终态 pending：健康/降级分支之外按 15 秒继续 GET。
          await tester.pump(const Duration(seconds: 15));
          await tester.pump();
          expect(repo.gets, 2);
          // 隐藏最后一个消费者：30 秒无 GET，也没有新订阅。
          await tester.tap(find.byKey(const Key('nav-account')));
          await tester.pumpAndSettle();
          final hidden = repo.gets, hiddenLists = repo.lists;
          await tester.pump(const Duration(seconds: 30));
          expect(repo.gets, hidden);
          expect(repo.lists, hiddenLists);
          expect(events.connections, isEmpty);
          // 返回：立即 GET 并保留 pending，15 秒继续。
          await tester.tap(find.byKey(const Key('nav-projects')));
          await tester.pumpAndSettle();
          expect(repo.gets, hidden + 1);
          final job = c.jobsFor('p').single;
          expect(job.cancellationPending || job.cleanupPending, isTrue);
          expect(events.connections, isEmpty);
          expect(events.active, 0);
          await tester.pump(const Duration(seconds: 15));
          await tester.pump();
          expect(repo.gets, hidden + 2);
          expect(tester.takeException(), isNull);
        } finally {
          await tester.pumpWidget(const SizedBox());
          router.dispose();
          c.dispose();
          sessions.dispose();
        }
      },
    );
  }

  testWidgets(
    'visible home and project panels share terminal pending observation',
    (tester) async {
      final sessions = SessionCoordinator(MemoryStore());
      await sessions.activate(session());
      final repo = _CloudJobs(
        cloudJob(JobStatus.cancelled, cancellationPending: true),
      );
      final events = _CountedEvents();
      final c = UploadController(
        repo,
        Sources(),
        Storage(),
        Journal(),
        events,
        sessions,
      )..synchronize();
      final showSummary = ValueNotifier(true);
      final router = createAppRouter(
        initialLocation: '/projects',
        routes: [
          createMobileShellRoute(
            destinations: ShellDestinations(
              home: (_, _) => const Text('Home'),
              projects: (_, _) => SingleChildScrollView(
                child: TrainingJobPanel(controller: c, projectId: 'p'),
              ),
              viewer: (_, _) => const Text('Viewer'),
              account: (_, _) => const Text('Account'),
            ),
            onUpload: (_) {},
          ),
        ],
      );
      try {
        await tester.pumpWidget(
          XjiCloudApp(
            router: router,
            locale: const Locale('en'),
            builder: (_, child) => ValueListenableBuilder(
              valueListenable: showSummary,
              builder: (_, visible, _) => Column(
                children: [
                  if (visible)
                    SizedBox(
                      height: 220,
                      child: SingleChildScrollView(
                        child: TrainingJobPanel(
                          controller: c,
                          projectId: 'p',
                          summary: true,
                        ),
                      ),
                    ),
                  Expanded(child: child!),
                ],
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();
        expect(repo.gets, 1);
        expect(events.connections, isEmpty);
        // 隐藏工程面板（切到账号页），主页摘要仍可见 → 共享观察继续。
        await tester.tap(find.byKey(const Key('nav-account')));
        await tester.pumpAndSettle();
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, 2);
        expect(events.connections, isEmpty);
        // 回到工程页并隐藏摘要：工程面板单独保持观察。
        await tester.tap(find.byKey(const Key('nav-projects')));
        await tester.pumpAndSettle();
        showSummary.value = false;
        await tester.pumpAndSettle();
        final single = repo.gets;
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, single + 1);
        // 后台 30 秒无 GET；回前台立即 GET 并按 15 秒继续。
        c.background();
        final background = repo.gets;
        await tester.pump(const Duration(seconds: 30));
        expect(repo.gets, background);
        c.foreground();
        await tester.pump();
        expect(repo.gets, background + 1);
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, background + 2);
        expect(events.connections, isEmpty);
        // 隐藏最后一个消费者：无 Timer/SSE。
        await tester.tap(find.byKey(const Key('nav-account')));
        await tester.pumpAndSettle();
        final released = repo.gets;
        await tester.pump(const Duration(seconds: 30));
        expect(repo.gets, released);
        expect(events.connections, isEmpty);
        expect(events.active, 0);
        expect(tester.takeException(), isNull);
      } finally {
        await tester.pumpWidget(const SizedBox());
        router.dispose();
        showSummary.dispose();
        c.dispose();
        sessions.dispose();
      }
    },
  );

  testWidgets(
    'cancel response immediately reconciles the shared watcher and keeps pending',
    (tester) async {
      final sessions = SessionCoordinator(MemoryStore());
      await sessions.activate(session());
      final job = cloudJob(JobStatus.running);
      final repo = _CancelCloudJobs(
        job,
        cloudJob(JobStatus.cancelled, cancellationPending: true),
      );
      final events = _CountedEvents();
      final c = UploadController(
        repo,
        Sources(),
        Storage(),
        Journal(),
        events,
        sessions,
      )..synchronize();
      final release = c.retainProject('p');
      try {
        await tester.pump();
        expect(repo.gets, 1);
        await c.cancelJob(job);
        await tester.pump();
        expect(repo.cancels, 1);
        // 取消响应立即校正，终态 pending 关闭 SSE 但保留 15 秒 GET。
        expect(repo.gets, 2);
        expect(c.jobsFor('p').single.cancellationPending, isTrue);
        expect(events.active, 0);
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, 3);
        // 清理/取消收敛后停止。
        repo.value = cloudJob(JobStatus.cancelled);
        await tester.pump(const Duration(seconds: 15));
        await tester.pump();
        expect(repo.gets, 4);
        await tester.pump(const Duration(seconds: 30));
        expect(repo.gets, 4);
        release();
        await tester.pump(const Duration(seconds: 30));
        expect(repo.gets, 4);
      } finally {
        await tester.pumpWidget(const SizedBox());
        c.dispose();
        sessions.dispose();
      }
    },
  );

  for (final fromCancel in [false, true]) {
    testWidgets(
      'older detail cannot replace pending cancellation from ${fromCancel ? 'cancel' : 'list'}',
      (tester) async {
        final sessions = SessionCoordinator(MemoryStore());
        await sessions.activate(session());
        final running = cloudJob(JobStatus.running);
        final cancelled = cloudJob(
          JobStatus.cancelled,
          cancellationPending: true,
          updatedAt: DateTime.utc(2026, 1, 2),
        );
        final repo = _CancelCloudJobs(running, cancelled);
        final events = _CountedEvents();
        final controller = UploadController(
          repo,
          Sources(),
          Storage(),
          Journal(),
          events,
          sessions,
        )..synchronize();
        final release = controller.retainProject('p');
        try {
          await tester.pump();
          expect(events.active, 1);
          final inFlight = Completer<Result<TrainingJob>>();
          repo.detail = inFlight.future;
          await tester.pump(const Duration(seconds: 15));
          expect(repo.gets, 2);

          final correction = Completer<Result<TrainingJob>>();
          repo.detail = correction.future;
          if (fromCancel) {
            await controller.cancelJob(running);
          } else {
            repo.value = cancelled;
            await controller.refresh('p');
          }
          expect(repo.gets, 3);
          expect(events.active, 0);
          inFlight.complete(Success(running));
          correction.complete(Success(running));
          await tester.pump();
          expect(controller.jobsFor('p').single, same(cancelled));
          expect(events.active, 0);
          repo.detail = null;
          await tester.pump(const Duration(seconds: 5));
          expect(repo.gets, 4);
          expect(controller.jobsFor('p').single, same(cancelled));
        } finally {
          release();
          controller.dispose();
          sessions.dispose();
        }
      },
    );
  }

  testWidgets(
    'first-load pending cancellation seeds watcher and rejects older detail',
    (tester) async {
      final sessions = SessionCoordinator(MemoryStore());
      await sessions.activate(session());
      final pending = cloudJob(
        JobStatus.cancelled,
        cancellationPending: true,
        updatedAt: DateTime.utc(2026, 1, 2),
      );
      final repo = _CloudJobs(pending);
      final heldDetail = Completer<Result<TrainingJob>>();
      repo.detail = heldDetail.future;
      final events = _CountedEvents();
      final controller = UploadController(
        repo,
        Sources(),
        Storage(),
        Journal(),
        events,
        sessions,
      )..synchronize();
      final release = controller.retainProject('p');
      try {
        await tester.pump();
        await tester.pump();
        expect(controller.jobsFor('p').single, same(pending));
        expect(repo.gets, 1);
        expect(
          events.connections,
          isEmpty,
        ); // Seeded terminal jobs never open SSE.

        heldDetail.complete(
          Success(
            cloudJob(JobStatus.cancelled, updatedAt: DateTime.utc(2026, 1, 1)),
          ),
        );
        await tester.pump();
        expect(controller.jobsFor('p').single, same(pending));

        repo.detail = null;
        await tester.pump(const Duration(seconds: 5));
        await tester.pump();
        expect(repo.gets, 2);
        expect(controller.jobsFor('p').single, same(pending));
        expect(events.connections, isEmpty);
      } finally {
        release();
        controller.dispose();
        sessions.dispose();
      }
    },
  );

  testWidgets('job delete rechecks pending state and uses the dataset ID', (
    tester,
  ) async {
    final sessions = SessionCoordinator(MemoryStore());
    await sessions.activate(session());
    final repo = _CloudJobs(
      cloudJob(JobStatus.completed),
      datasetId: 'dataset-1',
    );
    final controller = UploadController(
      repo,
      Sources(),
      Storage(),
      Journal(),
      Events(),
      sessions,
    )..synchronize();
    try {
      await controller.refresh('p');
      final stale = controller.datasetsFor('p').single;
      expect(stale.id, isNot(stale.job!.id));
      repo.value = cloudJob(JobStatus.cancelled, cancellationPending: true);
      await controller.refresh('p');
      await controller.deleteJob(stale.job!);
      expect(repo.deletedIds, isEmpty);
      expect(controller.error?.code, 'job_state');
      expect(controller.datasetsFor('p').single.id, stale.id);

      repo.value = cloudJob(JobStatus.cancelled);
      await controller.refresh('p');
      await controller.deleteJob(controller.jobsFor('p').single);
      expect(repo.deletedIds, [stale.id]);
      expect(controller.datasetsFor('p'), isEmpty);
    } finally {
      controller.dispose();
      sessions.dispose();
    }
  });

  testWidgets(
    'stale jobless dataset confirmation cannot delete a pending job',
    (tester) async {
      final sessions = SessionCoordinator(MemoryStore());
      await sessions.activate(session());
      final repo = _CloudJobs(
        cloudJob(JobStatus.cancelled, cancellationPending: true),
        datasetId: 'dataset-1',
      );
      final controller = UploadController(
        repo,
        Sources(),
        Storage(),
        Journal(),
        Events(),
        sessions,
      )..synchronize();
      try {
        await controller.refresh('p');
        final current = controller.datasetsFor('p').single;
        final stale = Dataset(
          id: current.id,
          projectId: current.projectId,
          name: current.name,
          status: current.status,
          imageCount: current.imageCount,
          sizeBytes: current.sizeBytes,
          createdAt: current.createdAt,
          updatedAt: current.updatedAt,
        );
        await controller.deleteDataset(stale);
        expect(repo.deletedIds, isEmpty);
        expect(controller.datasetsFor('p').single.id, current.id);
      } finally {
        controller.dispose();
        sessions.dispose();
      }
    },
  );
}
