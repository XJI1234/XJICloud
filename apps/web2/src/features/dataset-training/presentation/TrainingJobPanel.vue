<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import AppButton from '@/presentation/components/AppButton.vue'
import { formatBytes } from '@/presentation/format'
import { formatDomainError } from '@/presentation/errors'
import { useDatasetTraining } from '@/features/dataset-training/presentation/composables/useDatasetTraining'
import type { DatasetRow, TrainingJob, TrainingProvider } from '@/features/dataset-training/domain/entities/training-job.entity'
import { DEFAULT_TRAINING_PROVIDER, TRAINING_PROVIDERS } from '@/features/dataset-training/domain/services/training-provider.service'

const props = defineProps<{ projectId: string | null }>()
const training = useDatasetTraining()
const { t } = useI18n()
const rows = ref<DatasetRow[]>([])
const loading = ref(false)
const errorMessage = ref('')
const providerSelection = ref<Record<string, TrainingProvider>>({})
let generation = 0
let disposed = false

// Reload datasets while discarding results from obsolete projects.
async function refresh() {
  const projectId = props.projectId
  const current = ++generation
  if (!projectId) { rows.value = []; loading.value = false; return }
  loading.value = true
  const [error, data] = await training.list(projectId)
  if (disposed || current !== generation || projectId !== props.projectId) return
  loading.value = false
  if (error) { errorMessage.value = formatDomainError(t, error); return }
  errorMessage.value = ''
  const nextRows = data ?? []
  const jobs = nextRows.flatMap(row => row.job ? [row.job] : [])
  training.watchHub.replaceAll(jobs)
  const observed = training.watchHub.jobs()
  rows.value = nextRows.map(row => ({ ...row, job: row.job ? observed.find(job => job.id === row.job?.id) ?? row.job : null }))
  for (const job of jobs) if (training.shouldWatchJob(job)) training.watchHub.watch(job.id)
}
defineExpose({ refresh })

// Keep dataset rows synchronized with job progress snapshots.
const stopWatch = training.watchHub.subscribe(() => {
  const jobs = training.watchHub.jobs()
  rows.value = rows.value.map(row => ({ ...row, job: row.job ? jobs.find(job => job.id === row.job?.id) ?? row.job : null }))
})
watch(() => props.projectId, () => { rows.value = []; providerSelection.value = {}; training.watchHub.clear(); void refresh() })
onMounted(() => { void refresh() })
onBeforeUnmount(() => { disposed = true; generation++; stopWatch(); training.watchHub.clear() })

// The selection belongs to the next execution only; Aliyun is the default.
function providerFor(row: DatasetRow): TrainingProvider {
  return providerSelection.value[row.id] ?? DEFAULT_TRAINING_PROVIDER
}
function selectProvider(row: DatasetRow, event: Event) {
  const value = (event.target as HTMLSelectElement).value as TrainingProvider
  if (!TRAINING_PROVIDERS.includes(value)) return
  providerSelection.value = { ...providerSelection.value, [row.id]: value }
}
function resetProvider(row: DatasetRow) {
  const next = { ...providerSelection.value }
  delete next[row.id]
  providerSelection.value = next
}

// Start training or repeat a terminal job with the provider chosen for this execution.
async function start(row: DatasetRow) {
  const projectId = props.projectId
  const provider = providerFor(row)
  const [error] = await training.startTraining(row.id, provider)
  if (disposed || projectId !== props.projectId) return
  resetProvider(row)
  if (error) { errorMessage.value = formatDomainError(t, error); return }
  await refresh()
}

// Cancel an active job or delete its dataset.
async function mutate(row: DatasetRow) {
  const active = row.job && training.isActiveJob(row.job.status)
  if (!window.confirm(t(active ? 'training.cancelConfirm' : 'training.deleteConfirm'))) return
  const projectId = props.projectId
  const [error] = active && row.job ? await training.cancelJob(row.job.id) : await training.deleteDataset(row.id)
  if (disposed || projectId !== props.projectId) return
  if (error) { errorMessage.value = active ? formatDomainError(t, error) : t('dataset.deleteFailed', { reason: formatDomainError(t, error) }); return }
  await refresh()
}

// Respect pending cloud cleanup before enabling another action.
function canStart(row: DatasetRow) {
  const job = row.job
  return row.status === 'READY' && (!job || (['COMPLETED', 'FAILED', 'CANCELLED'].includes(job.status)
    && !job.cancellationPending && !job.cleanupPending))
}
function canMutate(job: TrainingJob | null) {
  return !job || (!job.cancellationPending && (training.isActiveJob(job.status) || !job.cleanupPending))
}
</script>

<template>
  <section class="cloud-card training-job-panel">
    <div class="training-job-header">
      <h3 class="section-title">{{ t('training.title') }}</h3>
      <AppButton :disabled="!projectId" @click="refresh">{{ t('training.refresh') }}</AppButton>
    </div>
    <p v-if="!projectId" class="upload-empty-text">{{ t('training.openProjectFirst') }}</p>
    <p v-else-if="loading && rows.length === 0" class="upload-empty-text">{{ t('common.loading') }}</p>
    <p v-else-if="rows.length === 0" class="upload-empty-text">{{ t('training.noJobs') }}</p>
    <div v-else class="training-job-list">
      <article v-for="row in rows" :key="row.id" class="training-job-item">
        <div class="training-job-item__header">
          <div>
            <strong>{{ row.name }}</strong>
            <p class="training-job-meta">{{ row.imageCount }} · {{ formatBytes(row.sizeBytes) }}</p>
          </div>
          <div class="training-job-item__header-actions">
            <span class="cloud-badge cloud-badge--info">{{ row.status === 'UPLOADING' ? t('training.status.uploading') : row.job ? t('training.status.' + row.job.status.toLowerCase()) : t('dataset.ready') + ' · ' + t('dataset.untrained') }}</span>
            <select
              v-if="canStart(row)"
              class="training-provider-select"
              :value="providerFor(row)"
              :aria-label="t('training.providerLabel')"
              @change="selectProvider(row, $event)"
            >
              <option v-for="provider in TRAINING_PROVIDERS" :key="provider" :value="provider">{{ t('training.provider.' + provider.toLowerCase()) }}</option>
            </select>
            <AppButton v-if="canStart(row)" compact @click="start(row)">{{ t('dataset.startTraining') }}</AppButton>
            <AppButton compact :disabled="!canMutate(row.job)" @click="mutate(row)">{{ row.job && training.isActiveJob(row.job.status) ? t('training.cancelRecord') : t('training.deleteRecord') }}</AppButton>
          </div>
        </div>
        <template v-if="row.job">
          <p v-if="row.job.cancellationPending">{{ t('training.cancellationPending') }}</p>
          <p v-if="training.isCleanupPending(row.job)">{{ t('training.cleanupPending') }}</p>
          <div class="cloud-progress"><div class="cloud-progress-bar"><div class="cloud-progress-bar__fill" :style="{ width: row.job.progress + '%' }" /></div><span>{{ row.job.progress }}%</span></div>
          <p v-if="row.job.message">{{ row.job.message }}</p>
          <p v-if="row.job.errorMessage" class="upload-error">{{ row.job.errorMessage }}</p>
          <a v-if="row.job.downloadUrl" :href="row.job.downloadUrl" target="_blank" rel="noopener">{{ t('training.downloadModel') }}</a>
        </template>
      </article>
    </div>
    <p v-if="errorMessage" class="upload-error">{{ errorMessage }}</p>
  </section>
</template>
