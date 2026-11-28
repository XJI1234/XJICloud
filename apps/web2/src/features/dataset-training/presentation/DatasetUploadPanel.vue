<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useProjectWorkspace } from '@/features/project/presentation/composables/useProjectWorkspace'
import AppButton from '@/presentation/components/AppButton.vue'
import WaitOverlay from '@/presentation/components/WaitOverlay.vue'
import { useWaitSession } from '@/presentation/composables/useWaitSession'
import { useFormatDateTime } from '@/presentation/composables/useAppLocale'
import { useTransferSpeed } from '@/presentation/composables/useTransferSpeed'
import { formatBytes } from '@/presentation/format'
import { formatDomainError } from '@/presentation/errors'
import { useDatasetTraining } from '@/features/dataset-training/presentation/composables/useDatasetTraining'
import DatasetRecommendationDialog from './DatasetRecommendationDialog.vue'
import { DomainError } from '@/shared/domain-error'
import type {
  DatasetPreparationProgress,
  FolderSummary,
  PreparedDataset,
  ProcessingRules,
  SkippedFile,
} from '@/features/dataset-training/domain/entities/dataset-preprocessing.entity'

type HandlingMode = 'manual' | 'automatic'
type RecommendationState = 'ready' | 'processing' | 'progress' | 'error'
type FolderClassification = { jpeg: number; nonJpeg: number; nonImage: number }
type RecommendationCounts = {
  upload: number
  unchanged: number
  convert: number
  ignored: number
  excluded: number
  notConverted?: number
}
const DETAIL_PAGE_SIZE = 10
type DetailRow =
  | { path: string; kind: 'prepared'; archivedName: string | null; action: 'kept' | 'converted' }
  | { path: string; kind: 'skipped'; reason: SkippedFile['reason']; error: string | null }
  | { path: string; kind: 'manual' }

const props = defineProps<{
  projectId: string
}>()

const emit = defineEmits<{ changed: [] }>()
const workspace = useProjectWorkspace()
const stopWorkspace = workspace.subscribe(() => {
  if (workspace.activeProjectId() !== props.projectId) { leaveUpload() }
})
onBeforeUnmount(stopWorkspace)
const training = useDatasetTraining()
const { t } = useI18n()
const { formatDateTime } = useFormatDateTime()

const folderInputRef = ref<HTMLInputElement | null>(null)
const datasetName = ref('')
const folderSummary = ref<FolderSummary | null>(null)
const mode = ref<HandlingMode | null>(null)
const scanFailed = ref(false)
const rules = ref<ProcessingRules>({ directories: null, nonImages: null, nonJpeg: null })
const preparedDataset = ref<PreparedDataset | null>(null)
const recommendationVisible = ref(false)
const recommendationState = ref<RecommendationState>('ready')
const recommendationProgress = ref<DatasetPreparationProgress>({ current: 0, total: 0 })
const recommendationError = ref('')
const detailPage = ref(0)
const processing = ref(false)
let preparationGeneration = 0
const pending = ref(false)
let uploadOwner: AbortController | null = null
const paused = ref(false)
const pausable = ref(false)
let resumeUpload: (() => void) | null = null

// Wake the queue on resume or interruption.
function wakeUpload() {
  resumeUpload?.()
  resumeUpload = null
}

// Wait between files without interrupting the current PUT.
async function waitForResume(owner: AbortController) {
  while (paused.value && !owner.signal.aborted) {
    await new Promise<void>((resolve) => { resumeUpload = resolve })
  }
}

function pauseUpload() { paused.value = true }
function continueUpload() { paused.value = false; wakeUpload() }
// Explicit cancellation also asks the server to delete the dataset.
function cancelUpload() {
  uploadOwner?.abort()
  wakeUpload()
  wait.hide()
}
// Leaving interrupts the transfer but retains its uploading record.
function leaveUpload() {
  preparationGeneration += 1
  processing.value = false
  resetFolder()
  uploadOwner?.abort('leave-page')
  wakeUpload()
  uploadOwner = null
  pending.value = false
  wait.hide()
}
onBeforeUnmount(leaveUpload)
watch(() => props.projectId, leaveUpload)
const uploadProgress = ref(0)
const { speedLabel, noteLoaded, resetSpeed } = useTransferSpeed()
const wait = useWaitSession()
const { waitView } = wait
const statusMessage = ref('')
const errorMessage = ref('')

