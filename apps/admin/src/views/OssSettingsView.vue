<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ApiError } from '@/stores/auth'
import {
  createOssAccessCredential,
  deleteOssAccessCredential,
  fetchOssAccessCredentials,
  fetchOssConfig,
  renameOssAccessCredential,
  selectOssAccessCredential,
  testSavedOssAccessCredential,
  testOssConnection,
  updateOssConfig,
  type OssAccessCredentialResponse,
  type OssConfigResponse,
  type OssSyncStatus,
} from '@/api/adminClient'

const form = reactive({
  endpoint: '',
  eciEndpoint: '',
  autodlEndpoint: '',
  region: '',
  bucket: '',
  pathStyleAccess: 'true',
})
const credentialForm = reactive({
  name: '',
  accessKeyId: '',
  accessKeySecret: '',
})
const credentials = ref<OssAccessCredentialResponse[]>([])
const syncStatus = ref<OssSyncStatus | null>(null)
const message = ref('')
const errorMessage = ref('')
const configPending = ref(false)
const credentialPending = ref(false)
const testResults = reactive<Record<string, string>>({})

/** 页面加载时拉取 OSS 配置与凭据。 */
onMounted(() => {
  void loadPage()
})

/** 加载 OSS 非密钥配置与凭据列表。 */
async function loadPage() {
  message.value = ''
  errorMessage.value = ''
  try {
    const [config, keys] = await Promise.all([fetchOssConfig(), fetchOssAccessCredentials()])
    applyConfig(config)
    applyCredentials(keys.currentId, keys.items)
  } catch (error) {
    errorMessage.value = errorText(error, '加载 OSS 配置失败')
  }
}

/** 将后端配置映射到表单，不在页面保留 Key/Secret。 */
function applyConfig(response: OssConfigResponse) {
  form.endpoint = response.config.endpoint ?? ''
  form.eciEndpoint = response.config.eciEndpoint ?? ''
  form.autodlEndpoint = response.config.autodlEndpoint ?? ''
  form.region = response.config.region ?? ''
  form.bucket = response.config.bucket ?? ''
  form.pathStyleAccess = response.config.pathStyleAccess ?? 'true'
  syncStatus.value = response.sync ?? null
}

/** 更新列表和当前选用状态。 */
function applyCredentials(nextCurrentId: string | null, items: OssAccessCredentialResponse[]) {
  credentials.value = items.map((item) => ({
    ...item,
    current: item.id === nextCurrentId,
  }))
}

/** 普通保存只提交非密钥配置，并复用该动作重试 8081 同步。 */
async function saveConfig() {
  configPending.value = true
  message.value = ''
  errorMessage.value = ''
  try {
    const response = await updateOssConfig({
      endpoint: form.endpoint,
      eciEndpoint: form.eciEndpoint,
      autodlEndpoint: form.autodlEndpoint,
      region: form.region,
      bucket: form.bucket,
      pathStyleAccess: form.pathStyleAccess,
    })
    applyConfig(response)
    showSyncResult(response.sync)
  } catch (error) {
    errorMessage.value = errorText(error, '保存 OSS 配置失败')
  } finally {
    configPending.value = false
  }
}

/** 使用当前选用凭据测试 8080 公网路径。 */
async function testCurrentConnection() {
  message.value = ''
  errorMessage.value = ''
  try {
    await testOssConnection()
    message.value = 'OSS 公网连接测试成功'
  } catch (error) {
    errorMessage.value = errorText(error, 'OSS 公网连接测试失败')
  }
}

/** 新增凭据但不自动选用，避免意外切换上传与训练凭据。 */
async function addCredential() {
  credentialPending.value = true
  message.value = ''
  errorMessage.value = ''
  try {
    await createOssAccessCredential({
      name: credentialForm.name.trim(),
      accessKeyId: credentialForm.accessKeyId.trim(),
      accessKeySecret: credentialForm.accessKeySecret.trim(),
    })
    credentialForm.name = ''
    credentialForm.accessKeyId = ''
    credentialForm.accessKeySecret = ''
    await refreshCredentials()
    message.value = 'OSS Access Credential 已新增，请选择后再使用'
  } catch (error) {
    errorMessage.value = errorText(error, '新增 OSS Access Credential 失败')
  } finally {
    credentialPending.value = false
  }
}

