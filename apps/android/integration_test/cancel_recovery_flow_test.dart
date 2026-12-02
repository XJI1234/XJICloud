import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:integration_test/integration_test.dart';
import 'package:xjicloud_mobile/app/create_container.dart';
import 'package:xjicloud_mobile/app/product_app.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/training_job.dart';
import 'package:xjicloud_mobile/features/dataset_training/domain/upload_checkpoint_port.dart';
import 'package:xjicloud_mobile/shared/l10n/app_localizations.dart';

/// Waits for a real controller state instead of relying on frame settling.
Future<void> _until(
  WidgetTester tester,
  bool Function() ready, {
  required int seconds,
  required String reason,
}) async {
  for (var i = 0; i < seconds * 4; i++) {
    await tester.pump(const Duration(milliseconds: 250));
    if (ready()) break;
  }
  expect(ready(), isTrue, reason: reason);
}

/// Scrolls a real UI action into view and taps it once.
Future<void> _tapVisible(WidgetTester tester, Finder finder) async {
  expect(finder, findsOneWidget);
  await tester.ensureVisible(finder);
  await tester.pumpAndSettle();
  await tester.tap(finder);
  await tester.pump();
}

const _retryAcceptedComputeStatuses = {'PENDING', 'STARTING', 'RUNNING'};
const _terminalComputeStatuses = {
  'CANCELLED',
  'FAILED',
  'SUCCEEDED',
  'COMPLETED',
};

/// Requires fresh ECI evidence: any non-terminal status first, then launch states on retry.
bool _hasAcceptedCloudStatus(TrainingJob job, {required bool afterRetry}) {
  final status = job.computeStatus?.trim().toUpperCase();
  if (status == null || status.isEmpty) return false;
  return afterRetry
      ? _retryAcceptedComputeStatuses.contains(status)
      : !_terminalComputeStatuses.contains(status);
}

/// Taps a real UI action and confirms its visible dialog.
Future<void> _tapConfirmed(
  WidgetTester tester,
  Finder action,
  String title,
) async {
  await _tapVisible(tester, action);
  await tester.pumpAndSettle();
  final dialog = find.byType(AlertDialog);
  expect(dialog, findsOneWidget);
  await _tapVisible(
    tester,
    find.descendant(
      of: dialog,
      matching: find.widgetWithText(FilledButton, title),
    ),
  );
  await tester.pump();
}

