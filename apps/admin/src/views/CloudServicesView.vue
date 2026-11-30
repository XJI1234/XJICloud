<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ApiError } from '@/stores/auth'
import {
  createAutoDlToken,
  createEciAccessCredential,
  deleteAutoDlToken,
  deleteEciAccessCredential,
  fetchAutoDlConnection,
  fetchAutoDlDiagnostics,
  fetchAutoDlTaskDefaults,
  fetchAutoDlTokens,
  fetchCloudResourceConfig,
  fetchEciAccessCredentials,
  renameAutoDlToken,
  renameEciAccessCredential,
  resetCloudResourceConfigSection,
  saveAutoDlConnection,
  saveCloudResourceConfigSection,
  selectAutoDlToken,
  selectEciAccessCredential,
  testSavedAutoDlToken,
  testSavedEciAccessCredential,
  type AutoDlDiagnosticsResponse,
  type AutoDlTaskDefaultField,
  type AutoDlTokenResponse,
  type CloudResourceConfigField,
  type CloudResourceConfigResponse,
  type CloudResourceConfigSectionId,
  type EciAccessCredentialResponse,
} from '@/api/adminClient'

type EciConfigSectionId = Exclude<CloudResourceConfigSectionId, 'oss'>
type CloudServiceTab = 'eci' | 'autodl'
type ConfigFeedback = { message: string } | { error: string }
type ConfigState = {
  fields: CloudResourceConfigField[]
  label: string
  values: Record<string, string>
  dirty: Record<string, boolean>
  fieldErrors: Record<string, string>
  feedback: ConfigFeedback | null
  pending: boolean
}

const credentialForm = reactive({
  name: '',
  accessKeyId: '',
  accessKeySecret: '',
})
const credentials = ref<EciAccessCredentialResponse[]>([])
const credentialsLoading = ref(true)
const credentialPending = ref(false)
const credentialsError = ref('')
const credentialMessage = ref('')
const testResults = reactive<Record<string, string>>({})

const activeService = ref<CloudServiceTab>('eci')
const autoDlConnectionUrl = ref('')
const autoDlConnectionLoading = ref(true)
const autoDlConnectionPending = ref(false)
const autoDlConnectionError = ref('')
const autoDlConnectionMessage = ref('')
const autoDlTokenForm = reactive({ name: '', token: '' })
const autoDlTokens = ref<AutoDlTokenResponse[]>([])
const autoDlTokensLoading = ref(true)
const autoDlTokenPending = ref(false)
const autoDlTokensError = ref('')
const autoDlTokenMessage = ref('')
const autoDlTestResults = reactive<Record<string, string>>({})
const autoDlTaskDefaults = ref<AutoDlTaskDefaultField[]>([])
const autoDlTaskDefaultsLoading = ref(true)
const autoDlTaskDefaultsError = ref('')
const autoDlDiagnostics = ref<AutoDlDiagnosticsResponse | null>(null)
const autoDlDiagnosticsLoading = ref(true)
const autoDlDiagnosticsError = ref('')

const configLoading = ref(true)
const configError = ref('')
const configState = reactive<Record<EciConfigSectionId, ConfigState>>({
  network: { fields: [], label: '', values: {}, dirty: {}, fieldErrors: {}, feedback: null, pending: false },
  advanced: { fields: [], label: '', values: {}, dirty: {}, fieldErrors: {}, feedback: null, pending: false },
})
/** 汇总 ECI 配置分段和网络字段。 */
const configSections = computed<{ id: EciConfigSectionId; title: string; fields: CloudResourceConfigField[] }[]>(() => [
  {
    id: 'network',
    title: configState.network.label,
    fields: configState.network.fields.filter((field) => !field.groupLabel),
  },
  { id: 'advanced', title: configState.advanced.label, fields: [] },
])
/** 按分组标签归并高级配置字段。 */
const advancedGroups = computed(() => {
  const grouped: { label: string; fields: CloudResourceConfigField[] }[] = []
  for (const field of configState.advanced.fields) {
    if (!field.groupLabel) continue
    const group = grouped.find((item) => item.label === field.groupLabel)
    if (group) group.fields.push(field)
    else grouped.push({ label: field.groupLabel, fields: [field] })
  }
  return grouped
})
const booleanOptions = [
  { value: 'true', label: '是' },
  { value: 'false', label: '否' },
]
let configSaveQueue: Promise<void> = Promise.resolve()

/** 页面加载时拉取云服务相关数据。 */
onMounted(() => {
  void loadCredentials()
  void loadCloudResourceConfig()
  void loadAutoDlConnection()
  void loadAutoDlTokens()
  void loadAutoDlTaskDefaults()
  void loadAutoDlDiagnostics()
})

/** 加载 ECI 凭据列表并保持脱敏展示。 */
async function loadCredentials() {
  credentialsLoading.value = true
  credentialsError.value = ''
  credentialMessage.value = ''
  try {
    const response = await fetchEciAccessCredentials()
    applyCredentials(response.currentId, response.items)
  } catch (error) {
    credentials.value = []
    credentialsError.value = `读取 ECI Access Credentials 失败：${errorText(error, '请求失败')}`
  } finally {
    credentialsLoading.value = false
  }
}

/** 更新列表和当前选用状态。 */
function applyCredentials(currentId: string | null, items: EciAccessCredentialResponse[]) {
  credentials.value = items.map((item) => ({ ...item, current: item.id === currentId }))
}