/** 选用凭据并展示 8080/8081 同步结果。 */
async function selectCredential(item: OssAccessCredentialResponse) {
  credentialPending.value = true
  message.value = ''
  errorMessage.value = ''
  try {
    const response = await selectOssAccessCredential(item.id)
    applyCredentials(response.id, credentials.value)
    showSyncResult(response.sync)
  } catch (error) {
    errorMessage.value = errorText(error, '选用 OSS Access Credential 失败')
  } finally {
    credentialPending.value = false
  }
}

/** 只修改凭据名称，Key/Secret 通过新增并选用完成轮换。 */
async function renameCredential(item: OssAccessCredentialResponse) {
  const nextName = window.prompt('新的 OSS Access Credential 名称', item.name)?.trim()
  if (!nextName || nextName === item.name) {
    return
  }
  credentialPending.value = true
  message.value = ''
  errorMessage.value = ''
  try {
    await renameOssAccessCredential(item.id, nextName)
    await refreshCredentials()
    message.value = '名称已更新'
  } catch (error) {
    errorMessage.value = errorText(error, '修改名称失败')
  } finally {
    credentialPending.value = false
  }
}

/** 测试已保存凭据；结果只显示脱敏提示与后端详情。 */
async function testCredential(item: OssAccessCredentialResponse) {
  message.value = ''
  errorMessage.value = ''
  delete testResults[item.id]
  try {
    const response = await testSavedOssAccessCredential(item.id)
    testResults[item.id] = response.detail
  } catch (error) {
    errorMessage.value = errorText(error, 'OSS Access Credential 测通失败')
  }
}

/** 删除非当前凭据，当前凭据由后端和按钮双重保护。 */
async function deleteCredential(item: OssAccessCredentialResponse) {
  if (item.current || !window.confirm(`确认删除 OSS Access Credential「${item.name}」？`)) {
    return
  }
  credentialPending.value = true
  message.value = ''
  errorMessage.value = ''
  try {
    await deleteOssAccessCredential(item.id)
    await refreshCredentials()
    message.value = 'OSS Access Credential 已删除'
  } catch (error) {
    errorMessage.value = errorText(error, '删除 OSS Access Credential 失败')
  } finally {
    credentialPending.value = false
  }
}

/** 重新读取凭据列表。 */
async function refreshCredentials() {
  const response = await fetchOssAccessCredentials()
  applyCredentials(response.currentId, response.items)
}

/** 统一展示同步成功或部分失败。 */
function showSyncResult(sync: OssSyncStatus | null | undefined) {
  syncStatus.value = sync ?? null
  if (!sync) {
    message.value = 'OSS 配置已保存'
    return
  }
  message.value = sync.ok ? 'OSS 配置与 8081 已同步' : ''
  if (!sync.ok) {
    errorMessage.value = `${sync.message}。8080 已更新，可再次点击保存重试。`
  }
}

/** 格式化凭据更新时间。 */
function formatTime(value: string) {
  return new Date(value).toLocaleString('zh-CN')
}

/** 提取用户可读错误信息。 */
function errorText(error: unknown, fallback: string) {
  if (error instanceof ApiError) return error.message
  if (error instanceof Error) return error.message
  return fallback
}
</script>

