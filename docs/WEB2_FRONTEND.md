# web2 前端架构（DDD）

> 给开发者与 AI Agent 的 **当前用户前端知识库**。包级入门见 [apps/web2/README.md](../apps/web2/README.md)；改代码时的硬规则见 [apps/web2/AGENTS.md](../apps/web2/AGENTS.md)。  
> 全仓后端 / Worker / 部署仍以 [AGENT_CONTEXT.md](./AGENT_CONTEXT.md) 为准。工程规则、验证与 Code Review 以 [TEAM_ENGINEERING.md](./TEAM_ENGINEERING.md) 为准。  
> **最后更新：** 2026-11-24

本文记录的是 **已经落地的** 结构，不是愿景。**`apps/web2` 是当前用户产品面**；`apps/web` 已弃用。同一套 `/api/v1` 后端。UI 为浅色壳 + 暗画布，不是旧版暗色 Twilight Amber。

---

## 1. 一句话

web2 把「数据生产、用例编排、视图消费」拆开：Domain 不依赖框架；Infrastructure 把 `/api/v1` 与浏览器 API 翻译成实体；Presentation 只渲染用例结果。

前端 DDD **不是** 把后端微服务目录抄进 Vue。它解决的是 view 里同时出现 `fetch`、字段换算、权限判断、Pinia 杂物抽屉的问题。

---

## 2. 设计原则

1. **依赖向内**：Presentation → Application → Domain。Infrastructure 实现 Domain 的 port。Domain 不知道 HTTP、Vue、localStorage。
2. **限界上下文（BC）按业务能力切**，不按页面切。一个页面可以组合多个 BC 的 composable。
3. **防腐层（ACL）在 mapper**：后端 `snake_case`、`state` 魔法数、`records` 列表键只出现在 `infrastructure/mappers`。
4. **用例是剧本**：`loginUseCase`、`submitDatasetUseCase`、`openEditorUseCase` 这类扁平函数，便于单测。
5. **Result 不抛进 UI**：`Result<T> = readonly [error, data]`。错误码在 `DomainError`，文案在 i18n `errors.*`。
6. **组合根唯一**：`createWeb2Container()` 是唯一 `new` 仓库实现的地方。
7. **够用就停**：不要为登录页再拆 12 层。新规则先放领域服务；只有跨实体或跨端口时才加用例。

通用方法论见 `.agents/skills/frontend-ddd/SKILL.md`。冲突时以 **本仓库 web2 目录与测试** 为准。

---

## 3. 运行时与组合根

```mermaid
flowchart TB
  main["main.ts"]
  create["createWeb2Container"]
  provide["app.provide CONTAINER_KEY"]
  runtime["installContainer / getContainer"]
  router["router.beforeEach"]
  views["Presentation views"]
  composables["feature composables"]
  uc["application use cases"]
  domain["domain entities and services"]
  ports["repository ports"]
  infra["HTTP mappers adapters"]
  api["Spring Boot /api/v1"]

  main --> create
  create --> provide
  create --> runtime
  runtime --> router
  views --> composables
  composables --> provide
  composables --> uc
  uc --> domain
  uc --> ports
  create --> infra
  infra --> ports
  infra --> api
```

启动顺序（`src/main.ts`）：

1. `createWeb2Container()` 注入 `localStorage`、`fetch`、各 HTTP 仓库、JobWatchHub、EditorBridge。
2. `installContainer(container)` 给路由守卫。
3. `app.provide(CONTAINER_KEY, container)` 给 composable 的 `inject`。
4. 挂 i18n、router、样式。

401 时 HTTP 客户端调用 `unauthorized.notifyUnauthorized()`：清 session、清 workspace、清 job watch。不要在页面里再写一套登出副作用。

测试可传入假 `storage` / `fetchImpl` / `baseUrl` 构造容器，不必起 Vite。

---

## 4. 目录与层

```text
apps/web2/src/
├── main.ts
├── app/                 # 组合根、路由、i18n（不是 Domain）
├── shared/              # 跨 BC 内核：Result、DomainError、HTTP、架构测试
├── features/<bc>/
│   ├── domain/
│   │   ├── entities/
│   │   ├── services/          # 纯函数不变量
│   │   └── repositories/      # 接口 only，文件名 *.repository.ts 或 *.port.ts
│   ├── application/
│   │   └── use-cases/
│   ├── infrastructure/
│   │   ├── mappers/
│   │   ├── repositories/
│   │   └── adapters/
│   └── presentation/
│       ├── composables/
│       └── *.vue
└── presentation/        # 壳：CloudLayout、AppButton、styles、errors
```

