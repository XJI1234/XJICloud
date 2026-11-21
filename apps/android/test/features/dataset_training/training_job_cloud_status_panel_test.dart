import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:xjicloud_mobile/app/session_coordinator.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/dataset_manifest.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/job_event_port.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job_repository.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_output_port.dart';
import 'package:xjicloud_mobile/features/dataset_training/presentation/training_job_panel.dart';
import 'package:xjicloud_mobile/features/dataset_training/presentation/upload_controller.dart';
import 'package:xjicloud_mobile/shared/domain/cancellation.dart';
import 'package:xjicloud_mobile/shared/domain/domain_error.dart';
import 'package:xjicloud_mobile/shared/domain/result.dart';
import 'package:xjicloud_mobile/shared/l10n/app_localizations.dart';

import '../identity/session_policy_test.dart' show MemoryStore, session;
import 'submit_dataset_test.dart' show Journal, Storage, Sources;

/// 将训练任务放入对应的数据集列表行。
Dataset datasetForJob(TrainingJob job) => Dataset(
  id: job.id,
  projectId: job.projectId,
  name: job.name,
  status: DatasetStatus.ready,
  imageCount: 2,
  sizeBytes: 2,
  createdAt: job.createdAt,
  updatedAt: job.updatedAt,
  job: job,
);

class PanelJobs implements TrainingJobRepository {
  PanelJobs(this.jobs);
  final List<TrainingJob> jobs;
  @override
  Future<Result<List<Dataset>>> list(String projectId, int generation) async =>
      Success(jobs.map(datasetForJob).toList());
  @override
  Future<Result<TrainingJob>> get(String jobId, int generation) async =>
      Success(jobs.firstWhere((job) => job.id == jobId));
  @override
  Future<Result<DatasetTicket>> create(
    String projectId,
    String name,
    DatasetManifest manifest,
    int generation,
  ) async => const Failure(DomainError('unsupported'));
  @override
  Future<Result<Dataset>> complete(
    String projectId,
    String jobId,
    int generation,
  ) async => const Failure(DomainError('unsupported'));
  @override
  Future<Result<Dataset>> getDataset(
    String projectId,
    String datasetId,
    int generation,
  ) async => const Failure(DomainError('unsupported'));
  @override
  Future<Result<TrainingJob>> startTraining(
    String datasetId,
    int generation,
  ) async => const Failure(DomainError('unsupported'));
  @override
  Future<Result<TrainingJob>> cancel(String jobId, int generation) async =>
      const Failure(DomainError('unsupported'));
  @override
  Future<Result<void>> delete(String jobId, int generation) async =>
      const Failure(DomainError('unsupported'));
}

class PanelEvents implements JobEventPort {
  @override
  Stream<JobProgress> subscribe(String id, int g, Cancellation c) {
    final stream = StreamController<JobProgress>();
    c.listen(stream.close);
    return stream.stream;
  }
}

class PanelOutputs implements TrainingOutputPort {
  @override
  Future<Result<TrainingOutputRef>> download(
    String userId,
    String jobId,
    String url,
    Cancellation cancellation,
    void Function(int, int?) onProgress,
  ) async => Success(
    TrainingOutputRef(id: 'o', userId: userId, jobId: jobId, sizeBytes: 4),
  );
  @override
  Future<Result<void>> remove(TrainingOutputRef output) async =>
      const Success(null);
}

TrainingJob panelJob({
  String id = 'j',
  JobStatus status = JobStatus.completed,
  bool cancellationPending = false,
  bool cleanupPending = false,
  String? computeStatus,
  String? cloudStatus,
  String? computeStatusReason,
  int progress = 100,
}) => TrainingJob(
  id: id,
  projectId: 'p',
  name: 'scan',
  status: status,
  progress: progress,
  computeStatus: computeStatus,
  cloudStatus: cloudStatus,
  computeStatusReason: computeStatusReason,
  cancellationPending: cancellationPending,
  cleanupPending: cleanupPending,
  createdAt: DateTime.utc(2026),
  updatedAt: DateTime.utc(2026),
);

Future<(UploadController, SessionCoordinator)> pumpPanel(
  WidgetTester tester, {
  required List<TrainingJob> jobs,
  Locale locale = const Locale('en'),
  bool summary = false,
  bool withOutputs = false,
  double textScale = 1,
}) async {
  final sessions = SessionCoordinator(MemoryStore());
  await sessions.activate(session());
  final controller = UploadController(
    PanelJobs(jobs),
    Sources(),
    Storage(),
    Journal(),
    PanelEvents(),
    sessions,
    outputs: withOutputs ? PanelOutputs() : null,
  )..synchronize();
  await tester.pumpWidget(
    MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      builder: (context, child) => MediaQuery(
        data: MediaQuery.of(context)
            .copyWith(textScaler: TextScaler.linear(textScale)),
        child: child!,
      ),
      home: Scaffold(
        body: SingleChildScrollView(
          child: TrainingJobPanel(
            controller: controller,
            projectId: 'p',
            summary: summary,
          ),
        ),
      ),
    ),
  );
  await tester.pumpAndSettle();
  return (controller, sessions);
}