const nestedFiles = computed(() => folderSummary.value?.sources.some((source) => source.nested) ?? false)
const hasRuleCategories = computed(
  () => folderSummary.value?.sources.some((source) => source.kind !== 'jpeg') ?? false,
)
const needsHandlingChoice = computed(() => nestedFiles.value || hasRuleCategories.value)

const folderRuleProjection = computed(() =>
  folderSummary.value ? training.resolveFolderRules(folderSummary.value, rules.value) : null,
)
const preparedProjection = computed(() =>
  preparedDataset.value ? training.projectPrepared(preparedDataset.value) : null,
)

const folderClassifications = computed<FolderClassification>(() => {
  const sources = folderSummary.value?.sources ?? []
  return {
    jpeg: sources.filter((source) => source.kind === 'jpeg').length,
    nonJpeg: sources.filter((source) => source.kind === 'non-jpeg').length,
    nonImage: sources.filter((source) => source.kind === 'non-image').length,
  }
})

const hasNonJpegImages = computed(() => folderClassifications.value.nonJpeg > 0)
const hasNonImageFiles = computed(() => folderClassifications.value.nonImage > 0)
const recommendationCounts = computed<RecommendationCounts>(() => {
  const projection = folderRuleProjection.value
  if (!projection) return { upload: 0, unchanged: 0, convert: 0, ignored: 0, excluded: 0 }
  const converting = rules.value.nonJpeg === 'convert'
  const converted = converting ? projection.nonJpegSources.length : 0
  return {
    upload: projection.jpegSources.length + converted,
    unchanged: projection.jpegSources.length,
    convert: converted,
    ignored: projection.nonImageSources.length,
    excluded: projection.excludedSources.length + projection.nonJpegSources.length - converted,
    notConverted: projection.nonJpegSources.length - converted,
  }
})

const showNonImageRules = computed(() => (folderRuleProjection.value?.nonImageSources.length ?? 0) > 0)
const showNonJpegRules = computed(() => (folderRuleProjection.value?.nonJpegSources.length ?? 0) > 0)
const showManualReselectPrompt = computed(
  () => mode.value === 'manual' || (folderRuleProjection.value?.manualCategories.length ?? 0) > 0,
)

const automaticRulesComplete = computed(() => {
  const projection = folderRuleProjection.value
  return mode.value === 'automatic' && projection !== null &&
    projection.unresolvedCategories.length === 0 && projection.manualCategories.length === 0
})

const canConfirm = computed(
  () =>
    !processing.value &&
    !pending.value &&
    preparedDataset.value !== null &&
    preparedProjection.value?.canArchive === true,
)
const uploadButtonLabel = computed(() => preparedProjection.value
  ? t('dataset.uploadSuccessfulImages', { count: preparedProjection.value.imageCount })
  : t('dataset.startUpload'))

const hasConversionFailures = computed(
  () => (preparedProjection.value?.skipped.conversionFailed ?? 0) > 0,
)
const folderActionLabel = computed(() =>
  mode.value === 'manual' || scanFailed.value || hasConversionFailures.value
    ? t('dataset.reselectFolder')
    : t('dataset.selectFolder'),
)

const manualSources = computed(() => {
  const projection = folderRuleProjection.value
  if (!projection || !mode.value) return []
  if (mode.value === 'manual') return projection.scopedSources.filter((source) => source.kind !== 'jpeg')
  return projection.manualCategories.flatMap((category) =>
    category === 'nonImages' ? projection.nonImageSources : projection.nonJpegSources,
  )
})

const detailRows = computed<DetailRow[]>(() => {
  const projection = preparedProjection.value
  if (projection) {
    return projection.entries.map((entry): DetailRow => entry.action
      ? {
          path: entry.sourceRelativePath,
          kind: 'prepared',
          archivedName: entry.archivedName,
          action: entry.action,
        }
      : {
          path: entry.sourceRelativePath,
          kind: 'skipped',
          reason: entry.reason!,
          error: entry.error ? formatDomainError(t, entry.error) : null,
        })
      .sort((left, right) => {
        const leftFailed = left.kind === 'skipped' && left.reason === 'conversion-failed'
        const rightFailed = right.kind === 'skipped' && right.reason === 'conversion-failed'
        if (leftFailed !== rightFailed) return leftFailed ? -1 : 1
        return left.path < right.path ? -1 : left.path > right.path ? 1 : 0
      })
  }
  return manualSources.value.map((source) => ({ path: source.relativePath, kind: 'manual' }))
})