`src/presentation` **不是** 第六个 BC。它只放跨页面的视觉与 `formatDomainError`。Help 页没有独立领域，可以放在这里。

Vite 别名 `@` → `src/`。**Vue 单文件里不要用** `../../domain`：从 `presentation/*.vue` 出发会指到 `features/` 而不是该 BC 的 domain。

Vitest 配置与 Vite 配置分离（`vitest.config.ts`），避免 plugin 类型冲突。

---

## 5. 共享内核（`src/shared`）

| 模块 | 作用 |
|------|------|
| `result.ts` | `ok` / `err` / `isOk` |
| `domain-error.ts` | `DomainErrorCode` 联合类型 + `DomainError` |
| `di.ts` | `CONTAINER_KEY` |
| `infrastructure/http-client.ts` | Bearer、JSON/blob、`downloadBytes` 进度、映射 `ApiError` |
| `unwrap.ts`（presentation） | 仅 UI 需要把 Result 摊开时用，不要在 domain 用 |
| `architecture.spec.ts` | 依赖方向门禁 |
| `parity.spec.ts` | 与旧站能力对应的用例文件必须存在 |

HTTP 客户端属于 **shared infrastructure**，不是某个 BC 的领域。各 BC 的 `http-*.repository.ts` 只依赖 `HttpClient` 接口，不直接 `fetch`。

当前错误码（改码时同步 `src/app/i18n/index.ts` 的 `errors.*`）：

`AUTH_*`、`DATASET_*`、`JOB_*`、`PROJECT_*`、`MODEL_*`、`VIEWER_CONFIG_INVALID`、`EDITOR_*`、`OSS_UPLOAD_FAILED`、`SSE_CONNECT_FAILED`、`NETWORK`、`UNKNOWN`。

---

## 6. 限界上下文

跨 BC 规则：A 的 presentation 可以调用 B 的 **composable**（同一页面组合）。A 的 domain **禁止** import B 的 infrastructure。需要 B 的能力时，在组合根把 B 的 port 注入，或在 Application 显式传入 deps。

### 6.1 Identity（身份）

| | |
|--|--|
| UL | UserSession、Captcha、SmsChallenge、AccountProfile、登录/手机号注册/补全资料 |
| 实体 | `user-session.entity`、`captcha.entity`、`account-profile.entity` |
| 领域服务 | `captcha-policy.service`（登录是否强制验证码）、`registration-policy.service`（大陆手机号/密码） |
| Ports | `AuthRepository`、`SessionStore` |
| 基础设施 | `http-auth.repository`、`local-storage-session.store` |
| 用例 | `loginUseCase`、`sendRegistrationSmsUseCase`、`registerUseCase`、`loadProfileUseCase`、`updateProfileUseCase`、`resolveAuthNavigation` |
| UI | `LoginView`、`RegisterForm`、`AccountView`、`useAuthSession` |

会话在 localStorage。`isAuthenticated` 以 JWT `exp` 为准（用户 token 7 天）。过期或 API 401 清会话并回登录页；登出不清最近工程。路由用 `isAuthenticated(session)` + `resolveAuthNavigation`，不要在每个页面手写 if。

手机号注册先消费图形验证码发送短信，再提交短信 challenge 与密码；成功保留会话，进入 /app/account。profileRequired 在本地会话持久化，守卫将未补资料的新用户导向账户页；后端独立强制资料门槛。资料保存同步会话昵称与完成标志，菜单打开时重新读取；旧账号继续用用户名/密码登录。「我的 → 账户信息」可编辑昵称/邮箱/单位，手机号只读。短信默认关闭，错误提示明确区分未开通；完整配置与验收见 [PHONE_REGISTRATION.md](./PHONE_REGISTRATION.md)。

### 6.2 Project（工程）

