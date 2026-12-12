<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminRequest, fetchEciAccessCredentials, fetchAutoDlTokens, testSavedEciAccessCredential, testSavedAutoDlToken } from '@/api/adminClient'

type Provider = 'ALIYUN' | 'AUTODL'
type Aliyun = { image: string; imageSnapshotId: string; instanceType: string; cpu: number; memoryGib: number; gpu: number; shmSizeGib: number; maxRuntimeSeconds: number }
type Autodl = { imageUuid: string; gpuNameSet: string[] | null; cudaVersion: number; gpuCount: number; cpuNumFrom: number; cpuNumTo: number; memorySizeFromGib: number; memorySizeToGib: number; priceFromMilli: number; priceToMilli: number; deploymentType: string; reuseContainer: boolean; maxRuntimeSeconds: number; maxSteps: number }
type Settings = { maxSteps: number; aliyunEnabled: boolean; autodlEnabled: boolean; defaultProvider: Provider; aliyun: Aliyun; autodl: Autodl }
type View = { settings: Settings; revision: string; source: string }
const view = ref<View | null>(null)
const gpuNames = ref('')
const error = ref('')
const message = ref('')
const busy = ref(false)
const checks = ref<Record<Provider, string>>({ ALIYUN: '', AUTODL: '' })

const aliyunFields: [keyof Aliyun, string, string][] = [
  ['image', '训练镜像', 'text'], ['imageSnapshotId', '镜像缓存 ID（可选）', 'text'], ['instanceType', '实例规格', 'text'],
  ['cpu', 'CPU 核数', 'number'], ['memoryGib', '内存 GiB', 'number'], ['gpu', 'GPU 数量', 'number'],
  ['shmSizeGib', '共享内存 GiB', 'number'], ['maxRuntimeSeconds', '最长运行秒数', 'number'],
]
const autodlFields: [keyof Omit<Autodl, 'gpuNameSet' | 'reuseContainer'>, string, string][] = [
  ['imageUuid', '镜像 UUID', 'text'], ['cudaVersion', 'CUDA 版本代码（111～1000，例如 128 表示 12.8）', 'number'], ['gpuCount', 'GPU 数量', 'number'],
  ['cpuNumFrom', '最少 CPU', 'number'], ['cpuNumTo', '最多 CPU', 'number'],
  ['memorySizeFromGib', '最少内存 GiB', 'number'], ['memorySizeToGib', '最多内存 GiB', 'number'],
  ['priceFromMilli', '最低价格（厘）', 'number'], ['priceToMilli', '最高价格（厘）', 'number'],
  ['deploymentType', '部署类型', 'text'], ['maxRuntimeSeconds', '最长运行秒数', 'number'], ['maxSteps', '训练步数', 'number'],
]
async function load() {
  error.value = ''
  try {
    view.value = await adminRequest<View>('/api/v1/admin/training-settings')
    gpuNames.value = (view.value.settings.autodl.gpuNameSet ?? []).join(', ')
  } catch (e) { error.value = e instanceof Error ? e.message : '读取失败' }
}
async function save() {
  if (!view.value) return
  busy.value = true; error.value = ''; message.value = ''
  try {
    view.value.settings.autodl.gpuNameSet = gpuNames.value.split(',').map(s => s.trim()).filter(Boolean)
    view.value = await adminRequest<View>('/api/v1/admin/training-settings', { method: 'PUT', body: JSON.stringify({ settings: view.value.settings, revision: view.value.revision }) })
    message.value = '配置已保存，对尚未派发的任务生效。'
  } catch (e) { error.value = e instanceof Error ? e.message : '保存失败' }
  finally { busy.value = false }
}
async function check(provider: Provider) {
  checks.value[provider] = '正在测试…'
  try {
    const list = provider === 'ALIYUN' ? await fetchEciAccessCredentials() : await fetchAutoDlTokens()
    if (!list.currentId) { checks.value[provider] = '未选择已保存凭据，无法验证；环境配置凭据不在此测试范围。'; return }
    const result = provider === 'ALIYUN' ? await testSavedEciAccessCredential(list.currentId) : await testSavedAutoDlToken(list.currentId)
    checks.value[provider] = `${result.ok ? '凭据检查通过' : '凭据检查失败'}：${result.detail}`
  } catch (e) { checks.value[provider] = `检查失败：${e instanceof Error ? e.message : '请求异常'}` }
}
onMounted(load)
</script>

<template>
  <section>
    <h1>训练供应商与配置</h1>
    <p>用户发起训练时使用默认供应商。禁用只阻止新任务和新一轮重试，已排队或运行的任务继续执行。</p>
    <p>凭据测试为只读检查，不能证明 GPU 库存、镜像拉取或完整训练可用。</p>
    <p v-if="error" role="alert">{{ error }} <button type="button" @click="load">刷新配置</button></p>
    <p v-if="message" role="status">{{ message }}</p>
    <form v-if="view" @submit.prevent="save">
      <fieldset :disabled="busy">
      <p><label>阿里云训练步数 <input v-model.number="view.settings.maxSteps" type="number" min="1" max="1000000" required></label></p>
      <p><label>默认供应商 <select v-model="view.settings.defaultProvider"><option value="ALIYUN">阿里云</option><option value="AUTODL">AutoDL</option></select></label></p>
      <fieldset><legend>阿里云</legend>
        <label><input v-model="view.settings.aliyunEnabled" type="checkbox"> 启用</label>
        <p v-for="[key, label, type] in aliyunFields" :key="key"><label>{{ label }} <input v-model="view.settings.aliyun[key]" :type="type" :step="type === 'number' ? 'any' : undefined"></label></p>
        <button type="button" @click="check('ALIYUN')">测试当前凭据</button> {{ checks.ALIYUN }}
      </fieldset>
      <fieldset><legend>AutoDL 私有云</legend>
        <label><input v-model="view.settings.autodlEnabled" type="checkbox"> 启用</label>
        <p><label>GPU 型号（逗号分隔） <input v-model="gpuNames" type="text"></label></p>
        <p v-for="[key, label, type] in autodlFields" :key="key"><label>{{ label }} <input v-model="view.settings.autodl[key]" :type="type" :min="key === 'cudaVersion' ? 111 : undefined" :max="key === 'cudaVersion' ? 1000 : undefined" :step="key === 'cudaVersion' ? 1 : undefined"></label></p>
        <p><label><input v-model="view.settings.autodl.reuseContainer" type="checkbox"> 复用容器</label></p>
        <button type="button" @click="check('AUTODL')">测试当前凭据</button> {{ checks.AUTODL }}
      </fieldset>
      <p><button class="cloud-btn cloud-btn--primary" :disabled="busy" type="submit">保存配置</button></p>
      </fieldset>
    </form>
  </section>
</template>