/** 新增 ECI 凭据但不自动选用，避免任务派发意外切换。 */
async function addCredential() {
  credentialPending.value = true
  credentialMessage.value = ''
  credentialsError.value = ''
  try {
    await createEciAccessCredential({
      name: credentialForm.name.trim(),
      accessKeyId: credentialForm.accessKeyId.trim(),
      accessKeySecret: credentialForm.accessKeySecret.trim(),
    })
    credentialForm.name = ''
    credentialForm.accessKeyId = ''
    credentialForm.accessKeySecret = ''
    await loadCredentials()
    credentialMessage.value = 'ECI Access Credential 已新增，请在列表中选用'
  } catch (error) {
    credentialsError.value = errorText(error, '新增 ECI Access Credential 失败')
  } finally {
    credentialPending.value = false
  }
}

/** 选用 ECI 凭据并热更新 8081。 */
async function selectCredential(item: EciAccessCredentialResponse) {
  if (item.current || credentialPending.value) return
  credentialPending.value = true
  credentialMessage.value = ''
  credentialsError.value = ''
  try {
    await selectEciAccessCredential(item.id)
    await loadCredentials()
    credentialMessage.value = 'ECI Access Credential 已选用并同步到 8081'
  } catch (error) {
    credentialsError.value = errorText(error, '选用 ECI Access Credential 失败')
  } finally {
    credentialPending.value = false
  }
}

/** 只修改 ECI 凭据名称；Key/Secret 通过新增并选用完成轮换。 */
async function renameCredential(item: EciAccessCredentialResponse) {
  const nextName = window.prompt('新的 ECI Access Credential 名称', item.name)?.trim()
  if (!nextName || nextName === item.name) return
  credentialPending.value = true
  credentialMessage.value = ''
  credentialsError.value = ''
  try {
    await renameEciAccessCredential(item.id, nextName)
    await loadCredentials()
    credentialMessage.value = 'ECI Access Credential 名称已更新'
  } catch (error) {
    credentialsError.value = errorText(error, '修改 ECI Access Credential 名称失败')
  } finally {
    credentialPending.value = false
  }
}

/** 测试已保存 ECI 凭据，页面只接收脱敏提示和详情。 */
async function testCredential(item: EciAccessCredentialResponse) {
  if (credentialPending.value) return
  credentialPending.value = true
  credentialMessage.value = ''
  credentialsError.value = ''
  delete testResults[item.id]
  try {
    const result = await testSavedEciAccessCredential(item.id)
    testResults[item.id] = `${result.ok ? '测通通过' : '测通未通过'}：${result.detail || result.accessKeyHint}`
    if (!result.ok) credentialsError.value = testResults[item.id]
  } catch (error) {
    credentialsError.value = errorText(error, 'ECI 凭据测通失败')
  } finally {
    credentialPending.value = false
  }
}

/** 删除非当前 ECI 凭据，当前凭据由后端再次保护。 */
async function deleteCredential(item: EciAccessCredentialResponse) {
  if (item.current || !window.confirm(`确认删除 ECI Access Credential「${item.name}」？`)) return
  credentialPending.value = true
  credentialMessage.value = ''
  credentialsError.value = ''
  try {
    await deleteEciAccessCredential(item.id)
    delete testResults[item.id]
    await loadCredentials()
    credentialMessage.value = 'ECI Access Credential 已删除'
  } catch (error) {
    credentialsError.value = errorText(error, '删除 ECI Access Credential 失败')
  } finally {
    credentialPending.value = false
  }
}

/** 加载 ECI 网络与高级运行配置。 */
async function loadCloudResourceConfig() {
  configLoading.value = true
  configError.value = ''
  try {
    const view = await fetchCloudResourceConfig()
    loadConfigSection('network', view)
    loadConfigSection('advanced', view)
  } catch (error) {
    configError.value = `读取 ECI 运行配置失败：${errorText(error, '请求失败')}`
  } finally {
    configLoading.value = false
  }
}

/** 将后端配置投影复制为可编辑的本地状态。 */
function loadConfigSection(section: EciConfigSectionId, source: CloudResourceConfigResponse) {
  const state = configState[section]
  state.fields = source[section].fields
  state.label = source[section].label
  state.values = {}
  state.dirty = {}
  state.fieldErrors = {}
  for (const field of state.fields) state.values[field.key] = field.value ?? ''
}

/** 标记字段已修改并清除对应错误提示。 */
function markConfigDirty(section: EciConfigSectionId, key: string) {
  configState[section].dirty[key] = true
  configState[section].fieldErrors[key] = ''
}

/** 把后端字段错误落到对应输入项。 */
function showConfigFieldError(section: EciConfigSectionId, message: string) {
  for (const field of configState[section].fields) {
    if (message.startsWith(`${field.displayName}：`)) {
      configState[section].fieldErrors[field.key] = message
      return true
    }
  }
  return false
}

/** 读取配置成功提示。 */
function configFeedbackMessage(section: EciConfigSectionId) {
  const feedback = configState[section].feedback
  return feedback && 'message' in feedback ? feedback.message : ''
}

/** 读取配置错误提示。 */
function configFeedbackError(section: EciConfigSectionId) {
  const feedback = configState[section].feedback
  return feedback && 'error' in feedback ? feedback.error : ''
}

/** 判断字段是否应显示布尔下拉框。 */
function isBooleanConfigField(field: CloudResourceConfigField) {
  return field.valueType === 'BOOLEAN'
}

/** 串行执行配置请求，避免同一运行时配置并发写入。 */
function enqueueConfigRequest(action: () => Promise<void>) {
  const operation = configSaveQueue.then(action)
  configSaveQueue = operation.catch(() => undefined)
}