| | |
|--|--|
| UL | Project、最近打开 |
| 实体 | `project.entity`（id/name/description/createdAt） |
| 领域服务 | `recent-projects.service`（上限 `MAX_RECENT_PROJECTS` = 5） |
| Ports | `ProjectRepository`、`WorkspacePersistence`（当前工程 id、按账号隔离的最近列表） |
| UI | `HomeView`、`ProjectListView`、`useProjectWorkspace` |

「当前工程」是 workspace 持久化，不是后端字段。查看器、上传、编辑器都读 `activeProjectId()`。

### 6.3 Dataset-training（数据集与训练）

| | |
|--|--|
| UL | Dataset、TrainingJob、归档图片、manifest、SSE |
| 实体 | `training-job.entity` |
| 领域服务 | `prepare-dataset.usecase`（扫描目录、确认范围/类别规则、转换与汇总）、`dataset-archive.service`（准备后图片、四位序号、manifest）、`job-policy.service`（能否取消/删除）、`sse-buffer.service` |
| Ports | `TrainingJobRepository`、`JobEventPort`、`ObjectStoragePort` |
| 应用 | `submit-dataset.usecase`、`start-training.usecase`、`job-watch-hub`（进程内订阅，SSE + 30 秒 REST 快照补漏，401 时清空） |
| 适配器 | `xhr-object-storage`（OSS presigned PUT 进度）、`fetch-job-event`（SSE，断流后重连，不能走普通 JSON client） |
| UI | `UploadView`、`DatasetUploadPanel`、`TrainingJobPanel`、`useDatasetTraining` |

目录预处理在本地完成：支持 JPG、PNG、WebP、HEIF；用户先确认子目录、非图片和非 JPEG 处理规则，JPEG 原样保留，转换结果以 JPEG 归档。上传只发送确认后的归档；归档 **不是** zip。上传完成只把数据集设为 READY；用户点开始训练后才创建本次训练执行并入队；重试复用任务记录，不复用执行。列表按数据集显示，只有附带任务的行参与 SSE 观察。上传可在当前页面会话内暂停：当前文件传完后停止启动下一个文件，继续时从未上传文件接续；关闭页面或切换项目会中止 PUT 并保留 UPLOADING 记录。主动取消上传时先中止 PUT，再删除数据集；删除失败时显示错误并保留记录以便重试。在途 PUT 可能在清理后写入并留下对象。PLY 上传不属于本 BC。

当数据集可开始或重试时，`TrainingJobPanel` 显示云服务选择：阿里云（`ALIYUN`）或 AutoDL（`AUTODL`）。默认阿里云；选择只用于本次提交，提交返回后重置，下一次重试不继承上次选择，可以重新选云。HTTP 适配器将 `{ provider }` 发送到 `POST /api/v1/datasets/{datasetId}/training`。镜像和资源由后端按服务商配置，页面不提供这些选项。

训练任务快照与进度事件都映射 `computeStatus`、`cloudStatus`、`computeStatusReason`、`cancellationPending`、`cleanupPending` 和 `updatedAt`。旧响应缺少取消/清理布尔字段时按 `false` 处理；快照同版本时允许 REST 补全或更新完整任务详情（包括签名下载地址），较旧事件或快照不会覆盖当前任务。版本比较保留 Instant 纳秒精度，并按时区偏移比较时间。终态事件会独立补全 REST 详情；旧请求不覆盖 SSE 终态，后续 REST 轮询重取详情，临时失败后继续轮询恢复。创建等待、实例启动和任务运行状态的原始分类位于 domain policy，展示文案由 presentation 映射到 i18n；取消或资源清理未完成时继续同步，并禁用删除操作，直到清理确认。

### 6.4 Model-asset（模型资产）

| | |
|--|--|
| UL | ModelAsset、PLY/SPZ、下载 token、export、分片上传会话、本机 OPFS 缓存 |
| 领域服务 | `model-format.service`（格式与 2GB 上限）、`chunk-range.service`、`model-list.service`、`model-cache.service`（修订命中） |
| Port | `ModelAssetRepository`、`CloudModelCachePort` |
| 用例 | `listModelsUseCase`、`uploadModelUseCase`（顺序分片续传）、`deleteModelUseCase`、`downloadModelToDiskUseCase`、`listCachedModelsUseCase` |
| UI | `useModelAssets`、`ModelUploadPanel`（查看/下载/删除）、`SettingsView`（`/app/settings` 删缓存） |