<template>
  <div class="oss-page">
    <p class="admin-hint">
      公网 Endpoint 用于 8080、浏览器上传和 OSS 测通；三个 Endpoint 共享同一 Bucket、Region 与当前凭据。ECI 内网和 AutoDL Endpoint 留空时回退公网。
      凭据列表只显示脱敏值，完整 Secret 仅在新增时提交一次。当前凭据不可删除，轮换请新增后选用。
    </p>
    <h2 class="admin-page-title">OSS 配置</h2>

    <section class="admin-card oss-section">
      <div class="oss-section-heading">
        <div>
          <h3>共享存储配置</h3>
          <p class="oss-section-note">上传与训练共用同一 Bucket、Region 和当前 OSS Access Credential。</p>
        </div>
        <span class="badge badge--success">公网路径</span>
      </div>
      <form class="admin-form" @submit.prevent="saveConfig">
        <label class="admin-field">
          <span>公网 Endpoint</span>
          <input v-model="form.endpoint" class="admin-input" type="text" placeholder="https://oss-cn-hangzhou.aliyuncs.com" />
        </label>
        <label class="admin-field">
          <span>ECI 内网 Endpoint</span>
          <input v-model="form.eciEndpoint" class="admin-input" type="text" placeholder="留空则回退公网 Endpoint" />
        </label>
        <label class="admin-field">
          <span>AutoDL Endpoint</span>
          <input v-model="form.autodlEndpoint" class="admin-input" type="text" placeholder="留空则回退公网 Endpoint" />
        </label>
        <label class="admin-field">
          <span>Region</span>
          <input v-model="form.region" class="admin-input" type="text" placeholder="cn-hangzhou" />
        </label>
        <label class="admin-field">
          <span>Bucket</span>
          <input v-model="form.bucket" class="admin-input" type="text" placeholder="shared-bucket" />
        </label>
        <label class="admin-field">
          <span>Path Style Access</span>
          <select v-model="form.pathStyleAccess" class="admin-input">
            <option value="true">true（MinIO 推荐）</option>
            <option value="false">false（阿里云 OSS）</option>
          </select>
        </label>
        <div class="admin-actions">
          <button class="cloud-btn cloud-btn--primary" type="submit" :disabled="configPending">
            {{ configPending ? '保存中…' : '保存配置' }}
          </button>
          <button class="cloud-btn cloud-btn--ghost" type="button" :disabled="configPending" @click="testCurrentConnection">
            测试公网连接
          </button>
        </div>
      </form>
      <div v-if="syncStatus" class="oss-sync-status" :class="{ 'oss-sync-status--ok': syncStatus.ok }">
        <strong>{{ syncStatus.ok ? '8081 已同步' : '8081 同步不完整' }}</strong>
        <span>Bucket/Region/Endpoint：{{ syncStatus.configSynced ? '已同步' : '未同步' }}</span>
        <span>Key：{{ syncStatus.credentialSynced ? '已同步' : '未同步' }}</span>
        <span v-if="!syncStatus.ok">{{ syncStatus.message }}</span>
      </div>
    </section>

    <section class="admin-card oss-section">
      <div class="oss-section-heading">
        <div>
          <h3>OSS Access Credentials</h3>
          <p class="oss-section-note">列表中只显示名称、脱敏值、当前状态和更新时间。</p>
        </div>
      </div>

      <form class="admin-form oss-add-form" @submit.prevent="addCredential">
        <label class="admin-field">
          <span>名称</span>
          <input v-model="credentialForm.name" class="admin-input" type="text" maxlength="128" placeholder="例如 Platform OSS" />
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
          <button class="cloud-btn cloud-btn--primary" type="submit" :disabled="credentialPending">新增凭据</button>
        </div>
      </form>

      <p v-if="message">{{ message }}</p>
      <p v-if="errorMessage" class="error-text" role="alert">{{ errorMessage }}</p>

      <div v-if="credentials.length" class="oss-table-wrap">
        <table class="admin-table oss-table">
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
                <span v-else class="oss-muted">非当前</span>
              </td>
              <td>{{ formatTime(item.updatedAt) }}</td>
              <td>
                <div class="oss-row-actions">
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
                <p v-if="testResults[item.id]" class="oss-test-detail">{{ testResults[item.id] }}</p>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else class="oss-empty">暂无 OSS Access Credential。</p>
    </section>
  </div>
</template>

<style scoped>
.oss-page {
  display: grid;
  gap: 16px;
}

.oss-section {
  display: grid;
  gap: 18px;
}

.oss-section-heading {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: flex-start;
}

.oss-section-heading h3 {
  margin: 0;
}

.oss-section-note {
  margin: 6px 0 0;
  color: #94a3b8;
}

.oss-sync-status {
  display: grid;
  gap: 4px;
  padding: 12px 14px;
  border: 1px solid rgba(248, 113, 113, 0.45);
  border-radius: 10px;
  background: rgba(239, 68, 68, 0.12);
  color: #fca5a5;
}

.oss-sync-status--ok {
  border-color: rgba(16, 185, 129, 0.4);
  background: rgba(16, 185, 129, 0.12);
  color: #6ee7b7;
}

.oss-add-form {
  max-width: 720px;
  padding: 16px;
  border: 1px dashed #2b3f57;
  border-radius: 10px;
}

.oss-table-wrap {
  overflow-x: auto;
}

.oss-table td {
  vertical-align: top;
}

.oss-row-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.oss-row-actions .cloud-btn {
  min-height: 32px;
  padding: 0 10px;
}

.oss-test-detail,
.oss-empty,
.oss-muted {
  color: #94a3b8;
}

.oss-test-detail {
  margin: 8px 0 0;
  font-size: 12px;
}
</style>
