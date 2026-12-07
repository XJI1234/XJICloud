<script setup lang="ts">
import { computed, useId } from 'vue'
import { useI18n } from 'vue-i18n'
import AppButton from '@/presentation/components/AppButton.vue'
import AppSheet from '@/presentation/components/AppSheet.vue'

const props = withDefaults(defineProps<{
  visible: boolean
  counts: { upload: number; unchanged: number; convert: number; ignored: number; excluded: number; notConverted?: number }
  classification?: { jpeg: number; nonJpeg: number; nonImage: number }
  includeSubfolders?: boolean
  convertNonJpeg?: boolean
  showSubfolderRule?: boolean
  showConversionRule?: boolean
  showNonImageRule?: boolean
  state?: 'ready' | 'processing' | 'progress' | 'error'
  progress?: { current: number; total: number }
  error?: string
  disabled?: boolean
}>(), {
  classification: () => ({ jpeg: 0, nonJpeg: 0, nonImage: 0 }),
  includeSubfolders: true,
  convertNonJpeg: true,
  showSubfolderRule: true,
  showConversionRule: true,
  showNonImageRule: true,
  state: 'ready',
  progress: () => ({ current: 0, total: 0 }),
  error: '',
  disabled: false,
})
const emit = defineEmits<{ accept: []; manual: []; retry: []; 'update:includeSubfolders': [value: boolean]; 'update:convertNonJpeg': [value: boolean] }>()
const { t } = useI18n()
const titleId = `dataset-recommendation-title-${useId()}`
const hasProgress = computed(() => props.state === 'progress' && props.progress.total > 0)
const percent = computed(() => hasProgress.value
  ? Math.max(0, Math.min(100, Math.round(props.progress.current / props.progress.total * 100)))
  : 0)
const canAccept = computed(() => !props.disabled && props.state === 'ready' && props.counts.upload > 0)
const canManual = computed(() => !props.disabled && (props.state === 'ready' || props.state === 'error'))
// Keep preview values static and let the owning flow decide when to update them.
function updateSubfolders(event: Event) {
  emit('update:includeSubfolders', (event.target as HTMLInputElement).checked)
}
function updateConversion(event: Event) {
  emit('update:convertNonJpeg', (event.target as HTMLInputElement).checked)
}
// Leave the plan only when processing is not active.
function requestManual() {
  if (canManual.value) emit('manual')
}
// Accept only a ready plan with an uploadable result.
function acceptPlan() {
  if (canAccept.value) emit('accept')
}
</script>