/** 保存指定 ECI 配置分段并回填后端规范化结果。 */
function saveConfigSection(section: EciConfigSectionId, keys: string[]) {
  const state = configState[section]
  const values: Record<string, string> = {}
  for (const key of keys) values[key] = state.values[key] ?? ''
  return saveCloudResourceConfigSection(section, values).then((view) => {
    loadConfigSection(section, view)
    state.feedback = { message: `${state.label}已保存` }
  })
}

/** 恢复指定 ECI 配置分段默认值。 */
function resetConfigSection(section: EciConfigSectionId) {
  return resetCloudResourceConfigSection(section).then((view) => {
    loadConfigSection(section, view)
    configState[section].feedback = { message: `${configState[section].label}已恢复默认` }
  })
}

/** 保存当前 ECI 配置分段的脏字段。 */
function queueConfigSave(section: EciConfigSectionId) {
  const state = configState[section]
  if (state.pending) return
  const keys = Object.keys(state.dirty)
  state.pending = true
  state.feedback = null
  enqueueConfigRequest(async () => {
    try {
      await saveConfigSection(section, keys)
    } catch (error) {
      const message = errorText(error, '保存失败')
      if (!showConfigFieldError(section, message)) state.feedback = { error: message }
    } finally {
      state.pending = false
    }
  })
}

/** 恢复当前 ECI 配置分段默认值。 */
function queueConfigReset(section: EciConfigSectionId) {
  const state = configState[section]
  if (state.pending) return
  state.pending = true
  state.feedback = null
  enqueueConfigRequest(async () => {
    try {
      await resetConfigSection(section)
    } catch (error) {
      state.feedback = { error: errorText(error, '恢复默认失败') }
    } finally {
      state.pending = false
    }
  })
}

/** 刷新当前云服务标签的数据。 */
function refreshActiveService() {
  if (activeService.value === 'eci') {
    void loadCredentials()
    void loadCloudResourceConfig()
    return
  }
  void loadAutoDlConnection()
  void loadAutoDlTokens()
  void loadAutoDlTaskDefaults()
  void loadAutoDlDiagnostics()
}

/** 读取 8081 当前生效的 AutoDL API 地址。 */
async function loadAutoDlConnection() {
  autoDlConnectionLoading.value = true
  autoDlConnectionError.value = ''
  try {
    const response = await fetchAutoDlConnection()
    autoDlConnectionUrl.value = response.baseUrl
  } catch (error) {
    autoDlConnectionError.value = `读取 AutoDL Cloud Connection 失败：${errorText(error, '请求失败')}`
  } finally {
    autoDlConnectionLoading.value = false
  }
}

/** 读取只读 AutoDL Task Defaults。 */
async function loadAutoDlTaskDefaults() {
  autoDlTaskDefaultsLoading.value = true
  autoDlTaskDefaultsError.value = ''
  try {
    const response = await fetchAutoDlTaskDefaults()
    autoDlTaskDefaults.value = response.fields
  } catch (error) {
    autoDlTaskDefaults.value = []
    autoDlTaskDefaultsError.value = `读取 AutoDL Task Defaults 失败：${errorText(error, '请求失败')}`
  } finally {
    autoDlTaskDefaultsLoading.value = false
  }
}

/** 读取 AutoDL 高级诊断组合。 */
async function loadAutoDlDiagnostics() {
  autoDlDiagnosticsLoading.value = true
  autoDlDiagnosticsError.value = ''
  try {
    autoDlDiagnostics.value = await fetchAutoDlDiagnostics()
  } catch (error) {
    autoDlDiagnostics.value = null
    autoDlDiagnosticsError.value = `读取 AutoDL 高级诊断失败：${errorText(error, '请求失败')}`
  } finally {
    autoDlDiagnosticsLoading.value = false
  }
}

/** 保存 AutoDL API 地址并由 8081 立即用于后续调用。 */
async function saveConnectionAddress() {
  if (autoDlConnectionPending.value) return
  autoDlConnectionPending.value = true
  autoDlConnectionMessage.value = ''
  autoDlConnectionError.value = ''
  try {
    const response = await saveAutoDlConnection(autoDlConnectionUrl.value.trim())
    autoDlConnectionUrl.value = response.baseUrl
    autoDlConnectionMessage.value = 'AutoDL Cloud Connection 已保存并立即生效'
    void loadAutoDlDiagnostics()
  } catch (error) {
    autoDlConnectionError.value = errorText(error, '保存 AutoDL Cloud Connection 失败')
  } finally {
    autoDlConnectionPending.value = false
  }
}

/** 加载 AutoDL 独立 Token 列表并保持脱敏展示。 */
async function loadAutoDlTokens() {
  autoDlTokensLoading.value = true
  autoDlTokensError.value = ''
  try {
    const response = await fetchAutoDlTokens()
    applyAutoDlTokens(response.currentId, response.items)
  } catch (error) {
    autoDlTokens.value = []
    autoDlTokensError.value = `读取 AutoDL Token 失败：${errorText(error, '请求失败')}`
  } finally {
    autoDlTokensLoading.value = false
  }
}

/** 更新 AutoDL Token 列表和当前选用状态。 */
function applyAutoDlTokens(currentId: string | null, items: AutoDlTokenResponse[]) {
  autoDlTokens.value = items.map((item) => ({ ...item, current: item.id === currentId }))
}