const detailPageCount = computed(() => Math.max(1, Math.ceil(detailRows.value.length / DETAIL_PAGE_SIZE)))
const visibleDetails = computed(() => detailRows.value.slice(
  detailPage.value * DETAIL_PAGE_SIZE, (detailPage.value + 1) * DETAIL_PAGE_SIZE,
))

// Generate a default name from the local time.
function defaultDatasetName() {
  return t('dataset.defaultName', { time: formatDateTime(new Date()) })
}

// Map a skipped file reason to its translated label.
function skippedReasonLabelKey(reason: SkippedFile['reason']) {
  switch (reason) {
    case 'directory-excluded': return 'dataset.directoryExcluded'
    case 'non-image-ignored': return 'dataset.nonImageIgnored'
    case 'not-converted': return 'dataset.recommendationNotConverted'
    case 'conversion-failed': return 'dataset.conversionFailed'
  }
}

// Clear the prepared preview when the rules change.
function clearPreparedResult() {
  preparedDataset.value = null
  detailPage.value = 0
  statusMessage.value = ''
  errorMessage.value = ''
}

// Start with the recommended scope and category rules for the selected folder.
function rulesForSelection(summary: FolderSummary): ProcessingRules {
  return {
    directories: summary.sources.some((source) => source.nested) ? 'recursive' : 'root-only',
    nonImages: summary.sources.some((source) => source.kind === 'non-image') ? 'ignore' : null,
    nonJpeg: summary.sources.some((source) => source.kind === 'non-jpeg') ? 'convert' : null,
  }
}

// Store only the preparation result for the current project and selection.
async function applyRules(
  summary: FolderSummary,
  selectedRules: ProcessingRules,
  generation: number,
  onProgress?: (progress: DatasetPreparationProgress) => void,
): Promise<boolean> {
  const [error, result] = await training.prepare({ summary, rules: selectedRules, onProgress })
  if (generation !== preparationGeneration) return false
  if (error || !result) {
    preparedDataset.value = null
    errorMessage.value = formatDomainError(t, error)
    if (error?.code === 'DATASET_MANUAL_REQUIRED') {
      statusMessage.value = t('dataset.manualReselect')
    }
    return false
  }

  preparedDataset.value = result
  detailPage.value = 0
  const projection = training.projectPrepared(result)
  if (projection.archiveError === 'DATASET_NO_IMAGES') {
    statusMessage.value = t('dataset.noImagesPrepared')
    return true
  }
  if (projection.archiveError === 'DATASET_TOO_MANY_IMAGES') {
    errorMessage.value = formatDomainError(t, new DomainError('DATASET_TOO_MANY_IMAGES'))
    return false
  }
  statusMessage.value = ''
  return true
}

// Drop the selected folder and its derived state together.
function resetFolder() {
  folderSummary.value = null
  mode.value = null
  scanFailed.value = false
  recommendationVisible.value = false
  recommendationState.value = 'ready'
  recommendationProgress.value = { current: 0, total: 0 }
  recommendationError.value = ''
  rules.value = { directories: null, nonImages: null, nonJpeg: null }
  clearPreparedResult()
}

// Inspect folder files, taking the direct path for a flat JPEG-only selection.
async function handleFolderSelect(event: Event) {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  if (files.length === 0 || processing.value || pending.value) return

  resetFolder()
  const generation = ++preparationGeneration
  processing.value = true

  try {
    const [error, summary] = await training.inspectFolder(files)
    if (generation !== preparationGeneration) return
    if (error || !summary) {
      scanFailed.value = true
      errorMessage.value = formatDomainError(t, error)
      return
    }

    folderSummary.value = summary
    rules.value = rulesForSelection(summary)
    if (!datasetName.value.trim()) datasetName.value = defaultDatasetName()

    const isDirectJpegFolder = summary.sources.length > 0 && summary.sources.every(
      (source) => !source.nested && source.kind === 'jpeg',
    )
    if (isDirectJpegFolder) {
      await applyRules(summary, rules.value, generation)
    } else {
      processing.value = false
      mode.value = 'automatic'
      recommendationVisible.value = true
    }
  } catch (error) {
    if (generation === preparationGeneration) {
      scanFailed.value = true
      errorMessage.value = formatDomainError(t, error)
    }
  } finally {
    if (generation === preparationGeneration) processing.value = false
  }
}

