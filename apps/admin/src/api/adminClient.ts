import { ApiError, type ApiResponse } from '@xjicloud/shared'

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? ''

export { ApiError, type ApiResponse }

function getToken() {
  return localStorage.getItem('xjicloud_admin_token')
}

export function setAdminToken(token: string | null) {
  if (token) {
    localStorage.setItem('xjicloud_admin_token', token)
  } else {
    localStorage.removeItem('xjicloud_admin_token')
  }
}

export async function adminRequest<T>(path: string, options: RequestInit = {}): Promise<T> {
  const headers = new Headers(options.headers ?? {})
  const token = getToken()
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }
  if (!(options.body instanceof FormData) && !headers.has('Content-Type') && options.body) {
    headers.set('Content-Type', 'application/json')
  }

  const response = await fetch(`${API_BASE}${path}`, { ...options, headers })
  const payload = (await response.json()) as ApiResponse<T>
  if (!response.ok || !payload.success) {
    throw new ApiError(payload.message ?? response.statusText, response.status)
  }
  return payload.data
}

export interface AdminAuthResponse {
  token: string
  username: string
}

export interface DashboardResponse {
  workerCount: number
  onlineWorkers: number
  queueDepth: number
  runningJobs: number
  completedJobsToday: number
  failedJobs: number
}

export interface OssSyncStatus {
  ok: boolean
  configSynced: boolean
  credentialSynced: boolean
  message: string
}

export interface OssConfigResponse {
  config: Record<string, string>
  sync?: OssSyncStatus | null
}

export interface OssAccessCredentialResponse {
  id: string
  name: string
  accessKeyHint: string
  current: boolean
  updatedAt: string
}

export interface OssAccessCredentialListResponse {
  currentId: string | null
  items: OssAccessCredentialResponse[]
}

export interface OssAccessCredentialSelectResponse extends OssAccessCredentialResponse {
  sync: OssSyncStatus
}

export interface OssAccessCredentialTestResponse {
  ok: boolean
  accessKeyHint: string
  detail: string
}

export interface EciAccessCredentialResponse {
  id: string
  name: string
  accessKeyHint: string
  current: boolean
  updatedAt: string
}

export interface EciAccessCredentialListResponse {
  currentId: string | null
  items: EciAccessCredentialResponse[]
}

export type EciAccessCredentialSelectResponse = EciAccessCredentialResponse

export interface EciAccessCredentialTestResponse {
  ok: boolean
  accessKeyHint: string
  detail: string
}

export interface WorkerResponse {
  id: string
  name: string
  status: 'IDLE' | 'BUSY' | 'OFFLINE'
  gpuInfo: string | null
  lastHeartbeat: string
  currentJobId: string | null
  registeredAt: string
}

export interface JobResponse {
  id: string
  projectId: string
  name: string
  status: string
  progress: number
  stage: string | null
  message: string | null
  downloadUrl: string | null
  errorMessage: string | null
  createdAt: string
  updatedAt: string
}

export type CloudAccessKeyResource = 'ECI_OPENAPI' | 'OSS'

export interface CloudAccessKeyResponse {
  id: string
  name: string
  accessKeyHint: string
  secretConfigured: boolean
  resources: CloudAccessKeyResource[]
  selectedResources: CloudAccessKeyResource[]
  createdAt: string
  updatedAt: string
  label: string
}

export interface CloudAccessKeyListResponse {
  resource: CloudAccessKeyResource
  currentId: string | null
  items: CloudAccessKeyResponse[]
}

export interface CloudAccessKeySelectResponse extends CloudAccessKeyResponse {
  appliedResource: CloudAccessKeyResource
}

export interface CloudAccessKeyTestResponse {
  resource: CloudAccessKeyResource
  ok: boolean
  accessKeyHint: string | null
  detail: string
  persistedCurrent: boolean
  appliedToEciManager: boolean
}

export type CloudResourceConfigSectionId = 'network' | 'oss' | 'advanced'