/** 新增 AutoDL Token，但由管理员显式选用。 */
async function addAutoDlToken() {
  if (autoDlTokenPending.value) return
  autoDlTokenPending.value = true
  autoDlTokenMessage.value = ''
  autoDlTokensError.value = ''
  try {
    await createAutoDlToken({
      name: autoDlTokenForm.name.trim(),
      token: autoDlTokenForm.token.trim(),
    })
    autoDlTokenForm.name = ''
    autoDlTokenForm.token = ''
    await loadAutoDlTokens()
    autoDlTokenMessage.value = 'AutoDL Token 已新增，请在列表中选用'
  } catch (error) {
    autoDlTokensError.value = errorText(error, '新增 AutoDL Token 失败')
  } finally {
    autoDlTokenPending.value = false
  }
}

/** 选用 AutoDL Token 并立即热更新 8081。 */
async function selectAutoDlTokenItem(item: AutoDlTokenResponse) {
  if (item.current || autoDlTokenPending.value) return
  autoDlTokenPending.value = true
  autoDlTokenMessage.value = ''
  autoDlTokensError.value = ''
  try {
    await selectAutoDlToken(item.id)
    await loadAutoDlTokens()
    autoDlTokenMessage.value = 'AutoDL Token 已选用并立即生效'
    void loadAutoDlDiagnostics()
  } catch (error) {
    autoDlTokensError.value = errorText(error, '选用 AutoDL Token 失败')
  } finally {
    autoDlTokenPending.value = false
  }
}

/** 仅修改 AutoDL Token 名称。 */
async function renameAutoDlTokenItem(item: AutoDlTokenResponse) {
  const nextName = window.prompt('新的 AutoDL Token 名称', item.name)?.trim()
  if (!nextName || nextName === item.name) return
  autoDlTokenPending.value = true
  autoDlTokenMessage.value = ''
  autoDlTokensError.value = ''
  try {
    await renameAutoDlToken(item.id, nextName)
    await loadAutoDlTokens()
    autoDlTokenMessage.value = 'AutoDL Token 名称已更新'
  } catch (error) {
    autoDlTokensError.value = errorText(error, '修改 AutoDL Token 名称失败')
  } finally {
    autoDlTokenPending.value = false
  }
}

/** 使用已保存 Token 测通 AutoDL，页面只展示脱敏结果。 */
async function testAutoDlTokenItem(item: AutoDlTokenResponse) {
  if (autoDlTokenPending.value) return
  autoDlTokenPending.value = true
  autoDlTokenMessage.value = ''
  autoDlTokensError.value = ''
  delete autoDlTestResults[item.id]
  try {
    const result = await testSavedAutoDlToken(item.id)
    autoDlTestResults[item.id] = `${result.ok ? '测通通过' : '测通未通过'}：${result.detail || result.tokenHint}`
    if (!result.ok) autoDlTokensError.value = autoDlTestResults[item.id]
    void loadAutoDlDiagnostics()
  } catch (error) {
    autoDlTokensError.value = errorText(error, 'AutoDL Token 测通失败')
  } finally {
    autoDlTokenPending.value = false
  }
}

/** 删除非当前 AutoDL Token，当前项由后端再次保护。 */
async function deleteAutoDlTokenItem(item: AutoDlTokenResponse) {
  if (item.current || !window.confirm(`确认删除 AutoDL Token「${item.name}」？`)) return
  autoDlTokenPending.value = true
  autoDlTokenMessage.value = ''
  autoDlTokensError.value = ''
  try {
    await deleteAutoDlToken(item.id)
    delete autoDlTestResults[item.id]
    await loadAutoDlTokens()
    autoDlTokenMessage.value = 'AutoDL Token 已删除'
  } catch (error) {
    autoDlTokensError.value = errorText(error, '删除 AutoDL Token 失败')
  } finally {
    autoDlTokenPending.value = false
  }
}

/** 将 Task Defaults 值转换成主页可读文本。 */
function formatTaskDefaultValue(field: AutoDlTaskDefaultField) {
  if (field.key === 'priceRange') {
    const display = asRecord(field.displayValue)
    if (display.fromYuanPerHour !== undefined && display.toYuanPerHour !== undefined) {
      return `${scalarText(display.fromYuanPerHour)} 至 ${scalarText(display.toYuanPerHour)} 元/小时`
    }
    const rawRange = asRecord(field.value)
    return `${scalarText(rawRange.fromMilli)} 至 ${scalarText(rawRange.toMilli)}（原始整数，无法换算）`
  }
  if (field.key === 'cpuNumRange' || field.key === 'memorySizeRange') return formatRange(field.value)
  if (field.key === 'gpuNameSet' && Array.isArray(field.value)) return field.value.join(', ') || '未配置'
  if (field.key === 'gpuCount') return `${scalarText(field.value)} 张`
  if (field.key === 'maxRuntimeSeconds') return `${scalarText(field.value)} 秒`
  return scalarText(field.value)
}

/** 格式化范围字段的起止值。 */
function formatRange(value: unknown) {
  const range = asRecord(value)
  return `${scalarText(range.from)} 至 ${scalarText(range.to)}`
}

/** 将诊断属性值转换成单行文本。 */
function formatPropertyValue(value: unknown) {
  if (Array.isArray(value)) return value.map((item) => scalarText(item)).join(', ') || '未配置'
  if (typeof value === 'object' && value !== null) return JSON.stringify(value)
  return scalarText(value)
}

/** 将未知标量转换成可展示文本。 */
function scalarText(value: unknown) {
  return value === null || value === undefined || value === '' ? '未配置' : String(value)
}

/** 将未知对象安全转换为键值记录。 */
function asRecord(value: unknown): Record<string, unknown> {
  return typeof value === 'object' && value !== null ? value as Record<string, unknown> : {}
}