没有工程 id 时 `MODEL_PROJECT_REQUIRED`。非法扩展名 `MODEL_INVALID_FORMAT`。超过 2GB `MODEL_TOO_LARGE`。

### 6.5 Viewer（查看）

| | |
|--|--|
| UL | ViewerConfig v2、defaultView、模型摘要 |
| 实体 | `viewer-config.entity`（仍包含标注/立方体类型，供配置解析；**当前产品页不提供绘制 UI**） |
| 领域服务 | `parseViewerConfig` / 空配置 |
| Port | `ViewerStoragePort`（列表、字节、config、export） |
| UI | `LayerViewerView`、`Native3DGSViewer`、`useViewerStorage` |

画布由固定 `@native3dgs/web@0.2.2-preview.4` 与官方 `/vue` composable 提供 WebGPU；preview.4 对 SPZ v4 使用有界 Zstd/OPFS 分批解码，并通过可选 `snapshot.decoder` 字段提供批次与内存诊断。SDK 仅在 presentation 引擎边界出现。`ViewerSession` 只管宿主加载 identity、取消、错误映射、相机命令与截图。demo（`:5186`，`demo/native3dgs`）与云页使用同一组件，不复制调试查看器。

只读功能：本机 PLY/SPZ、选择工程模型、取消下载/解码、关闭、固定/自由浏览、适配/重置/Y翻转、缩放、本机 PNG 截图。不提供查看页上传/删除、标注/擦除/修改模型；资产管理和高级编辑仍由各自 BC 负责。云页保留 `?modelId=`，模型字节通过原有带 Bearer 的仓储与 OPFS 缓存取得 File；HTTP 下载新增可选 AbortSignal，旧调用保持兼容。候选失败/取消保留旧场景，新打开或卸载使旧事务失效。

SDK 已规范化为 RUB；不照搬旧 Spark 的根节点翻转，也不加 Canvas CSS 镜像。已有 viewer-config 只存 position/quaternion，无法确认坐标系与来源，新查看器自动取景并提示，不改 JSON 或把未知旧视角错误套上新场景。配置实体/解析仍保留供其他能力使用。

运行要求：Node 24.14+，浏览器 HTTPS/localhost、安全存储和可用 WebGPU。支持 binary little-endian PLY 与基础 SPZ，ASCII PLY 是明确错误态。构建前校验并完整复制 SDK 资产/许可证；mjs 与 Worker 必须为 JavaScript MIME，wasm 为 application/wasm，不能 SPA fallback。云壳不强制跨源隔离，decoder auto 可回退单线程；独立 demo 的隔离头仅用于 demo，不影响 SuperSplat/地图。详见包 README。

### 6.6 Editor（高级编辑）

| | |
|--|--|
| UL | EditorLaunch、空白会话、云端模型、本地文件、iframe dirty |
| 实体 | `EditorLaunchParams`（`signedUrl` / `fileName` / `modelId` 均可选） |
| 领域服务 | `createBlankEditorLaunch`、`createRemoteEditorLaunch`、`hasRemoteScene` |
| Port | `EditorBridgePort`（`buildSrc`、`isDirty`、`exportPly`） |
| 协议 | `supersplat-protocol.ts`（postMessage 常量、`buildSuperSplatSrc`） |
| 用例 | `openEditorUseCase`（下载 token）、`prepareLocalEditorLaunch`、`blankEditorLaunch`、`saveEditorExportUseCase`（PLY/SPZ + 覆盖）、`saveEditorAsNewModelUseCase`（必填名称 + 分片上传） |
| UI | `SuperSplatEditorView`、`useEditorSession` |

无云端模型、无当前工程都可以进入 `/app/supersplat`。空白 iframe：`/supersplat/index.html?embedded=1` 且 **没有** `load=`。本地打开：校验格式后 `blob:` URL 作为 `load`。云端保存仅当 iframe 带回的 `modelId` 与当前云端会话一致。

---

## 7. 数据流（强制方向）

```text
View 事件
  → composable
    → use case(deps from container)
      → domain 不变量
      → port
        → mapper ← DTO
        → HttpClient / XHR / SSE / postMessage
```

**反例（禁止）：**