export interface CloudResourceConfigField {
  key: string
  displayName: string
  groupLabel: string
  value: string
  source: string
  allowEmpty: boolean
  valueType: string
  validationRule: string
}

export interface CloudResourceConfigSection {
  id: CloudResourceConfigSectionId
  label: string
  fields: CloudResourceConfigField[]
}

export interface CloudResourceConfigResponse {
  network: CloudResourceConfigSection
  oss: CloudResourceConfigSection
  advanced: CloudResourceConfigSection
}

export function adminLogin(username: string, password: string) {
  return adminRequest<AdminAuthResponse>('/api/v1/admin/auth/login', {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  })
}

export function fetchDashboard() {
  return adminRequest<DashboardResponse>('/api/v1/admin/dashboard')
}

export function fetchOssConfig() {
  return adminRequest<OssConfigResponse>('/api/v1/admin/oss')
}

export function updateOssConfig(config: Record<string, string>) {
  return adminRequest<OssConfigResponse>('/api/v1/admin/oss', {
    method: 'PUT',
    body: JSON.stringify({ config }),
  })
}

export function testOssConnection() {
  return adminRequest<void>('/api/v1/admin/oss/test', { method: 'POST' })
}

/** 读取 OSS 专属凭据列表。 */
export function fetchOssAccessCredentials() {
  return adminRequest<OssAccessCredentialListResponse>('/api/v1/admin/oss/access-keys')
}