/** 返回 Task Defaults 状态的中文名称。 */
function statusLabel(status: string) {
  if (status === 'valid') return '有效'
  if (status === 'invalid') return '非法'
  return '缺失'
}

/** 返回状态对应的徽标样式。 */
function statusBadgeClass(status: string) {
  if (status === 'valid') return 'badge--success'
  if (status === 'invalid') return 'badge--danger'
  return 'badge--warning'
}

/** 返回配置来源的中文名称。 */
function sourceLabel(source: string) {
  if (source === 'database') return '数据库'
  if (source === 'environment') return '环境变量/覆盖项'
  if (source === 'configuration-file') return '配置文件'
  if (source === 'default') return '服务默认值'
  return '缺失'
}

/** 返回最近一次 Token 测通结果摘要。 */
function latestTokenTestSummary(ok: boolean | null) {
  if (ok === null) return '尚未测通'
  return ok ? '通过' : '失败'
}

/** 格式化可为空的诊断时间。 */
function formatOptionalTime(value: string | null) {
  return value ? formatTime(value) : '无'
}

/** 格式化凭据更新时间。 */
function formatTime(value: string) {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '未知' : date.toLocaleString('zh-CN')
}

/** 提取用户可读错误信息。 */
function errorText(error: unknown, fallback: string) {
  if (error instanceof ApiError) return error.message
  if (error instanceof Error) return error.message
  return fallback
}
</script>