// Switch between manual and automatic handling.
function selectMode(nextMode: HandlingMode) {
  if (processing.value || pending.value) return
  mode.value = nextMode
  clearPreparedResult()
}

// Leave the recommendation untouched and let the user organize files locally.
function enterManualMode() {
  if (processing.value || pending.value) return
  recommendationVisible.value = false
  recommendationState.value = 'ready'
  recommendationProgress.value = { current: 0, total: 0 }
  recommendationError.value = ''
  mode.value = 'manual'
  clearPreparedResult()
  statusMessage.value = t('dataset.manualReselect')
}

// Run the current recommendation through the existing preprocessing flow.
function acceptRecommendation() {
  if (processing.value || pending.value || recommendationCounts.value.upload === 0) return
  mode.value = 'automatic'
  void processFolder()
}

// Update which directories are included.
function selectDirectoryScope(scope: NonNullable<ProcessingRules['directories']>) {
  if (processing.value || pending.value) return
  rules.value = { ...rules.value, directories: scope }
  clearPreparedResult()
}

// Update how non-image files are handled.
function selectNonImageRule(rule: NonNullable<ProcessingRules['nonImages']>) {
  if (processing.value || pending.value) return
  rules.value = { ...rules.value, nonImages: rule }
  clearPreparedResult()
}

// Update how non-JPEG images are handled.
function selectNonJpegRule(rule: NonNullable<ProcessingRules['nonJpeg']>) {
  if (processing.value || pending.value) return
  rules.value = { ...rules.value, nonJpeg: rule }
  clearPreparedResult()
}

// Apply explicitly selected preprocessing rules before enabling upload.
async function processFolder() {
  const summary = folderSummary.value
  if (!summary || !automaticRulesComplete.value || processing.value || pending.value) return
  clearPreparedResult()
  recommendationError.value = ''
  const total = rules.value.nonJpeg === 'convert' ? folderRuleProjection.value?.nonJpegSources.length ?? 0 : 0
  recommendationProgress.value = { current: 0, total }
  recommendationState.value = total > 0 ? 'progress' : 'processing'
  const generation = ++preparationGeneration
  processing.value = true
  let succeeded = false
  try {
    succeeded = await applyRules(summary, rules.value, generation, (progress) => {
      if (generation === preparationGeneration) recommendationProgress.value = progress
    })
    if (generation === preparationGeneration && succeeded && total > 0 && preparedDataset.value?.images.length === 0) {
      preparedDataset.value = null
      statusMessage.value = ''
      succeeded = false
    }
    if (generation === preparationGeneration && succeeded) {
      recommendationVisible.value = false
    } else if (generation === preparationGeneration && recommendationVisible.value) {
      recommendationError.value = errorMessage.value || t('dataset.recommendationError')
    }
  } catch (error) {
    if (generation !== preparationGeneration) return
    preparedDataset.value = null
    errorMessage.value = formatDomainError(t, error)
    recommendationError.value = errorMessage.value
    statusMessage.value = ''
  } finally {
    if (generation === preparationGeneration) {
      processing.value = false
      if (!succeeded && recommendationVisible.value) recommendationState.value = 'error'
    }
  }
}