<template>
  <AppSheet :visible="visible" :labelled-by="titleId" :title="t('dataset.recommendationTitle')" @close="requestManual">
    <template #header>
      <div class="recommendation-header">
        <div><p class="recommendation-eyebrow">{{ t('dataset.recommendationEyebrow') }}</p><h2 :id="titleId" class="app-sheet__title">{{ t('dataset.recommendationTitle') }}</h2></div>
        <AppButton compact :disabled="!canManual" :aria-label="t('common.close')" @click="requestManual">×</AppButton>
      </div>
    </template>
    <div class="recommendation-content" :aria-busy="state === 'processing' || state === 'progress'">
      <p class="recommendation-intro">{{ t('dataset.recommendationIntro') }}</p>
      <div class="recommendation-classification">
        <span>{{ t('dataset.jpgClassification', { count: classification.jpeg }) }}</span>
        <span>{{ t('dataset.nonJpgClassification', { count: classification.nonJpeg }) }}</span>
        <span>{{ t('dataset.nonImageClassification', { count: classification.nonImage }) }}</span>
      </div>
      <fieldset v-if="showSubfolderRule || showConversionRule || showNonImageRule" class="recommendation-rules" :disabled="disabled || state !== 'ready'">
        <legend>{{ t('dataset.recommendationRules') }}</legend>
        <label v-if="showSubfolderRule" class="recommendation-rule"><input type="checkbox" :checked="includeSubfolders" @change="updateSubfolders"> <span>{{ t('dataset.includeSubfolders') }}</span></label>
        <label v-if="showConversionRule" class="recommendation-rule"><input type="checkbox" :checked="convertNonJpeg" @change="updateConversion"> <span>{{ t('dataset.convertNonJpeg') }}</span></label>
        <p v-if="showNonImageRule" class="recommendation-note">{{ t('dataset.recommendationIgnore') }}</p>
      </fieldset>
      <section class="recommendation-preview" :aria-label="t('dataset.recommendationPreview')" aria-live="polite" aria-atomic="true">
        <h3>{{ t('dataset.recommendationPreview') }}</h3>
        <dl><div><dt>{{ t('dataset.recommendationUpload') }}</dt><dd>{{ counts.upload }}</dd></div><div><dt>{{ t('dataset.recommendationUnchanged') }}</dt><dd>{{ counts.unchanged }}</dd></div><div><dt>{{ t('dataset.recommendationConvert') }}</dt><dd>{{ counts.convert }}</dd></div><div><dt>{{ t('dataset.recommendationIgnored') }}</dt><dd>{{ counts.ignored }}</dd></div><div><dt>{{ t('dataset.recommendationExcluded') }}</dt><dd>{{ counts.excluded }}</dd></div><div v-if="(counts.notConverted ?? 0) > 0"><dt>{{ t('dataset.recommendationNotConverted') }}</dt><dd>{{ counts.notConverted }}</dd></div></dl>
      </section>
      <div v-if="state === 'processing' || state === 'progress'" class="recommendation-state" role="status" aria-live="polite">
        <template v-if="hasProgress"><span>{{ t('dataset.recommendationProgress', progress) }}</span><div class="recommendation-progress" role="progressbar" :aria-label="t('dataset.recommendationProgress', progress)" :aria-valuenow="percent" aria-valuemin="0" aria-valuemax="100"><span :style="{ width: `${percent}%` }" /></div><span>{{ percent }}%</span></template>
        <span v-else>{{ t('common.processing') }}</span>
      </div>
      <div v-else-if="state === 'error'" class="recommendation-error" role="alert"><span>{{ error || t('dataset.recommendationError') }}</span><AppButton :disabled="disabled" @click="emit('retry')">{{ t('dataset.recommendationRetry') }}</AppButton></div>
    </div>
    <template #footer><div class="recommendation-actions"><AppButton :disabled="!canManual" @click="requestManual">{{ t('dataset.recommendationManual') }}</AppButton><AppButton variant="primary" :disabled="!canAccept" @click="acceptPlan">{{ t('dataset.recommendationAccept') }}</AppButton></div></template>
  </AppSheet>
</template>

<style scoped>
.recommendation-content { display:grid; gap:18px; min-width:0; }
.recommendation-header { display:flex; align-items:flex-start; justify-content:space-between; gap:12px; }
.recommendation-eyebrow { margin:0 0 4px; color:var(--accent); font-size:12px; font-weight:700; letter-spacing:.04em; }
.recommendation-intro { margin:0; color:var(--ink-muted); }
.recommendation-classification { display:flex; flex-wrap:wrap; gap:6px 16px; color:var(--ink-muted); font-size:13px; }
.recommendation-rules { display:grid; gap:10px; margin:0; padding:14px; border:1px solid var(--line); border-radius:12px; }
.recommendation-rules legend,.recommendation-preview h3 { padding:0 4px; font-size:14px; font-weight:700; }
.recommendation-rule { display:flex; align-items:center; gap:10px; min-height:40px; cursor:pointer; }
.recommendation-rule input { width:18px; height:18px; accent-color:var(--accent); }
.recommendation-note { margin:0; color:var(--ink-muted); font-size:13px; }
.recommendation-preview { min-width:0; padding:14px; border-radius:12px; background:var(--surface); }
.recommendation-preview h3 { margin:0 0 8px; }
.recommendation-preview dl { display:grid; grid-template-columns:repeat(auto-fit,minmax(115px,1fr)); gap:8px; margin:0; }
.recommendation-preview dl div { min-width:0; padding:10px; border-radius:8px; background:white; }
.recommendation-preview dt { color:var(--ink-muted); font-size:12px; overflow-wrap:anywhere; }
.recommendation-preview dd { margin:4px 0 0; font-size:20px; font-weight:700; }
.recommendation-state,.recommendation-error { display:flex; align-items:center; flex-wrap:wrap; gap:10px; }
.recommendation-progress { flex:1 1 140px; height:10px; overflow:hidden; border-radius:99px; background:var(--line); }
.recommendation-progress span { display:block; height:100%; background:var(--accent); transition:width .2s ease; }
.recommendation-error { color:var(--danger, #a33); }
.recommendation-actions { display:flex; justify-content:flex-end; flex-wrap:wrap; gap:10px; width:100%; }
@media(max-width:560px) { .recommendation-actions { display:grid; grid-template-columns:1fr; } .recommendation-actions :deep(button) { width:100%; } }
</style>