<template>
  <div class="cloud-services-page">
    <header class="cloud-services-heading">
      <div>
        <h2 class="admin-page-title">云服务</h2>
        <p>按云服务管理访问凭据和运行配置。OSS 配置位于独立页面。</p>
      </div>
      <button
        class="cloud-btn cloud-btn--ghost"
        type="button"
        :disabled="activeService === 'eci' ? credentialsLoading || configLoading : autoDlConnectionLoading || autoDlTokensLoading || autoDlTaskDefaultsLoading || autoDlDiagnosticsLoading"
        @click="refreshActiveService"
      >
        刷新
      </button>
    </header>

    <nav class="cloud-service-tabs" aria-label="云服务">
      <button
        class="cloud-service-tab"
        :class="{ 'is-active': activeService === 'eci' }"
        type="button"
        role="tab"
        :aria-selected="activeService === 'eci'"
        @click="activeService = 'eci'"
      >
        阿里云 ECI
      </button>
      <button
        class="cloud-service-tab"
        :class="{ 'is-active': activeService === 'autodl' }"
        type="button"
        role="tab"
        :aria-selected="activeService === 'autodl'"
        @click="activeService = 'autodl'"
      >
        AutoDL
      </button>
    </nav>

    <section v-if="activeService === 'eci'" class="cloud-service-panel" role="tabpanel" aria-label="阿里云 ECI">
      <div class="cloud-service-summary">
        <div>
          <h3>Aliyun ECI</h3>
          <p>凭据仅用于 ECI OpenAPI；列表中只显示脱敏 AccessKey。</p>
        </div>
        <span class="badge badge--success">当前服务</span>
      </div>

      <section class="admin-card cloud-service-card">
        <div class="cloud-service-section-heading">
          <div>
            <h4>ECI Access Credentials</h4>
            <p>当前凭据不可删除，轮换请新增后选用。</p>
          </div>
        </div>

        <form class="admin-form eci-add-form" @submit.prevent="addCredential">
          <label class="admin-field">
            <span>名称</span>
            <input v-model="credentialForm.name" class="admin-input" type="text" maxlength="128" placeholder="例如 Aliyun ECI Main" />
          </label>
          <label class="admin-field">
            <span>AccessKey ID</span>
            <input v-model="credentialForm.accessKeyId" class="admin-input" type="text" autocomplete="off" maxlength="128" />
          </label>
          <label class="admin-field">
            <span>AccessKey Secret</span>
            <input v-model="credentialForm.accessKeySecret" class="admin-input" type="password" autocomplete="new-password" maxlength="512" />
          </label>
          <div class="admin-actions">
            <button class="cloud-btn cloud-btn--primary" type="submit" :disabled="credentialPending">
              {{ credentialPending ? '处理中…' : '新增凭据' }}
            </button>
          </div>
        </form>

        <p v-if="credentialMessage" aria-live="polite">{{ credentialMessage }}</p>
        <p v-if="credentialsError" class="error-text" role="alert">{{ credentialsError }}</p>

        <div v-if="credentialsLoading" class="cloud-service-state">正在加载 ECI 凭据…</div>
        <div v-else-if="credentials.length" class="eci-table-wrap">
          <table class="admin-table eci-table">
            <thead>
              <tr>
                <th>名称</th>
                <th>脱敏值</th>
                <th>当前</th>
                <th>更新时间</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="item in credentials" :key="item.id">
                <td>{{ item.name }}</td>
                <td><code>{{ item.accessKeyHint }}</code></td>
                <td>
                  <span v-if="item.current" class="badge badge--success">当前</span>
                  <span v-else class="cloud-service-muted">非当前</span>
                </td>
                <td>{{ formatTime(item.updatedAt) }}</td>
                <td>
                  <div class="eci-row-actions">
                    <button class="cloud-btn cloud-btn--ghost" type="button" :disabled="credentialPending || item.current" @click="selectCredential(item)">
                      选用
                    </button>
                    <button class="cloud-btn cloud-btn--ghost" type="button" :disabled="credentialPending" @click="testCredential(item)">
                      测通
                    </button>
                    <button class="cloud-btn cloud-btn--ghost" type="button" :disabled="credentialPending" @click="renameCredential(item)">
                      改名
                    </button>
                    <button class="cloud-btn cloud-btn--danger" type="button" :disabled="credentialPending || item.current" @click="deleteCredential(item)">
                      删除
                    </button>
                  </div>
                  <p v-if="testResults[item.id]" class="eci-test-detail">{{ testResults[item.id] }}</p>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="cloud-service-empty">暂无 ECI Access Credential。</p>
      </section>

      <section v-if="configLoading" class="admin-card cloud-service-card">
        <h4>ECI 运行配置</h4>
        <p class="cloud-service-state">正在加载网络与高级配置…</p>
      </section>
      <section v-else-if="configError" class="admin-card cloud-service-card" role="alert">
        <h4>ECI 运行配置</h4>
        <p class="error-text">{{ configError }}</p>
        <button class="cloud-btn cloud-btn--ghost" type="button" @click="loadCloudResourceConfig">重试</button>
      </section>
      <template v-else>
        <section
          v-for="section in configSections"
          :key="section.id"
          class="admin-card cloud-service-card"
          :aria-labelledby="`eci-config-${section.id}-title`"
        >
          <h4 :id="`eci-config-${section.id}-title`">{{ section.title }}</h4>
          <div class="cloud-config-fields">
            <label v-for="field in section.fields" :key="field.key" class="admin-field">
              <span>{{ field.displayName }}</span>
              <select
                v-if="isBooleanConfigField(field)"
                v-model="configState[section.id].values[field.key]"
                class="admin-input"
                :disabled="configState[section.id].pending"
                @change="markConfigDirty(section.id, field.key)"
              >
                <option v-for="option in booleanOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
              </select>
              <input
                v-else
                v-model="configState[section.id].values[field.key]"
                class="admin-input"
                type="text"
                autocomplete="off"
                :disabled="configState[section.id].pending"
                @input="markConfigDirty(section.id, field.key)"
              />
              <span v-if="configState[section.id].fieldErrors[field.key]" class="error-text">
                {{ configState[section.id].fieldErrors[field.key] }}
              </span>
            </label>
          </div>
          <div v-if="section.id === 'advanced'" class="cloud-config-groups">
            <div v-for="group in advancedGroups" :key="group.label" class="cloud-config-group">
              <h5>{{ group.label }}</h5>
              <div class="cloud-config-fields">
                <label v-for="field in group.fields" :key="field.key" class="admin-field">
                  <span>{{ field.displayName }}</span>
                  <input
                    v-model="configState.advanced.values[field.key]"
                    class="admin-input"
                    type="text"
                    autocomplete="off"
                    :disabled="configState.advanced.pending"
                    @input="markConfigDirty('advanced', field.key)"
                  />
                  <span v-if="configState.advanced.fieldErrors[field.key]" class="error-text">
                    {{ configState.advanced.fieldErrors[field.key] }}
                  </span>
                </label>
              </div>
            </div>
          </div>
          <p v-if="configFeedbackMessage(section.id)" aria-live="polite">{{ configFeedbackMessage(section.id) }}</p>
          <p v-if="configFeedbackError(section.id)" class="error-text" role="alert">{{ configFeedbackError(section.id) }}</p>
          <div class="cloud-config-actions">
            <button class="cloud-btn cloud-btn--primary" type="button" :disabled="configState[section.id].pending" @click="queueConfigSave(section.id)">
              {{ configState[section.id].pending ? '保存中…' : '保存' }}
            </button>
            <button class="cloud-btn cloud-btn--ghost" type="button" :disabled="configState[section.id].pending" @click="queueConfigReset(section.id)">
              恢复默认
            </button>
          </div>
        </section>
      </template>
    </section>

    <section v-else class="cloud-service-panel" role="tabpanel" aria-label="AutoDL">
      <div class="cloud-service-summary">
        <div>
          <h3>AutoDL</h3>
          <p>Cloud Connection 与 Token 独立管理；列表只显示脱敏 Token。</p>
        </div>
        <span class="badge badge--success">独立 Token</span>
      </div>

      <section class="admin-card cloud-service-card">
        <div class="cloud-service-section-heading">
          <div>
            <h4>Cloud Connection</h4>
            <p>保存后 8081 后续测通和 Provider 调用立即使用新地址。</p>
          </div>
        </div>

        <form class="admin-form eci-add-form" @submit.prevent="saveConnectionAddress">
          <label class="admin-field">
            <span>私有云 API 地址</span>
            <input
              v-model="autoDlConnectionUrl"
              class="admin-input"
              type="url"
              autocomplete="off"
              placeholder="https://autodl-private.example.com"
              :disabled="autoDlConnectionLoading || autoDlConnectionPending"
            />
          </label>
          <div class="admin-actions">
            <button
              class="cloud-btn cloud-btn--primary"
              type="submit"
              :disabled="autoDlConnectionLoading || autoDlConnectionPending"
            >
              {{ autoDlConnectionPending ? '保存中…' : '保存连接' }}
            </button>
          </div>
        </form>

        <p v-if="autoDlConnectionLoading" class="cloud-service-state">正在加载 AutoDL Cloud Connection…</p>
        <p v-if="autoDlConnectionMessage" aria-live="polite">{{ autoDlConnectionMessage }}</p>
        <p v-if="autoDlConnectionError" class="error-text" role="alert">{{ autoDlConnectionError }}</p>
      </section>

      <section class="admin-card cloud-service-card">
        <div class="cloud-service-section-heading">
          <div>
            <h4>Task Defaults</h4>
            <p>下一次 AutoDL 训练使用的只读镜像与资源默认值。</p>
          </div>
          <span class="badge">只读</span>
        </div>

        <p v-if="autoDlTaskDefaultsLoading" class="cloud-service-state">正在加载 AutoDL Task Defaults…</p>
        <p v-else-if="autoDlTaskDefaultsError" class="error-text" role="alert">{{ autoDlTaskDefaultsError }}</p>
        <div v-else-if="autoDlTaskDefaults.length" class="eci-table-wrap">
          <table class="admin-table autodl-defaults-table">
            <thead>
              <tr>
                <th>字段</th>
                <th>当前值</th>
                <th>状态</th>
                <th>来源</th>
                <th>原因</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="field in autoDlTaskDefaults" :key="field.key">
                <td>{{ field.label }}</td>
                <td>
                  <code :class="{ 'autodl-price-value': field.key === 'priceRange' }">
                    {{ formatTaskDefaultValue(field) }}
                  </code>
                </td>
                <td><span class="badge" :class="statusBadgeClass(field.status)">{{ statusLabel(field.status) }}</span></td>
                <td>{{ sourceLabel(field.source) }}</td>
                <td class="autodl-reason">{{ field.reason }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="cloud-service-empty">暂无 AutoDL Task Defaults。</p>
      </section>

      <section class="admin-card cloud-service-card">
        <details class="autodl-diagnostics">
          <summary>高级诊断</summary>
          <div class="autodl-diagnostics-body">
            <p v-if="autoDlDiagnosticsLoading" class="cloud-service-state">正在加载 AutoDL 高级诊断…</p>
            <p v-else-if="autoDlDiagnosticsError" class="error-text" role="alert">{{ autoDlDiagnosticsError }}</p>
            <template v-else-if="autoDlDiagnostics">
              <div class="autodl-diagnostic-grid">
                <div>
                  <span>8081 可达性</span>
                  <strong>
                    <span
                      class="badge"
                      :class="autoDlDiagnostics.eciManagerReachable ? 'badge--success' : 'badge--danger'"
                    >
                      {{ autoDlDiagnostics.eciManagerReachable ? '可达' : '不可达' }}
                    </span>
                  </strong>
                </div>
                <div>
                  <span>AutoDL 地址</span>
                  <strong><code>{{ autoDlDiagnostics.autodl.baseUrl || '未配置' }}</code></strong>
                  <small>来源：{{ sourceLabel(autoDlDiagnostics.autodl.source) }}</small>
                </div>
                <div>
                  <span>当前 Token</span>
                  <strong>
                    <span
                      class="badge"
                      :class="autoDlDiagnostics.currentToken.configured ? 'badge--success' : 'badge--warning'"
                    >
                      {{ autoDlDiagnostics.currentToken.configured ? '已配置' : '未配置' }}
                    </span>
                  </strong>
                  <small v-if="autoDlDiagnostics.currentToken.tokenHint">
                    <code>{{ autoDlDiagnostics.currentToken.tokenHint }}</code>
                  </small>
                </div>
                <div>
                  <span>最近一次已保存 Token 测通</span>
                  <strong>{{ latestTokenTestSummary(autoDlDiagnostics.lastTokenTest.ok) }}</strong>
                  <small>{{ formatOptionalTime(autoDlDiagnostics.lastTokenTest.testedAt) }}</small>
                  <p v-if="autoDlDiagnostics.lastTokenTest.detail" class="autodl-test-detail">
                    {{ autoDlDiagnostics.lastTokenTest.detail }}
                  </p>
                </div>
              </div>

              <div class="eci-table-wrap">
                <table class="admin-table autodl-diagnostic-properties">
                  <thead>
                    <tr>
                      <th>Task Defaults 属性键</th>
                      <th>值</th>
                      <th>状态</th>
                      <th>来源</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="property in autoDlDiagnostics.taskDefaultsProperties" :key="property.key">
                      <td><code>{{ property.key }}</code></td>
                      <td>{{ formatPropertyValue(property.value) }}</td>
                      <td>
                        <span class="badge" :class="statusBadgeClass(property.status)">
                          {{ statusLabel(property.status) }}
                        </span>
                      </td>
                      <td>{{ sourceLabel(property.source) }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </template>
          </div>
        </details>
      </section>

      <section class="admin-card cloud-service-card">
        <div class="cloud-service-section-heading">
          <div>
            <h4>AutoDL Tokens</h4>
            <p>当前 Token 不可删除，轮换请新增后选用。</p>
          </div>
        </div>

        <form class="admin-form eci-add-form" @submit.prevent="addAutoDlToken">
          <label class="admin-field">
            <span>名称</span>
            <input
              v-model="autoDlTokenForm.name"
              class="admin-input"
              type="text"
              maxlength="128"
              placeholder="例如 AutoDL Primary"
            />
          </label>
          <label class="admin-field">
            <span>Token</span>
            <input
              v-model="autoDlTokenForm.token"
              class="admin-input"
              type="password"
              autocomplete="new-password"
              maxlength="512"
            />
          </label>
          <div class="admin-actions">
            <button class="cloud-btn cloud-btn--primary" type="submit" :disabled="autoDlTokenPending">
              {{ autoDlTokenPending ? '处理中…' : '新增 Token' }}
            </button>
          </div>
        </form>

        <p v-if="autoDlTokenMessage" aria-live="polite">{{ autoDlTokenMessage }}</p>
        <p v-if="autoDlTokensError" class="error-text" role="alert">{{ autoDlTokensError }}</p>

        <div v-if="autoDlTokensLoading" class="cloud-service-state">正在加载 AutoDL Token…</div>
        <div v-else-if="autoDlTokens.length" class="eci-table-wrap">
          <table class="admin-table eci-table">
            <thead>
              <tr>
                <th>名称</th>
                <th>脱敏值</th>
                <th>当前</th>
                <th>更新时间</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="item in autoDlTokens" :key="item.id">
                <td>{{ item.name }}</td>
                <td><code>{{ item.tokenHint }}</code></td>
                <td>
                  <span v-if="item.current" class="badge badge--success">当前</span>
                  <span v-else class="cloud-service-muted">非当前</span>
                </td>
                <td>{{ formatTime(item.updatedAt) }}</td>
                <td>
                  <div class="eci-row-actions">
                    <button
                      class="cloud-btn cloud-btn--ghost"
                      type="button"
                      :disabled="autoDlTokenPending || item.current"
                      @click="selectAutoDlTokenItem(item)"
                    >
                      选用
                    </button>
                    <button
                      class="cloud-btn cloud-btn--ghost"
                      type="button"
                      :disabled="autoDlTokenPending"
                      @click="testAutoDlTokenItem(item)"
                    >
                      测通
                    </button>
                    <button
                      class="cloud-btn cloud-btn--ghost"
                      type="button"
                      :disabled="autoDlTokenPending"
                      @click="renameAutoDlTokenItem(item)"
                    >
                      改名
                    </button>
                    <button
                      class="cloud-btn cloud-btn--danger"
                      type="button"
                      :disabled="autoDlTokenPending || item.current"
                      @click="deleteAutoDlTokenItem(item)"
                    >
                      删除
                    </button>
                  </div>
                  <p v-if="autoDlTestResults[item.id]" class="eci-test-detail">
                    {{ autoDlTestResults[item.id] }}
                  </p>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="cloud-service-empty">暂无 AutoDL Token。</p>
      </section>
    </section>
  </div>
</template>

<style scoped>
.cloud-services-page {
  display: grid;
  gap: 18px;
  min-width: 0;
}

.cloud-services-heading,
.cloud-service-summary,
.cloud-service-section-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.cloud-services-heading p,
.cloud-service-summary p,
.cloud-service-section-heading p {
  margin: 6px 0 0;
  color: #94a3b8;
  font-size: 13px;
}

.cloud-service-tabs {
  display: flex;
  gap: 6px;
  padding-bottom: 1px;
  border-bottom: 1px solid #243041;
}

.cloud-service-tab {
  min-height: 40px;
  padding: 0 18px;
  border: 0;
  border-bottom: 2px solid transparent;
  background: transparent;
  color: #94a3b8;
  cursor: pointer;
}

.cloud-service-tab.is-active {
  border-bottom-color: #3b82f6;
  color: #e2e8f0;
  font-weight: 600;
}

.cloud-service-panel {
  display: grid;
  gap: 16px;
  min-width: 0;
}

.cloud-service-summary h3,
.cloud-service-card h4,
.cloud-service-card h5 {
  margin: 0;
}

.cloud-service-card {
  display: grid;
  gap: 16px;
  min-width: 0;
}

.eci-add-form {
  max-width: 760px;
  padding: 16px;
  border: 1px dashed #2b3f57;
  border-radius: 10px;
}

.eci-table-wrap {
  overflow-x: auto;
}

.eci-table td {
  vertical-align: top;
}

.eci-row-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.eci-row-actions .cloud-btn {
  min-height: 32px;
  padding: 0 10px;
}

.eci-test-detail,
.cloud-service-empty,
.cloud-service-muted,
.cloud-service-state {
  color: #94a3b8;
}

.eci-test-detail {
  margin: 8px 0 0;
  font-size: 12px;
}

.cloud-config-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px 20px;
}

.cloud-config-groups {
  display: grid;
  gap: 16px;
}

.cloud-config-group {
  display: grid;
  gap: 12px;
  padding-top: 12px;
  border-top: 1px solid #243041;
}

.cloud-config-group h5 {
  color: #cbd5e1;
  font-size: 14px;
}

.cloud-config-actions {
  display: flex;
  gap: 12px;
}

.autodl-defaults-table td,
.autodl-diagnostics td {
  vertical-align: top;
}

.autodl-reason {
  min-width: 180px;
  color: #94a3b8;
}

.autodl-price-value {
  color: #86efac;
  font-weight: 600;
}

.autodl-diagnostics summary {
  cursor: pointer;
  color: #e2e8f0;
  font-weight: 600;
}

.autodl-diagnostics-body {
  display: grid;
  gap: 16px;
  margin-top: 16px;
}

.autodl-diagnostic-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.autodl-diagnostic-grid > div {
  display: grid;
  gap: 6px;
  min-width: 0;
  padding: 12px;
  border: 1px solid #243041;
  border-radius: 10px;
}

.autodl-diagnostic-grid > div > span,
.autodl-diagnostic-grid small {
  color: #94a3b8;
  font-size: 12px;
}

.autodl-diagnostic-grid code {
  overflow-wrap: anywhere;
}

.autodl-test-detail {
  margin: 4px 0 0;
  color: #cbd5e1;
  font-size: 12px;
  overflow-wrap: anywhere;
}

@media (max-width: 720px) {
  .cloud-services-heading,
  .cloud-service-summary,
  .cloud-service-section-heading {
    align-items: stretch;
    flex-direction: column;
  }

  .cloud-config-fields,
  .autodl-diagnostic-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .cloud-service-tab {
    width: 100%;
    text-align: left;
  }
}
</style>