/** 新增 OSS 凭据，不自动选用。 */
export function createOssAccessCredential(payload: {
  name: string
  accessKeyId: string
  accessKeySecret: string
}) {
  return adminRequest<OssAccessCredentialResponse>('/api/v1/admin/oss/access-keys', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

/** 仅修改 OSS 凭据名称。 */
export function renameOssAccessCredential(id: string, name: string) {
  return adminRequest<OssAccessCredentialResponse>(`/api/v1/admin/oss/access-keys/${id}`, {
    method: 'PUT',
    body: JSON.stringify({ name }),
  })
}

/** 删除非当前 OSS 凭据。 */
export function deleteOssAccessCredential(id: string) {
  return adminRequest<void>(`/api/v1/admin/oss/access-keys/${id}`, { method: 'DELETE' })
}

/** 选用 OSS 凭据并返回 8081 同步结果。 */
export function selectOssAccessCredential(id: string) {
  return adminRequest<OssAccessCredentialSelectResponse>(
    `/api/v1/admin/oss/access-keys/${id}/select`,
    { method: 'POST' },
  )
}

/** 使用已保存凭据测试 8080 公网 OSS 路径。 */
export function testSavedOssAccessCredential(id: string) {
  return adminRequest<OssAccessCredentialTestResponse>(
    `/api/v1/admin/oss/access-keys/${id}/test`,
    { method: 'POST' },
  )
}

/** 读取 ECI 专属凭据列表。 */
export function fetchEciAccessCredentials() {
  return adminRequest<EciAccessCredentialListResponse>('/api/v1/admin/eci/access-keys')
}

/** 新增 ECI 凭据，不自动选用。 */
export function createEciAccessCredential(payload: {
  name: string
  accessKeyId: string
  accessKeySecret: string
}) {
  return adminRequest<EciAccessCredentialResponse>('/api/v1/admin/eci/access-keys', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

/** 仅修改 ECI 凭据名称。 */
export function renameEciAccessCredential(id: string, name: string) {
  return adminRequest<EciAccessCredentialResponse>(`/api/v1/admin/eci/access-keys/${id}`, {
    method: 'PUT',
    body: JSON.stringify({ name }),
  })
}

/** 删除非当前 ECI 凭据。 */
export function deleteEciAccessCredential(id: string) {
  return adminRequest<void>(`/api/v1/admin/eci/access-keys/${id}`, { method: 'DELETE' })
}

/** 选用 ECI 凭据并热更新 8081。 */
export function selectEciAccessCredential(id: string) {
  return adminRequest<EciAccessCredentialSelectResponse>(
    `/api/v1/admin/eci/access-keys/${id}/select`,
    { method: 'POST' },
  )
}

/** 使用已保存 ECI 凭据测通连接。 */
export function testSavedEciAccessCredential(id: string) {
  return adminRequest<EciAccessCredentialTestResponse>(
    `/api/v1/admin/eci/access-keys/${id}/test`,
    { method: 'POST' },
  )
}

export function fetchWorkers() {
  return adminRequest<WorkerResponse[]>('/api/v1/admin/workers')
}

export function forceWorkerOffline(workerId: string) {
  return adminRequest<void>(`/api/v1/admin/workers/${workerId}/offline`, { method: 'POST' })
}

export function fetchJobs() {
  return adminRequest<JobResponse[]>('/api/v1/admin/jobs')
}

export function retryJob(jobId: string) {
  return adminRequest<JobResponse>(`/api/v1/admin/jobs/${jobId}/retry`, { method: 'POST' })
}

export function cancelJob(jobId: string) {
  return adminRequest<JobResponse>(`/api/v1/admin/jobs/${jobId}/cancel`, { method: 'POST' })
}

export function fetchStats() {
  return adminRequest<Record<string, number>>('/api/v1/admin/stats')
}

export function fetchCloudAccessKeys(resource: CloudAccessKeyResource) {
  return adminRequest<CloudAccessKeyListResponse>(
    `/api/v1/admin/cloud-access-keys?resource=${resource}`,
  )
}

export function createCloudAccessKey(payload: {
  name: string
  accessKeyId: string
  accessKeySecret: string
  resources: CloudAccessKeyResource[]
  label: string
}) {
  return adminRequest<CloudAccessKeyResponse>('/api/v1/admin/cloud-access-keys', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function updateCloudAccessKey(id: string, payload: { label: string }) {
  return adminRequest<CloudAccessKeyResponse>(`/api/v1/admin/cloud-access-keys/${id}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function deleteCloudAccessKey(id: string) {
  return adminRequest<void>(`/api/v1/admin/cloud-access-keys/${id}`, { method: 'DELETE' })
}

export function selectCloudAccessKey(id: string, resource: CloudAccessKeyResource) {
  return adminRequest<CloudAccessKeySelectResponse>(`/api/v1/admin/cloud-access-keys/${id}/select`, {
    method: 'POST',
    body: JSON.stringify({ resource }),
  })
}

export function testCloudAccessKeyDraft(payload: {
  resource: CloudAccessKeyResource
  accessKeyId: string
  accessKeySecret: string
}) {
  return adminRequest<CloudAccessKeyTestResponse>('/api/v1/admin/cloud-access-keys/test', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function testSavedCloudAccessKey(id: string, resource: CloudAccessKeyResource) {
  return adminRequest<CloudAccessKeyTestResponse>(`/api/v1/admin/cloud-access-keys/${id}/test`, {
    method: 'POST',
    body: JSON.stringify({ resource }),
  })
}

export function fetchCloudResourceConfig() {
  return adminRequest<CloudResourceConfigResponse>('/api/v1/admin/cloud-resource-config')
}

export function saveCloudResourceConfigSection(
  section: CloudResourceConfigSectionId,
  values: Record<string, string>,
) {
  return adminRequest<CloudResourceConfigResponse>(`/api/v1/admin/cloud-resource-config/${section}`, {
    method: 'PUT',
    body: JSON.stringify(values),
  })
}

export function resetCloudResourceConfigSection(section: CloudResourceConfigSectionId) {
  return adminRequest<CloudResourceConfigResponse>(`/api/v1/admin/cloud-resource-config/${section}`, {
    method: 'DELETE',
  })
}

export interface AutoDlConnectionResponse {
  baseUrl: string
}

export interface AutoDlTokenResponse {
  id: string
  name: string
  tokenHint: string
  current: boolean
  updatedAt: string
}

export interface AutoDlTokenListResponse {
  currentId: string | null
  items: AutoDlTokenResponse[]
}

export interface AutoDlTokenTestResponse {
  ok: boolean
  tokenHint: string
  detail: string
}

export type AutoDlDefaultStatus = 'valid' | 'missing' | 'invalid'
export type AutoDlDefaultSource = 'database' | 'environment' | 'configuration-file' | 'missing'

export interface AutoDlTaskDefaultField {
  key: string
  label: string
  value: unknown
  displayValue: unknown | null
  status: AutoDlDefaultStatus
  source: AutoDlDefaultSource
  reason: string
}

export interface AutoDlTaskDefaultsResponse {
  fields: AutoDlTaskDefaultField[]
}

export interface AutoDlTaskDefaultProperty {
  key: string
  value: unknown
  status: AutoDlDefaultStatus
  source: AutoDlDefaultSource
  reason: string
}

export interface AutoDlDiagnosticsResponse {
  eciManagerReachable: boolean
  autodl: {
    baseUrl: string
    source: string
  }
  currentToken: {
    configured: boolean
    tokenHint: string
  }
  taskDefaultsProperties: AutoDlTaskDefaultProperty[]
  lastTokenTest: {
    ok: boolean | null
    detail: string
    testedAt: string | null
  }
}

/** 读取 8081 当前生效的 AutoDL Cloud Connection。 */
export function fetchAutoDlConnection() {
  return adminRequest<AutoDlConnectionResponse>('/api/v1/admin/autodl/connection')
}

/** 保存 AutoDL Cloud Connection 并立即热更新 8081。 */
export function saveAutoDlConnection(baseUrl: string) {
  return adminRequest<AutoDlConnectionResponse>('/api/v1/admin/autodl/connection', {
    method: 'PUT',
    body: JSON.stringify({ baseUrl }),
  })
}

/** 读取 AutoDL 独立 Token 列表。 */
export function fetchAutoDlTokens() {
  return adminRequest<AutoDlTokenListResponse>('/api/v1/admin/autodl/tokens')
}

/** 新增 AutoDL Token，不自动选用。 */
export function createAutoDlToken(payload: { name: string; token: string }) {
  return adminRequest<AutoDlTokenResponse>('/api/v1/admin/autodl/tokens', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

/** 仅修改 AutoDL Token 名称。 */
export function renameAutoDlToken(id: string, name: string) {
  return adminRequest<AutoDlTokenResponse>(`/api/v1/admin/autodl/tokens/${id}`, {
    method: 'PUT',
    body: JSON.stringify({ name }),
  })
}

/** 选用 AutoDL Token 并热更新 8081。 */
export function selectAutoDlToken(id: string) {
  return adminRequest<AutoDlTokenResponse>(`/api/v1/admin/autodl/tokens/${id}/select`, {
    method: 'POST',
  })
}

/** 使用已保存 Token 测通 AutoDL。 */
export function testSavedAutoDlToken(id: string) {
  return adminRequest<AutoDlTokenTestResponse>(`/api/v1/admin/autodl/tokens/${id}/test`, {
    method: 'POST',
  })
}

/** 删除非当前 AutoDL Token。 */
export function deleteAutoDlToken(id: string) {
  return adminRequest<void>(`/api/v1/admin/autodl/tokens/${id}`, { method: 'DELETE' })
}

/** 读取只读 AutoDL Task Defaults。 */
export function fetchAutoDlTaskDefaults() {
  return adminRequest<AutoDlTaskDefaultsResponse>('/api/v1/admin/autodl/task-defaults')
}

/** 读取 AutoDL 连接、Token 和默认值组合诊断。 */
export function fetchAutoDlDiagnostics() {
  return adminRequest<AutoDlDiagnosticsResponse>('/api/v1/admin/autodl/diagnostics')
}