// Submit the prepared archive through the existing resumable upload flow.
async function uploadArchive() {
  if (!preparedDataset.value || !canConfirm.value) return
  const [archiveError, archive] = training.archivePrepared(preparedDataset.value.images)
  if (archiveError || !archive) {
    errorMessage.value = formatDomainError(t, archiveError)
    return
  }
  const owner = new AbortController()
  uploadOwner = owner
  const hubGeneration = training.watchHub.generation()
  pending.value = true
  paused.value = false
  pausable.value = true
  uploadProgress.value = 0
  resetSpeed()
  errorMessage.value = ''
  statusMessage.value = t('dataset.requestingUrls')
  wait.showBusy(t('wait.uploading'), true)
  try {
    const [error, job] = await training.submit({
      signal: owner.signal,
      projectId: props.projectId,
      name: datasetName.value.trim() || defaultDatasetName(),
      archive,
      onCreated: () => emit('changed'),
      waitForResume: () => waitForResume(owner),
      onFinishing: () => { pausable.value = false },
      onProgress: (progress: { percent: number; loaded: number }) => {
        if (owner.signal.aborted || uploadOwner !== owner || hubGeneration !== training.watchHub.generation()) return
        uploadProgress.value = progress.percent
        noteLoaded(progress.loaded)
        statusMessage.value = t('dataset.uploadingOss')
        wait.showProgress(t('wait.uploading'), progress.percent, speedLabel.value, true)
      },
    })
    if (uploadOwner !== owner) return
    if (owner.signal.aborted) {
      if (error && error.code !== 'OPERATION_CANCELLED') errorMessage.value = t('dataset.deleteFailed', { reason: formatDomainError(t, error) })
      emit('changed')
      return
    }
    if (hubGeneration !== training.watchHub.generation()) {
      uploadProgress.value = 0
      statusMessage.value = ''
      wait.hide()
      return
    }
    if (error || !job) {
      errorMessage.value = formatDomainError(t, error)
      statusMessage.value = ''
      resetSpeed()
      wait.hide()
      return
    }
    emit('changed')
    uploadProgress.value = 100
    resetFolder()
    statusMessage.value = t('dataset.uploadComplete')
    wait.showDone(t('wait.done'), 100, speedLabel.value)
  } finally {
    if (uploadOwner === owner) { pending.value = false; pausable.value = false; paused.value = false; uploadOwner = null }
  }
}
</script>