/// Real cancel/recovery acceptance flow; the operator drives DocumentsUI.
///
/// Run on emulator-5554 with adb reverse and real local backend/OSS/ECI. Supply
/// API_BASE_URL=http://127.0.0.1:8080, a unique acceptanceProjectId and
/// acceptanceJobName, plus username/password when no session is restored.
void main() {
  IntegrationTestWidgetsFlutterBinding.ensureInitialized();
  const projectId = String.fromEnvironment('acceptanceProjectId');
  const name = String.fromEnvironment('acceptanceJobName');
  const username = String.fromEnvironment('username');
  const password = String.fromEnvironment('password');

  testWidgets(
    'cancel partial upload, ready recovery, and two cancelled trainings',
    timeout: const Timeout(Duration(minutes: 45)),
    (tester) async {
      expect(projectId, isNotEmpty);
      expect(name, isNotEmpty);
      final container = createContainer();
      final c = container.training!;
      final phases = <DatasetUploadPhase>[];
      final statuses = <String, List<JobStatus>>{};
      var expectingPartial = false, partialSeen = false;
      var partialSent = 0, partialTotal = 0;

      /// Records controller transitions and stops at the first partial PUT.
      void record() {
        final checkpoint = c.checkpoint;
        if (checkpoint != null &&
            (phases.isEmpty || phases.last != checkpoint.phase)) {
          phases.add(checkpoint.phase);
        }
        for (final job in c.jobsFor(projectId)) {
          final seen = statuses.putIfAbsent(job.id, () => []);
          if (seen.isEmpty || seen.last != job.status) seen.add(job.status);
        }
        if (expectingPartial &&
            c.busy &&
            c.sentBytes > 0 &&
            c.sentBytes < c.totalBytes) {
          expectingPartial = false;
          partialSeen = true;
          partialSent = c.sentBytes;
          partialTotal = c.totalBytes;
          c.pause();
        }
      }

      try {
        await tester.pumpWidget(
          ProductApp(
            container: container,
            initialLocation: '/projects/$projectId',
          ),
        );

        await _until(
          tester,
          () =>
              container.sessions.session != null ||
              find.byKey(const Key('username')).evaluate().isNotEmpty,
          seconds: 120,
          reason: 'Session restoration must reach login or the product.',
        );
        if (container.sessions.session == null) {
          expect(username, isNotEmpty);
          expect(password, isNotEmpty);
          await tester.enterText(find.byKey(const Key('username')), username);
          await tester.enterText(find.byKey(const Key('password')), password);
          await _tapVisible(tester, find.byKey(const Key('auth-submit')));
          await _until(
            tester,
            () => container.sessions.session != null,
            seconds: 120,
            reason: 'Real login did not complete.',
          );
        }
        await _until(
          tester,
          () => !c.restoring,
          seconds: 120,
          reason: 'Restored upload checkpoint read did not finish.',
        );

        // Resolve an old checkpoint through the same controller paths as the UI.
        if (c.checkpoint != null) {
          debugPrint('ACCEPTANCE: clearing restored upload checkpoint');
          c.pause();
          await _until(
            tester,
            () => !c.busy,
            seconds: 120,
            reason: 'Restored upload operation did not pause.',
          );
          if (c.checkpoint?.jobId == null) {
            await c.refresh(projectId);
            await _until(
              tester,
              () => !c.loading(projectId),
              seconds: 120,
              reason: 'Dataset lookup for the uncertain checkpoint failed.',
            );
            final matches = c
                .datasetsFor(projectId)
                .where((row) => row.name == c.checkpoint!.name)
                .toList();
            if (matches.length == 1) {
              await c.resolveCandidate(matches.single.id);
              await _until(
                tester,
                () => !c.busy,
                seconds: 120,
                reason: 'Restored candidate identity was not persisted.',
              );
            } else if (matches.isEmpty) {
              await c.confirmNoCreatedJob();
            } else {
              fail('Restored checkpoint matches multiple datasets.');
            }
          }
          if (c.checkpoint != null || c.draft != null) {
            expect(
              await c.discard(),
              isTrue,
              reason: 'Restored checkpoint could not be discarded.',
            );
          }
        }
        expect(c.checkpoint, isNull);
        expect(c.draft, isNull);
        expect(c.error, isNull);
        c.addListener(record);

        await c.refresh(projectId);
        await _until(
          tester,
          () => !c.loading(projectId),
          seconds: 120,
          reason: 'Dataset list did not load.',
        );
        expect(
          c.datasetsFor(projectId).where((row) => row.name == name),
          isEmpty,
          reason: 'Use a unique acceptanceJobName for this run.',
        );

        await _until(
          tester,
          () => find
              .byKey(const Key('project-upload-dataset'))
              .evaluate()
              .isNotEmpty,
          seconds: 120,
          reason: 'Project upload entry did not render.',
        );
        await _tapVisible(
          tester,
          find.byKey(const Key('project-upload-dataset')),
        );
        await tester.pumpAndSettle();
        final l = AppLocalizations.of(tester.element(find.byType(BottomSheet)));
        await _tapVisible(
          tester,
          find.descendant(
            of: find.byType(BottomSheet),
            matching: find.widgetWithText(FilledButton, l.uploadImages),
          ),
        );
        await tester.pumpAndSettle();
        await _until(
          tester,
          () => find
              .byKey(const Key('choose-dataset-images'))
              .evaluate()
              .isNotEmpty,
          seconds: 120,
          reason: 'Upload flow did not expose the dataset picker.',
        );

        // First selection: operator chooses a set large enough to expose a
        // partial PUT so the test can pause and discard the real upload.
        debugPrint(
          'ACCEPTANCE: first DocumentsUI picker is open; choose a large image set',
        );
        await _tapVisible(
          tester,
          find.byKey(const Key('choose-dataset-images')),
        );
        await _until(
          tester,
          () => c.draft != null || c.error != null,
          seconds: 600,
          reason: 'First external SAF selection did not produce a draft.',
        );
        expect(c.error, isNull);
        expect(c.draft, isNotNull);
        await tester.enterText(
          find.byKey(const Key('dataset-name-input')),
          name,
        );
        expectingPartial = true;
        await _tapVisible(tester, find.byKey(const Key('submit-dataset')));
        await _until(
          tester,
          () =>
              partialSeen ||
              c.error != null ||
              (!c.busy && c.checkpoint == null),
          seconds: 180,
          reason: 'First upload ended before a partial PUT could be paused.',
        );
        expect(
          partialSeen,
          isTrue,
          reason:
              'Choose a larger image set to expose partial upload progress.',
        );
        await _until(
          tester,
          () => !c.busy && c.paused && c.checkpoint != null,
          seconds: 120,
          reason: 'Paused upload did not reach a stable checkpoint.',
        );
        expect(partialSent, greaterThan(0));
        expect(partialSent, lessThan(partialTotal));
        expect(c.error?.code, anyOf(isNull, 'cancelled'));
        expect(
          phases,
          containsAllInOrder([
            DatasetUploadPhase.creating,
            DatasetUploadPhase.uploading,
          ]),
        );
        expect(phases, isNot(contains(DatasetUploadPhase.completing)));
        final firstDatasetId = c.checkpoint!.jobId;
        expect(firstDatasetId, isNotNull);
        await _tapConfirmed(
          tester,
          find.widgetWithText(TextButton, l.datasetDiscard),
          l.datasetDiscard,
        );
        await _until(
          tester,
          () => !c.busy && c.checkpoint == null && c.draft == null,
          seconds: 120,
          reason: 'Cancelled upload was not discarded.',
        );
        expect(c.error, isNull);
        await tester.pumpAndSettle();
        await c.refresh(projectId);
        await _until(
          tester,
          () => !c.loading(projectId),
          seconds: 120,
          reason: 'Dataset list did not refresh after upload cancellation.',
        );
        await tester.pumpAndSettle();
        expect(
          c.datasetsFor(projectId).any((row) => row.id == firstDatasetId),
          isFalse,
        );

        // Second selection: this upload must complete as READY.
        debugPrint(
          'ACCEPTANCE: DocumentsUI is open again; choose the READY dataset images',
        );
        await _tapVisible(
          tester,
          find.byKey(const Key('choose-dataset-images')),
        );
        await _until(
          tester,
          () => c.draft != null || c.error != null,
          seconds: 600,
          reason: 'Second external SAF selection did not produce a draft.',
        );
        expect(c.error, isNull);
        expect(c.draft, isNotNull);
        final secondPhaseStart = phases.length;
        await tester.enterText(
          find.byKey(const Key('dataset-name-input')),
          name,
        );
        await _tapVisible(tester, find.byKey(const Key('submit-dataset')));
        await _until(
          tester,
          () =>
              !c.busy &&
              c.checkpoint == null &&
              c
                  .datasetsFor(projectId)
                  .any(
                    (row) =>
                        row.name == name && row.status == DatasetStatus.ready,
                  ),
          seconds: 600,
          reason: 'Second dataset did not reach READY.',
        );
        expect(c.error, isNull);
        expect(c.draft, isNull);
        expect(
          phases.sublist(secondPhaseStart),
          containsAllInOrder([
            DatasetUploadPhase.creating,
            DatasetUploadPhase.uploading,
            DatasetUploadPhase.completing,
            DatasetUploadPhase.completed,
          ]),
        );
        final readyDataset = c
            .datasetsFor(projectId)
            .singleWhere((row) => row.name == name);
        expect(readyDataset.status, DatasetStatus.ready);
        expect(readyDataset.imageCount, greaterThan(0));
        expect(readyDataset.sizeBytes, greaterThan(0));

        /// Waits for active training plus real ECI acceptance evidence.
        Future<TrainingJob> waitCloudAccepted({
          required String datasetId,
          required bool afterRetry,
        }) async {
          await _until(
            tester,
            () => c
                .jobsFor(projectId)
                .any(
                  (job) =>
                      job.name == name &&
                      (job.status == JobStatus.queued ||
                          job.status == JobStatus.running) &&
                      !c.mutating(job.id) &&
                      !c.mutating(datasetId) &&
                      _hasAcceptedCloudStatus(job, afterRetry: afterRetry),
                ),
            seconds: 1800,
            reason: afterRetry
                ? 'Training retry did not expose fresh PENDING/STARTING/RUNNING computeStatus.'
                : 'Training did not expose a non-terminal computeStatus before activation.',
          );
          final job = c
              .jobsFor(projectId)
              .lastWhere(
                (job) =>
                    job.name == name &&
                    (job.status == JobStatus.queued ||
                        job.status == JobStatus.running) &&
                    _hasAcceptedCloudStatus(job, afterRetry: afterRetry),
              );
          expect(job.computeStatus, isNotNull);
          expect(_hasAcceptedCloudStatus(job, afterRetry: afterRetry), isTrue);
          expect(!c.mutating(job.id) && !c.mutating(datasetId), isTrue);
          return job;
        }

        /// Taps the visible start control and waits for it to become enabled.
        Future<void> startTraining() async {
          final control = find.widgetWithText(TextButton, l.startTraining);
          await _until(
            tester,
            () =>
                control.evaluate().length == 1 &&
                tester.widget<TextButton>(control).onPressed != null,
            seconds: 120,
            reason: 'Visible start-training action did not become enabled.',
          );
          await _tapVisible(tester, control);
        }

        /// Requires live ECI evidence, confirms the visible cancel, then waits.
        Future<TrainingJob> cancelAndConverge(
          TrainingJob job, {
          required bool afterRetry,
        }) async {
          final control = find.widgetWithText(TextButton, l.jobCancel);
          await _until(
            tester,
            () {
              final matches = c
                  .jobsFor(projectId)
                  .where((row) => row.id == job.id);
              return matches.length == 1 &&
                  control.evaluate().length == 1 &&
                  tester.widget<TextButton>(control).onPressed != null &&
                  _hasAcceptedCloudStatus(
                    matches.single,
                    afterRetry: afterRetry,
                  );
            },
            seconds: 120,
            reason: 'Visible cancel action did not become enabled with accepted ECI evidence.',
          );
          await _tapConfirmed(tester, control, l.jobCancel);
          await _until(
            tester,
            () =>
                !c.mutating(job.id) &&
                c
                    .jobsFor(projectId)
                    .any(
                      (row) =>
                          row.id == job.id && row.status == JobStatus.cancelled,
                    ),
            seconds: 600,
            reason: 'Cancel request did not become CANCELLED.',
          );
          await _until(
            tester,
            () => c
                .jobsFor(projectId)
                .any(
                  (row) =>
                      row.id == job.id &&
                      row.status == JobStatus.cancelled &&
                      !row.cancellationPending &&
                      !row.cleanupPending,
                ),
            seconds: 1800,
            reason: 'Cancellation/cleanup did not converge.',
          );
          expect(c.error, isNull);
          expect(c.listError(projectId), isNull);
          return c.jobsFor(projectId).singleWhere((row) => row.id == job.id);
        }

        // ALIYUN is the backend default because the Android repository omits a
        // provider field for this real start-training request.
        await startTraining();
        final firstRun = await waitCloudAccepted(
          datasetId: readyDataset.id,
          afterRetry: false,
        );
        expect(statuses[firstRun.id], contains(JobStatus.queued));
        final firstSettled = await cancelAndConverge(
          firstRun,
          afterRetry: false,
        );
        expect(firstSettled.status, JobStatus.cancelled);
        expect(firstSettled.cancellationPending, isFalse);
        expect(firstSettled.cleanupPending, isFalse);
        expect(firstSettled.errorMessage, isNull);

        await c.refresh(projectId);
        await _until(
          tester,
          () => !c.loading(projectId),
          seconds: 120,
          reason: 'Dataset list did not refresh after first cancellation.',
        );
        final afterFirst = c
            .datasetsFor(projectId)
            .singleWhere((row) => row.id == readyDataset.id);
        expect(afterFirst.status, DatasetStatus.ready);
        expect(afterFirst.job?.id, firstRun.id);
        expect(afterFirst.job?.status, JobStatus.cancelled);

        final retryStart = statuses[firstRun.id]!.length;
        await startTraining();
        final secondRun = await waitCloudAccepted(
          datasetId: readyDataset.id,
          afterRetry: true,
        );
        expect(secondRun.id, firstRun.id);
        expect(
          statuses[firstRun.id]!.sublist(retryStart),
          contains(JobStatus.queued),
        );
        final secondSettled = await cancelAndConverge(
          secondRun,
          afterRetry: true,
        );
        expect(secondSettled.id, firstRun.id);
        expect(secondSettled.status, JobStatus.cancelled);
        expect(secondSettled.cancellationPending, isFalse);
        expect(secondSettled.cleanupPending, isFalse);
        expect(secondSettled.errorMessage, isNull);

        await c.refresh(projectId);
        await _until(
          tester,
          () => !c.loading(projectId),
          seconds: 120,
          reason: 'Final dataset state did not refresh.',
        );
        final finalDataset = c
            .datasetsFor(projectId)
            .singleWhere((row) => row.id == readyDataset.id);
        expect(finalDataset.status, DatasetStatus.ready);
        expect(finalDataset.job?.id, firstRun.id);
        expect(finalDataset.job?.status, JobStatus.cancelled);
        expect(finalDataset.job?.cancellationPending, isFalse);
        expect(finalDataset.job?.cleanupPending, isFalse);
        expect(c.error, isNull);
        expect(c.listError(projectId), isNull);
        expect(tester.takeException(), isNull);
      } finally {
        c.removeListener(record);
        await tester.pumpWidget(const SizedBox());
      }
    },
  );
}