- `.vue` 里 `fetch('/api/v1/...')`
- 模板里 `price * 0.9`、列表 `dto.records.map`
- domain 文件 `import { ref } from 'vue'`
- composable `import { mapJobFromDto }`
- 在 `LayerViewerView` 里解析 viewer-config JSON 字段

**正例（登录）：**

```text
LoginView
  → useAuthSession().login(input)
    → loginUseCase({ auth, session }, input)
      → assertCaptchaForMode
      → AuthRepository.login
      → SessionStore.persist
    → Result<UserSession>
  → formatDomainError
```

---

## 8. Presentation 约定

- Composable 只暴露：命令函数 + 给模板的只读状态。不要把 repository 漏出给模板。
- 跨 BC 页面（查看器同时要工程、模型、配置）分别 `useProjectWorkspace` / `useModelAssets` / `useViewerStorage`。
- 壳组件：`AppButton`（primary | ghost | destructive）、`AppSheet`、`WaitOverlay`（导出/传输等待层，z-index 70，高于 Sheet 60）、`AppToast`、`ToolIcon`。等待快照在 `presentation/wait-session.ts`，不含业务规则。
- 样式：`shell.css` 产品壳；`viewer-canvas.css` 画布 + 查看器浮动检查器。
- 动效：`presentation/motion.ts`（`bounce: 0` 默认，手势动量才用轻微 bounce）。尊重 `prefers-reduced-motion` / `prefers-reduced-transparency`。

---

## 9. 测试金字塔（web2）

| 层 | 现有重点 |
|----|----------|
| Domain | captcha、归档、job policy、模型格式、viewer-config、最近工程、editor launch |
| Application | auth、project、submit-dataset、editor open/export/local |
| Shared | HTTP 客户端、mapper 快照、architecture、parity |
| Presentation | 不强制 `@vue/test-utils`；回归靠 `build:web2` + 手工主路径 |
| E2E | 未内置 Playwright；需要登录的流依赖 :8080 |

加不变量时优先写 **domain spec**，不要先堆 E2E。

`architecture.spec.ts` 只扫 `.ts`。Vue 里的违规要靠 review / AGENTS 规则抓住。

---

## 10. 与已弃用的 apps/web、后端的关系

- **`apps/web` 已弃用。** 新功能只进 web2。旧包可作行为对照，不要双写。
- API 契约、JWT、SSE、OSS 直传、本地盘模型：与旧版相同，见 AGENT_CONTEXT §3–§6。
- SuperSplat 静态资源：`vendors/supersplat` → `apps/web2/public/supersplat`（旧版 web 仍可复制一份）。
- Spark 共享包保留供既有调用方使用；当前 web2 查看器改为 Native3DGS SDK，不改 `packages/spark` 或 Rust。
- 功能对齐靠 `parity.spec.ts` 的用例文件清单，不是靠复制 Vue。

---

## 11. 演进时怎么改

1. 点名 BC 与用例（谁、做什么、成功长什么样）。
2. 不变量放 domain service，并补 spec。
3. 新外部形状 → mapper，禁止 DTO 进入 presentation。
4. 在 `container.types.ts` + `create-container.ts` 接上实现。
5. composable 只多一层函数，不把 XHR 细节写进 Vue。
6. `pnpm test:web2` && `pnpm build:web2`。
7. 若新增用户能力，把用例路径加入 `parity.spec.ts`。
8. 架构级变更同步本文日期与根 README / AGENT_CONTEXT 中的 web2 段落。

**不要**为了「更 DDD」把 `Native3DGSViewer` 做成 Domain。WebGPU 是 Presentation + 引擎适配，下载与配置才走 Viewer port。

---

## 12. 已知产品事实（避免 Agent 回退）

- **默认开发入口是 `apps/web2` :5176**（根目录 `pnpm dev`）。
- 旧版 `apps/web` :5174 已弃用，仅 `pnpm dev:web-legacy`。
- web2 `strictPort: true`。
- 查看器已删除厚 `SparkViewport` 与 throwing storage adapter。
- 高级编辑不再用「无模型空状态」挡住 iframe。
- Phosphor 图标必须 `Ph*` 导出，否则生产构建失败。
- 验证码接口无后端即登录不可用，不要把代理失败当成前端回归。