<template>
  <section class="cloud-card dataset-upload-panel">
    <div class="dataset-upload-header">
      <div>
        <h3 class="section-title">{{ t('dataset.title') }}</h3>
      </div>
      <span class="cloud-badge cloud-badge--info">JPG / PNG / WebP / HEIF</span>
    </div>
    <label class="cloud-field">
      <span>{{ t('dataset.nameLabel') }}</span>
      <input
        v-model="datasetName"
        class="cloud-input"
        type="text"
        :placeholder="t('dataset.namePlaceholder')"
        :disabled="pending"
      />
    </label>
    <div class="dataset-upload-actions">
      <AppButton :disabled="processing || pending" @click="folderInputRef?.click()">
        {{ folderActionLabel }}
      </AppButton>
    </div>
    <input
      ref="folderInputRef"
      class="visually-hidden"
      type="file"
      webkitdirectory
      directory
      multiple
      :disabled="processing || pending"
      @change="handleFolderSelect"
    />

    <div v-if="folderSummary" class="dataset-folder-summary" aria-live="polite">
      <p>{{ t('dataset.folderSelected', { name: folderSummary.folderName }) }}</p>
      <div class="dataset-folder-classification">
        <span>{{ t('dataset.jpgClassification', { count: folderClassifications.jpeg }) }}</span>
        <span>{{ t('dataset.nonJpgClassification', { count: folderClassifications.nonJpeg }) }}</span>
        <span>{{ t('dataset.nonImageClassification', { count: folderClassifications.nonImage }) }}</span>
      </div>
    </div>

    <fieldset v-if="folderSummary && needsHandlingChoice && !recommendationVisible && mode === null" class="dataset-rule-group" :disabled="processing || pending">
      <legend>{{ t('dataset.handlingMode') }}</legend>
      <label class="dataset-rule-choice">
        <input type="radio" name="dataset-mode" :checked="mode === 'manual'" :disabled="processing || pending" @change="selectMode('manual')" />
        {{ t('dataset.manualMode') }}
      </label>
      <label class="dataset-rule-choice">
        <input type="radio" name="dataset-mode" :checked="mode === 'automatic'" :disabled="processing || pending" @change="selectMode('automatic')" />
        {{ t('dataset.automaticMode') }}
      </label>
    </fieldset>

    <p v-if="showManualReselectPrompt" class="upload-status">{{ t('dataset.manualReselect') }}</p>

    <div v-if="folderSummary && mode === 'automatic' && !recommendationVisible && !processing && !preparedDataset && !automaticRulesComplete" class="dataset-preprocessing-rules">
      <fieldset v-if="nestedFiles" class="dataset-rule-group" :disabled="processing || pending">
        <legend>{{ t('dataset.directoryRule') }}</legend>
        <label class="dataset-rule-choice">
          <input type="radio" name="dataset-directories" :checked="rules.directories === 'root-only'" :disabled="processing || pending" @change="selectDirectoryScope('root-only')" />
          {{ t('dataset.rootOnly') }}
        </label>
        <label class="dataset-rule-choice">
          <input type="radio" name="dataset-directories" :checked="rules.directories === 'recursive'" :disabled="processing || pending" @change="selectDirectoryScope('recursive')" />
          {{ t('dataset.includeSubfolders') }}
        </label>
      </fieldset>

      <template v-if="mode === 'automatic'">
        <fieldset v-if="showNonImageRules" class="dataset-rule-group" :disabled="processing || pending">
          <legend>{{ t('dataset.nonImageRule') }}</legend>
          <label class="dataset-rule-choice">
            <input type="radio" name="dataset-non-images" :checked="rules.nonImages === 'manual'" :disabled="processing || pending" @change="selectNonImageRule('manual')" />
            {{ t('dataset.manualNonImages') }}
          </label>
          <label class="dataset-rule-choice">
            <input type="radio" name="dataset-non-images" :checked="rules.nonImages === 'ignore'" :disabled="processing || pending" @change="selectNonImageRule('ignore')" />
            {{ t('dataset.ignoreNonImages') }}
          </label>
        </fieldset>

        <fieldset v-if="showNonJpegRules" class="dataset-rule-group" :disabled="processing || pending">
          <legend>{{ t('dataset.nonJpegRule') }}</legend>
          <label class="dataset-rule-choice">
            <input type="radio" name="dataset-non-jpeg" :checked="rules.nonJpeg === 'manual'" :disabled="processing || pending" @change="selectNonJpegRule('manual')" />
            {{ t('dataset.manualNonJpeg') }}
          </label>
          <label class="dataset-rule-choice">
            <input type="radio" name="dataset-non-jpeg" :checked="rules.nonJpeg === 'convert'" :disabled="processing || pending" @change="selectNonJpegRule('convert')" />
            {{ t('dataset.convertNonJpeg') }}
          </label>
        </fieldset>

        <AppButton :disabled="!automaticRulesComplete || processing || pending" @click="processFolder">
          {{ t('dataset.processFolder') }}
        </AppButton>
      </template>
    </div>

    <div v-if="preparedDataset || detailRows.length > 0" class="dataset-prepared-summary">
      <p v-if="preparedProjection" class="dataset-archive-summary">
        {{ t('dataset.resultSummary', {
          count: preparedProjection.imageCount,
          imageSize: formatBytes(preparedProjection.imageBytes),
          totalSize: preparedProjection.totalBytes === null
            ? t('dataset.archiveSizeUnavailable')
            : formatBytes(preparedProjection.totalBytes),
          scope: t(rules.directories === 'recursive' ? 'dataset.includeSubfolders' : 'dataset.rootOnly'),
          kept: preparedProjection.actions.kept,
          converted: preparedProjection.actions.converted,
          directoryExcluded: preparedProjection.skipped.directoryExcluded,
          nonImageIgnored: preparedProjection.skipped.nonImageIgnored,
          notConverted: preparedProjection.skipped.notConverted,
          conversionFailed: preparedProjection.skipped.conversionFailed,
        }) }}
      </p>
      <p v-if="preparedDataset && preparedDataset.skipped.some((item) => item.reason === 'conversion-failed')" class="upload-status">
        {{ t('dataset.manualReselect') }}
      </p>
      <div v-if="detailRows.length > 0" class="dataset-detail-list" :aria-label="t('dataset.fileDetails')">
        <ul>
          <li v-for="row in visibleDetails" :key="row.path" class="dataset-detail-row">
            <template v-if="row.kind === 'prepared'">
              <span class="dataset-detail-row__path">{{ row.path }}</span>
              <span class="dataset-detail-row__result">
                <template v-if="row.archivedName">{{ row.archivedName }} · </template>{{ t(row.action === 'kept' ? 'dataset.keptAction' : 'dataset.convertedAction') }}
              </span>
            </template>
            <template v-else-if="row.kind === 'manual'">
              <span class="dataset-detail-row__path">{{ row.path }}</span>
              <span class="dataset-detail-row__result">{{ t('dataset.manualAction') }}</span>
            </template>
            <template v-else>
              <span class="dataset-detail-row__path">{{ row.path }}</span>
              <span class="dataset-detail-row__result">{{ t(skippedReasonLabelKey(row.reason)) }}</span>
              <span v-if="row.error" class="dataset-detail-row__error">{{ row.error }}</span>
            </template>
          </li>
        </ul>
        <div v-if="detailRows.length > DETAIL_PAGE_SIZE" class="dataset-detail-pagination">
          <AppButton :disabled="detailPage === 0" @click="detailPage -= 1">{{ t('dataset.previousPage') }}</AppButton>
          <span>{{ t('dataset.detailPage', { current: detailPage + 1, total: detailPageCount }) }}</span>
          <AppButton :disabled="detailPage + 1 >= detailPageCount" @click="detailPage += 1">{{ t('dataset.nextPage') }}</AppButton>
        </div>
      </div>
    </div>

    <div class="dataset-upload-actions">
      <AppButton variant="primary" :disabled="!canConfirm" @click="uploadArchive">
        {{ pending ? t('common.uploading') : uploadButtonLabel }}
      </AppButton>
    </div>
    <p v-if="statusMessage" class="upload-status">{{ statusMessage }}</p>
    <p v-if="errorMessage" class="upload-error">{{ errorMessage }}</p>
    <DatasetRecommendationDialog
      :visible="recommendationVisible"
      :counts="recommendationCounts"
      :classification="folderClassifications"
      :include-subfolders="rules.directories === 'recursive'"
      :convert-non-jpeg="rules.nonJpeg === 'convert'"
      :show-subfolder-rule="nestedFiles"
      :show-conversion-rule="hasNonJpegImages"
      :show-non-image-rule="hasNonImageFiles"
      :state="recommendationState"
      :progress="recommendationProgress"
      :error="recommendationError"
      @update:include-subfolders="selectDirectoryScope($event ? 'recursive' : 'root-only')"
      @update:convert-non-jpeg="selectNonJpegRule($event ? 'convert' : 'exclude')"
      @manual="enterManualMode"
      @accept="acceptRecommendation"
      @retry="processFolder"
    />
    <WaitOverlay
      :cancellable="!waitView.complete"
      :pausable="pausable && !waitView.complete"
      :paused="paused"
      @pause="pauseUpload"
      @resume="continueUpload"
      @cancel="cancelUpload()"
      :visible="waitView.visible"
      :phase="waitView.phase"
      :title="waitView.title"
      :percent="waitView.percent"
      :speed="waitView.speed"
      :complete="waitView.complete"
      :await-confirm="waitView.awaitConfirm"
      @dismiss="wait.hide()"
    />
  </section>
