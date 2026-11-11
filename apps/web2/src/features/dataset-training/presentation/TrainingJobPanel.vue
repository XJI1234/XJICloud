<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import AppButton from '@/presentation/components/AppButton.vue'
import { useFormatDateTime } from '@/presentation/composables/useAppLocale'
import { formatDomainError } from '@/presentation/errors'
import { useDatasetTraining } from '@/features/dataset-training/presentation/composables/useDatasetTraining'
import type { JobStatus, TrainingJob } from '@/features/dataset-training/domain/entities/training-job.entity'

const props = defineProps<{
  projectId: string | null
}>()

const training = useDatasetTraining()
const { t } = useI18n()
const { formatDateTime } = useFormatDateTime()

const jobs = ref<TrainingJob[]>([])
const disconnected = ref<string[]>([])
const loading = ref(false)
const loadError = ref('')
const actionError = ref('')
const actionMessage = ref('')
let loadGeneration = 0
let disposed = false

const statusLabel = computed<Record<JobStatus, string>>(() => ({
  PENDING: t('training.status.pending'),
  UPLOADING: t('training.status.uploading'),
  QUEUED: t('training.status.queued'),
  RUNNING: t('training.status.running'),
  COMPLETED: t('training.status.completed'),
  FAILED: t('training.status.failed'),
  CANCELLED: t('training.status.cancelled'),
}))

function badgeClass(status: JobStatus) {
  switch (status) {
    case 'COMPLETED':
      return 'cloud-badge--success'
    case 'FAILED':
    case 'CANCELLED':
      return 'cloud-badge--danger'
    case 'RUNNING':
      return 'cloud-badge--warning'
    default:
      return 'cloud-badge--info'
  }
}

// Load jobs only while this component owns the result.
async function loadJobs() {
  if (disposed) return
  const requestGeneration = ++loadGeneration
  const requestedProjectId = props.projectId
  if (!requestedProjectId) {
    jobs.value = []
    loading.value = false
    loadError.value = ''
    return
  }
  loading.value = true
  loadError.value = ''
  const [error, data] = await training.list(requestedProjectId)
  if (disposed || requestGeneration !== loadGeneration || requestedProjectId !== props.projectId) {
    return
  }
  loading.value = false
  if (error) {
    loadError.value = formatDomainError(t, error)
    return
  }
  training.watchHub.replaceAll(data ?? [])
  jobs.value = training.watchHub.jobs()
  for (const job of jobs.value) {
    if (training.shouldWatchJob(job)) {
      training.watchHub.watch(job.id)
    }
  }
}

function computeStatusLabel(job: TrainingJob) {
  switch (training.computeStatusCategory(job.computeStatus, job.cloudStatus)) {
    case 'waiting':
      return t('training.compute.waiting')
    case 'starting':
      return t('training.compute.starting')
    case 'running':
      return t('training.compute.running')
    case 'succeeded':
      return t('training.compute.succeeded')
    case 'failed':
      return t('training.compute.failed')
    case 'cancelled':
      return t('training.compute.cancelled')
    default:
      return ''
  }
}

const stopWatch = training.watchHub.subscribe(() => {
  jobs.value = training.watchHub.jobs()
  disconnected.value = jobs.value.filter(job => training.watchHub.connectionFailed(job.id)).map(job => job.id)
})

watch(
  () => props.projectId,
  () => {
    training.watchHub.clear()
    void loadJobs()
  },
)

onMounted(() => {
  void loadJobs()
})

onBeforeUnmount(() => {
  disposed = true
  loadGeneration += 1
  stopWatch()
  training.watchHub.clear()
})

// Ignore mutation results after the component has unmounted.
async function mutate(job: TrainingJob) {
  actionError.value = ''
  actionMessage.value = ''
  const action = training.jobMutation(job)
  if (!action) {
    return
  }
  const confirmKey = action === 'cancel' ? 'training.cancelConfirm' : 'training.deleteConfirm'
  if (!window.confirm(t(confirmKey))) {
    return
  }
  const [error] = await training.cancelOrDelete(job)
  if (disposed) return
  if (error) {
    actionError.value = formatDomainError(t, error)
    return
  }
  if (action === 'cancel') {
    actionMessage.value = t('training.cancellationAccepted')
  }
  await loadJobs()
}
</script>

<template>
  <section class="cloud-card training-job-panel">
    <div class="training-job-header">
      <h3 class="section-title">{{ t('training.title') }}</h3>
      <AppButton :disabled="!projectId" @click="loadJobs">{{ t('training.refresh') }}</AppButton>
    </div>
    <p v-if="!projectId" class="upload-empty-text">{{ t('training.openProjectFirst') }}</p>
    <p v-else-if="loading" class="upload-empty-text">{{ t('common.loading') }}</p>
    <p v-else-if="loadError" class="upload-error">{{ loadError }}</p>
    <p v-else-if="jobs.length === 0" class="upload-empty-text">{{ t('training.noJobs') }}</p>
    <div v-else class="training-job-list">
      <article v-for="job in jobs" :key="job.id" class="training-job-item">
        <div class="training-job-item__header">
          <div>
            <strong>{{ job.name }}</strong>
            <p class="training-job-meta">{{ formatDateTime(job.createdAt) }}</p>
            <p v-if="computeStatusLabel(job)" class="training-job-meta">
              {{ computeStatusLabel(job) }}
            </p>
          </div>
          <div class="training-job-item__header-actions">
            <span class="cloud-badge" :class="badgeClass(job.status)">
              {{ job.cancellationPending ? t('training.cancellationAccepted') : statusLabel[job.status] }}
            </span>
            <AppButton compact :disabled="!training.jobMutation(job)" @click="mutate(job)">
              {{
                training.isCleanupPending(job)
                  ? t('training.cleanupPending')
                  : job.cancellationPending
                    ? t('training.cancellationPending')
                    : training.isActiveJob(job.status)
                      ? t('training.cancelRecord')
                      : t('training.deleteRecord')
              }}
            </AppButton>
          </div>
        </div>
        <p v-if="job.cancellationPending" class="training-job-message">{{ t('training.cancellationPending') }}</p>
        <p v-if="training.isCleanupPending(job)" class="training-job-message">{{ t('training.cleanupPending') }}</p>
        <p v-if="job.computeStatusReason" class="training-job-message">
          {{ t('training.compute.reason', { reason: job.computeStatusReason }) }}
        </p>
        <div class="cloud-progress">
          <div class="cloud-progress-bar">
            <div class="cloud-progress-bar__fill" :style="{ width: `${job.progress}%` }" />
          </div>
          <span>{{ job.progress }}%</span>
        </div>
        <p v-if="job.stage || job.message" class="training-job-message">
          {{ job.stage }}<span v-if="job.message"> · {{ job.message }}</span>
        </p>
        <p v-if="disconnected.includes(job.id)" class="upload-error">
          {{ t('training.connectionLost') }}
          <AppButton compact @click="training.watchHub.stop(job.id); training.watchHub.watch(job.id)">{{ t('common.refresh') }}</AppButton>
        </p>
        <p v-if="job.errorMessage" class="upload-error">{{ job.errorMessage }}</p>
        <div v-if="job.downloadUrl" class="training-job-actions">
          <a class="app-btn app-btn--primary" :href="job.downloadUrl" target="_blank" rel="noopener">{{ t('training.downloadModel') }}</a>
        </div>
      </article>
    </div>
    <p v-if="actionError" class="upload-error">{{ actionError }}</p>
    <p v-if="actionMessage" class="upload-status">{{ actionMessage }}</p>
  </section>
</template>