Future<void> disposePanel(
  WidgetTester tester,
  (UploadController, SessionCoordinator) panel,
) async {
  await tester.pumpWidget(const SizedBox());
  panel.$1.dispose();
  panel.$2.dispose();
}

void main() {
  testWidgets(
    'english panel shows cloud status, pending hints and no mutation',
    (tester) async {
      final panel = await pumpPanel(
        tester,
        jobs: [
          panelJob(
            status: JobStatus.cancelled,
            cancellationPending: true,
            cleanupPending: true,
            computeStatus: 'UNRECOGNIZED_CLOUD',
            cloudStatus: 'running',
            computeStatusReason: 'provider quota',
          ),
        ],
      );
      expect(find.text('Cancellation request accepted'), findsOneWidget);
      expect(find.text('Cancellation in progress'), findsOneWidget);
      expect(find.text('Cleaning up cloud resources'), findsOneWidget);
      expect(find.text('Compute task running'), findsOneWidget);
      expect(find.text('Status reason: provider quota'), findsOneWidget);
      expect(find.text('Cancel job'), findsNothing);
      expect(find.text('Delete dataset'), findsNothing);
      expect(find.text('Download training output'), findsNothing);
      await disposePanel(tester, panel);
    },
  );
  testWidgets(
    'chinese panel translates cloud status, pending hints and reason',
    (tester) async {
      final panel = await pumpPanel(
        tester,
        locale: const Locale('zh'),
        jobs: [
          panelJob(
            status: JobStatus.cancelled,
            cancellationPending: true,
            cleanupPending: true,
            computeStatus: 'FAILED',
            computeStatusReason: '提供方配额不足',
          ),
        ],
      );
      expect(find.text('已接受取消请求'), findsOneWidget);
      expect(find.text('取消中'), findsOneWidget);
      expect(find.text('正在清理云端资源'), findsOneWidget);
      expect(find.text('算力任务失败'), findsOneWidget);
      expect(find.text('状态原因：提供方配额不足'), findsOneWidget);
      expect(find.text('取消任务'), findsNothing);
      expect(find.text('删除数据集'), findsNothing);
      await disposePanel(tester, panel);
    },
  );
  testWidgets('active job with only cleanup pending can still be cancelled', (
    tester,
  ) async {
    final panel = await pumpPanel(
      tester,
      jobs: [
        panelJob(status: JobStatus.running, cleanupPending: true, progress: 40),
      ],
    );
    expect(find.text('Running'), findsOneWidget);
    expect(find.text('Cleaning up cloud resources'), findsNothing);
    expect(find.text('Cancellation in progress'), findsNothing);
    expect(find.text('Cancel job'), findsOneWidget);
    expect(find.text('Delete dataset'), findsNothing);
    await disposePanel(tester, panel);
  });
  testWidgets(
    'completed job without pending offers delete and output download',
    (tester) async {
      final panel = await pumpPanel(
        tester,
        jobs: [panelJob()],
        withOutputs: true,
      );
      expect(find.text('Completed'), findsOneWidget);
      expect(find.text('Delete dataset'), findsOneWidget);
      expect(find.text('Cancel job'), findsNothing);
      expect(find.text('Download training output'), findsOneWidget);
      await disposePanel(tester, panel);
    },
  );
  testWidgets('cleanup pending hides delete but keeps the completed download', (
    tester,
  ) async {
    final panel = await pumpPanel(
      tester,
      jobs: [panelJob(cleanupPending: true)],
      withOutputs: true,
    );
    expect(find.text('Cleaning up cloud resources'), findsOneWidget);
    expect(find.text('Delete dataset'), findsNothing);
    expect(find.text('Download training output'), findsOneWidget);
    await disposePanel(tester, panel);
  });
  testWidgets('summary shows pending hints without mutation buttons', (
    tester,
  ) async {
    final panel = await pumpPanel(
      tester,
      summary: true,
      jobs: [
        panelJob(
          status: JobStatus.failed,
          cancellationPending: true,
          cleanupPending: true,
          computeStatusReason: 'evicted',
        ),
      ],
      withOutputs: true,
    );
    expect(find.text('Cancellation in progress'), findsOneWidget);
    expect(find.text('Cleaning up cloud resources'), findsOneWidget);
    expect(find.text('Status reason: evicted'), findsOneWidget);
    expect(find.text('Cancel job'), findsNothing);
    expect(find.text('Delete dataset'), findsNothing);
    await disposePanel(tester, panel);
  });
  testWidgets('unknown cloud status shows no cloud status row', (tester) async {
    final panel = await pumpPanel(
      tester,
      jobs: [panelJob(computeStatus: 'SOMETHING_ELSE')],
    );
    expect(find.textContaining('Compute task'), findsNothing);
    await disposePanel(tester, panel);
  });
  testWidgets('long status reason stays readable at 200 percent text scale', (
    tester,
  ) async {
    final panel = await pumpPanel(
      tester,
      textScale: 2,
      jobs: [
        panelJob(computeStatus: 'PROVISIONING', computeStatusReason: 'x' * 240),
      ],
    );
    expect(find.text('Compute instance starting'), findsOneWidget);
    expect(tester.takeException(), isNull);
    await disposePanel(tester, panel);
  });
}
