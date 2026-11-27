import type { Web2Container } from './container.types'
import { createHttpClient, resolveApiBaseUrl } from '@/shared/infrastructure/http-client'
import { createHttpAuthRepository } from '@/features/identity/infrastructure/repositories/http-auth.repository'
import { createLocalStorageSessionStore } from '@/features/identity/infrastructure/repositories/local-storage-session.store'
import { createHttpProjectRepository } from '@/features/project/infrastructure/repositories/http-project.repository'
import { createLocalWorkspacePersistence } from '@/features/project/infrastructure/repositories/local-workspace.persistence'
import { createHttpTrainingJobRepository } from '@/features/dataset-training/infrastructure/repositories/http-training-job.repository'
import { createDatasetImageConversion } from '@/features/dataset-training/infrastructure/adapters/dataset-image-conversion.adapter'
import type { ImageConversionPort } from '@/features/dataset-training/domain/repositories/image-conversion.port'
import { createFetchJobEventAdapter } from '@/features/dataset-training/infrastructure/adapters/fetch-job-event.adapter'
import { createXhrObjectStorage } from '@/features/dataset-training/infrastructure/adapters/xhr-object-storage.adapter'
import { createJobWatchHub } from '@/features/dataset-training/application/job-watch-hub'
import { createHttpModelAssetRepository } from '@/features/model-asset/infrastructure/repositories/http-model-asset.repository'
import { createOpfsModelCache } from '@/features/model-asset/infrastructure/repositories/opfs-model-cache'
import { createHttpViewerStorage } from '@/features/viewer/infrastructure/repositories/http-viewer-storage.repository'
import { createPostMessageEditorBridge } from '@/features/editor/infrastructure/post-message-editor.bridge'

export type CreateContainerOptions = {
  storage?: Storage
  fetchImpl?: typeof fetch
  baseUrl?: string
  onUnauthorized?: () => void
  imageConversion?: ImageConversionPort
}

export function createWeb2Container(options: CreateContainerOptions = {}): Web2Container {
  const storage = options.storage ?? localStorage
  const session = createLocalStorageSessionStore(storage)
  const workspace = createLocalWorkspacePersistence(storage, () => session.read()?.userId ?? null)
  const workspaceReset = {
    clearJobs: () => undefined as void,
  }
  const unauthorized = {
    notifyUnauthorized(token?: string | null) {
      if (token !== undefined && token !== session.getToken()) return
      workspace.setActiveProjectId(null)
      session.clear()
      workspaceReset.clearJobs()
      options.onUnauthorized?.()
    },
  }

  const http = createHttpClient({
    baseUrl: options.baseUrl ?? resolveApiBaseUrl(),
    fetchImpl: options.fetchImpl,
    tokenProvider: session,
    unauthorized,
  })

  const jobs = createHttpTrainingJobRepository(http)
  const jobEvents = createFetchJobEventAdapter({
    baseUrl: options.baseUrl ?? resolveApiBaseUrl(),
    fetchImpl: options.fetchImpl,
    tokenProvider: session,
    unauthorized,
  })
  const jobWatch = createJobWatchHub({ jobs, events: jobEvents })
  workspaceReset.clearJobs = () => jobWatch.clear()
  const models = createHttpModelAssetRepository(http, () => createOpfsModelCache(session.read()?.userId ?? null), () => session.read()?.userId ?? null)

  const container: Web2Container = {
    auth: createHttpAuthRepository(http),
    session,
    projects: createHttpProjectRepository(http),
    workspace,
    jobs,
    jobEvents,
    objectStorage: createXhrObjectStorage(),
    imageConversion: options.imageConversion ?? createDatasetImageConversion(),
    jobWatch,
    models,
    viewerStorage: createHttpViewerStorage({ http, models }),
    editorBridge: createPostMessageEditorBridge(),
    resetWorkspace() {
      workspace.setActiveProjectId(null)
      jobWatch.clear()
    },
  }

  return container
}