</template>

<style scoped>
.dataset-upload-panel {
  display: grid;
  gap: 12px;
}

.dataset-folder-summary,
.dataset-prepared-summary {
  display: grid;
  gap: 8px;
  min-width: 0;
}

.dataset-folder-summary p,
.dataset-archive-summary {
  margin: 0;
}

.dataset-folder-classification {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
  color: var(--ink-muted);
  font-size: 13px;
}

.dataset-rule-group {
  min-width: 0;
  margin: 0;
  padding: 0;
  border: 0;
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
}

.dataset-rule-group legend {
  width: 100%;
  margin-bottom: 4px;
  font-weight: 600;
}

.dataset-rule-choice {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  min-height: 32px;
  color: var(--ink-muted);
  cursor: pointer;
}

.dataset-rule-group:disabled .dataset-rule-choice {
  cursor: default;
}

.dataset-preprocessing-rules {
  display: grid;
  gap: 12px;
}

.dataset-detail-list {
  min-width: 0;
  border-top: 1px solid var(--line);
}

.dataset-detail-list ul {
  display: grid;
  margin: 0;
  padding: 0;
  list-style: none;
}

.dataset-detail-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(140px, auto);
  gap: 3px 12px;
  padding: 8px 0;
  border-bottom: 1px solid var(--line);
  font-size: 13px;
}

.dataset-detail-row__path {
  min-width: 0;
  overflow-wrap: anywhere;
}

.dataset-detail-row__result,
.dataset-detail-row__error {
  color: var(--ink-muted);
  overflow-wrap: anywhere;
}

.dataset-detail-row__error {
  grid-column: 1 / -1;
}

.dataset-detail-pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-top: 10px;
}

@media (max-width: 560px) {
  .dataset-detail-row {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
