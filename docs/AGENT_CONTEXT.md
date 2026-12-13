# XJICloud — Agent 上下文记忆文档

> 供 Cursor / 其他 AI Agent 快速理解本仓库的结构、已实现功能、扩展点与约束。  
> 用户面向文档见 [../README.md](../README.md)；部署见 [Deploy.md](Deploy.md)。

**最后更新：** 2026-11-24（**当前用户前端是 `apps/web2`**；查看器使用 Native3DGS WebGPU；`apps/web` 已弃用。见 [WEB2_FRONTEND.md](./WEB2_FRONTEND.md)）

**Agent 硬门槛（先读再改）：** [TEAM_ENGINEERING.md](./TEAM_ENGINEERING.md) — 编程规则、强制功能验证、强制 Code Review。根目录 [AGENTS.md](../AGENTS.md) 是入口。未验证、未审查的生成代码视为未完成。

---

## 1. 项目是什么

**XJICloud** 是一套 **3D Gaussian Splatting（3DGS）建模解决方案云平台**：

- 用户通过 Web 上传图片数据集 → 使用管理端配置的云供应商进行 GPU 容器训练 → 下载产出模型（PLY）
- 用户上传 / 管理 **PLY/SPZ** 模型，用 **Native3DGS WebGPU SDK** 只读查看，用 **SuperSplat** iframe 做高级编辑
- 管理员通过独立 **Vue Admin 面板** 配置 OSS、监控 Worker 与训练任务

技术栈：**Vue 3.5 + Vite + pnpm workspace**（当前用户端为 `apps/web2`，前端 DDD，无 Pinia 作为业务源）；**Spring Boot 3.3 + Java 17**（后端）、**Redis**（任务队列）、**S3 兼容 OSS**（MinIO / 阿里云 OSS）、**Python GPU Worker 容器**（Alibaba Cloud Linux 3）、**Rust/WASM**（浏览器端 Spark）。

**桌面端（Electron/Tauri）已移除**。移动客户端位于 `apps/android`：Flutter Android 宿主与 Native3DGS 0.2.2 本地桥，Identity、Project、Model-asset、Dataset-training、Viewer 五个 BC 已落地。四 Tab 和中央上传提供账号、工程 CRUD/最近、PLY/SPZ 分片及私有租约缓存、图片 OSS 前台上传/任务观察、本机及云模型查看；普通入口为真实产品，`main_probe.dart` 仅开发。2026-10-20 已在 Android 16 / Adreno 750 / 4KB 页真机验证分阶段路径，详细结果和未覆盖项见其 `docs/verification/`。部署 Worker 未观察完成，不能宣称完整训练/产物 E2E；固定 decoder 不支持 16KB 页，原生白画布因无背景 API 与暗画布设计存在明确偏差。维护前读该目录 `AGENTS.md`、`docs/` 与 `plans/`，不得把 mock 或构建成功当作设备验收。

---

## 2. 仓库结构（Monorepo）

```
XJICloud/
├── apps/android/             # Flutter Android 客户端，五个 BC / Native3DGS 原生查看
├── apps/web2/                # 当前用户前端 @xjicloud/web2（:5176，DDD）
├── apps/web/                 # 已弃用：旧用户前端 @xjicloud/web（:5174）
├── apps/admin/               # 管理前端 @xjicloud/admin（:5175，base /admin/）
├── packages/spark/           # Spark 2.0 TS 渲染库 @xjicloud/spark
├── packages/shared/          # 共享 ApiResponse / ApiError
├── services/backend/         # Spring Boot（:8080）
├── services/gpu-worker/      # legacy Worker 源码留存；不由活动部署构建或启动
├── rust/                     # spark-rs、spark-worker-rs WASM
├── vendors/supersplat/       # SuperSplat 预编译静态资源
├── deploy/                   # Compose、Nginx、systemd、K8s
├── docs/                     # AGENT_CONTEXT、TEAM_ENGINEERING、Deploy、WEB2_FRONTEND
├── AGENTS.md                 # Agent 入口（强制验证与 Review）
├── scripts/                  # copy-supersplat-dist 等
├── package.json              # pnpm workspace 根编排
└── pnpm-workspace.yaml
```

---

## 3. 系统架构

```mermaid
flowchart TB
  subgraph clients [Clients]
    UserFE[apps_web2_5176]
    LegacyFE[apps_web_5174_deprecated]
    AdminFE[apps_admin_5175]
  end

  subgraph edge [Edge]
    Nginx[Nginx]
  end

  subgraph core [Backend_8080]
    API[SpringBoot_REST]
    SSE[JobProgressSseService]
    Queue[RedisQueueService]
    OSSSvc[OssStorageService]
    LocalStore[LocalFileStoreService]
  end

  subgraph data [Data]
    PG[(H2_or_PostgreSQL)]
    Redis[(Redis)]
    OSS[(S3_OSS)]
    Disk[/data/xjicloud/]
  end

  subgraph compute [Compute]
    Dispatch[TrainingDispatchScheduler]
    EciManager[eci-manager]
    Container[Aliyun_ECI_or_AutoDL_one-shot_container]
    LegacyApi[legacy_Worker_API_compatibility]
  end

  UserFE --> Nginx
  LegacyFE --> Nginx
  AdminFE --> Nginx
  Nginx --> API
  UserFE -->|presigned_PUT| OSS
  API --> PG
  API --> Redis
  API --> OSSSvc --> OSS
  API --> LocalStore --> Disk
  SSE --> UserFE
  Queue --> Redis
  Queue --> Dispatch
  Dispatch -->|clientRequestId| EciManager
  EciManager --> Container
  Container -->|presigned_GET_PUT| OSS
  LegacyApi -.->|仅保留旧 API 兼容| API
```

> 云资源跨模块设计、训练 provider、eci-manager API 与生命周期决策见 [云资源设计与调用手册](./CLOUD_RESOURCES.md)；涉及云资源/训练派发时先读该手册，具体 HTTP 字段再查对应模块 API 文档。

### 3.1 双存储策略（重要）

| 数据类型 | 存储 | 服务类 |
|----------|------|--------|
| PLY/SPZ 模型、viewer.json | **本地磁盘** `{xjicloud.storage.root}` | `LocalFileStoreService` |
| 图片数据集、训练产出 model.ply | **OSS**（浏览器/一次性训练容器直传） | `OssStorageService` |
| 元数据（用户、项目、任务、Worker） | **H2（dev）/ PostgreSQL（prod）** | JPA 实体 |

**不要**在未规划的情况下把 PLY/SPZ 模型迁移到 OSS，会破坏 Spark/SuperSplat 现有下载/Range 逻辑。

### 3.2 三套 JWT 身份

| 角色 | claim `type` | Filter | 用途 |
|------|--------------|--------|------|
| 用户 | `user` | `JwtAuthenticationFilter` | 普通云平台 API |
| 管理员 | `admin` | `AdminJwtAuthenticationFilter` | `/api/v1/admin/**` |
| Worker | `worker` | `WorkerJwtAuthenticationFilter` | `/api/v1/worker/**`（register 除外） |

Worker 注册额外需要请求头：`X-Worker-Secret`，与 `xjicloud.worker.shared-secret` 一致。

用户 JWT 有效期 **7 天**。过期后前端清会话并回到登录页。最近项目按账号存在浏览器本地，登出不清空。

### 3.1 手机号注册（2026-10-21）

2026-10-26 Android 已接入相同手机号注册与资料门槛，另新增公开 POST `/api/v1/auth/fusion/init`、`/fusion/login`：服务端 GetFusionAuthToken → Android SDK 1.2.16 → VerifyWithFusionAuthToken，只有 PASS + 有效号码才按同一 users.phone 登录/建号，复用用户 JWT 与 userId，不自动绑定未验证的历史用户名。RAM key 共用 `xjicloud.sms`，方案/包名/MD5 配置在 `xjicloud.fusion-auth`，默认关闭。Redis 单次 challenge/token 摘要防重放与来源/全局限流。Android 先征得同意再初始化；不可用转图形码+短信，取消留在入口；登录后未补资料不能进业务，安全持久化及深链同时守卫。具体配置、测试签名、方案和仍需真机运营商验证的范围见 [ANDROID_FUSION_AUTH.md](./ANDROID_FUSION_AUTH.md)。融合创建账号未提供密码设置/找回能力，不能假称已具备 web2 密码登录。

web2 新注册改为「大陆手机号 → 图形验证码 → 阿里云短信验证码 → 设置密码 → 自动登录 → 完善昵称/邮箱/单位」。旧用户名/密码登录保留，不自动把旧用户名认定为已验证手机号。2026-10-26 auth/sms仅集成阿里云号码认证PNVS官方Java SDK：SendSmsVerifyCode以##code##请求阿里云生成6位码，CheckSmsVerifyCode必须返回Model.VerifyResult=PASS；发送/校验方案一致。Redis只保留手机号哈希、challenge、限流、5次尝试和核验互斥/单次消费状态，本地随机码/HMAC及普通SendSms接法已删除。默认短信关闭，生产统一配置在application-prod.yml的xjicloud.sms，向导支持填写；不再使用backend.env或SMS_CODE_SECRET。RAM需SendSmsVerifyCode和CheckSmsVerifyCode权限，详见PHONE_REGISTRATION_DEPLOYMENT.md。

新增 POST /api/v1/auth/registration-sms；POST /api/v1/auth/register 改为 phone/password/smsChallengeId/smsCode，不能使用旧用户名表单绕过。会话新增 profileRequired；GET/PUT /api/v1/account 仅 ROLE_USER 访问本人资料。新增手机号账号未完成资料前，JwtAuthenticationFilter 拒绝业务 API，旧账号不受影响。

users 增加可空唯一 phone、email、organization、profile_completed_at。生产 validate 模式须先执行 deploy/migrations/20261021_phone_registration.sql。验证码5分钟、5次错误、单次消费；手机号/IP/全局原子限流。密钥、签名、模板与真实短信验收见 [PHONE_REGISTRATION.md](./PHONE_REGISTRATION.md)，不可向前端注入或入库。

---

## 4. 训练流水线（图片 → 模型）

用户侧「数据上传」主流程：浏览器归档图片并直传 OSS；上传完成仅使数据集就绪，用户显式开始训练后才入队由 GPU 算力容器处理。维护细节见 [数据集与训练任务派发](DATASET_TRAINING_DISPATCH.md)。

**「归档打包」含义（重要）：**
- **不是** zip/tar 压缩包
- **是** 浏览器端逻辑归档：`dataset-archive.service.ts` 过滤 JPG/PNG/WebP → 按 `webkitRelativePath` 排序 → 4 位序列重命名（`0001.jpg`…）→ 生成 `manifest.json` → 逐文件 presigned PUT 到 OSS

前端归档器会筛选 JPG/PNG/WebP；目前真云训练路径仅有 JPG/JPEG 验证证据，不据此承诺 PNG/WebP 可用。其他格式仍是真云路径待确认项。

```
1. 用户选择文件夹（webkitdirectory，须先打开项目）
   → dataset-archive.service.ts 过滤 jpg/png/webp，重命名为 0001.jpg…
   → 生成 manifest.json（version/imageCount/files[]：archivedName、originalName、contentType、sizeBytes）

2. POST /api/v1/projects/{id}/datasets
   → 后端创建 Dataset(status=UPLOADING) 和资产记录，返回 datasetId 与 presigned PUT URL 列表

3. 浏览器直传 OSS（xhr-object-storage，XHR 进度）
   → projects/{projectId}/datasets/{datasetId}/images/{archivedName} + manifest.json

4. POST /api/v1/datasets/{datasetId}/complete
   → Dataset 变为 READY，不创建任务、不入队
   → 用户点击开始训练后 POST /api/v1/datasets/{datasetId}/training
   → 创建或复用同一 TrainingJob 记录，为本次执行生成新标识并设为 QUEUED，写入 Redis 待派发队列 xjicloud:jobs

5. 主 backend 的 TrainingDispatchScheduler 消费 Redis 并 POST eci-manager `/api/v1/eci/tasks`
   → 使用本次执行的 `provider`、稳定的 `clientRequestId`、`storage.mode=keys` 和所选服务商的训练默认配置
   → 两家云共用 `/opt/3dgs/docker/entrypoint.sh` + `shell` + base64 bootstrap，ECI Manager 按服务商创建、查询、取消和清理云资源
   → bootstrap 来源为 `eci-manager/scripts/3dgs-bootstrap.py`，backend classpath snapshot 位于 `services/backend/src/main/resources/3dgs-bootstrap.py`；源文件修改须同步 snapshot，并由测试验证字节一致
   → eci-manager 为输入/输出签发 URL，容器下载图片、运行训练并上传本次执行的产物；不回调 backend

6. backend 轮询已绑定的 ECI task，将 RUNNING 和终态投影到 TrainingJob/SSE
   → 用户 GET /api/v1/jobs/{id}/events 接收粗状态
   → COMPLETED 后 GET /api/v1/jobs/{id} 拿 presigned 下载 URL
```

**服务商与执行标识：** `TrainingJob.provider` 保存当前执行使用的 `ALIYUN` 或 `AUTODL`，用户训练接口使用管理端默认值，未保存配置时为 `AUTODL`。一个数据集最多有一个活跃执行；手动重试复用 `jobId`，但生成新的 `client_request_id`（数据库字段）、`clientRequestId`（8081 请求字段），任务详情以 `executionId` 返回同一个值。自动派发重试和恢复则继续使用当前服务商和同一个执行标识，不是新执行；取消或清理尚未确认时不能手动重试。

按 [AutoDL 私有云弹性部署 API 官方文档](https://private.autodl.com/docs/esd_api_doc/)，`image_uuid` 是镜像标识；创建响应的 `deployment_uuid` 和列表项的 `uuid` 是云部署资源标识，不是应用的 `executionId`。此处只记录文档契约，真实云端行为仍待验收。

**产物归属：** 新执行使用独立 OSS 前缀 `projects/{projectId}/datasets/{datasetId}/jobs/{jobId}/{executionId}/`。成功要求本次训练正常完成（写入完成标记）、非空模型已上传且对应云资源已确认清理；旧产物或仅上传了备用 PLY 都不算成功。后端用当前执行身份保护状态，旧派发结果不能覆盖新执行。

**训练默认配置：** backend 通过 Spring Boot 导入 classpath 的 `training-cloud-defaults.yml`（源码在 `services/backend/src/main/resources/`）。`TrainingCloudDefaultsReader` 分别校验 `training.clouds.aliyun`（实例规格、资源、可选镜像缓存和运行上限）与 `training.clouds.autodl`（镜像 UUID、调度资源范围和运行上限等）。阿里云训练镜像仍由 `xjicloud.eci-manager.training-image` 提供。AutoDL 模板未预置可用镜像和资源范围；所选云配置缺失或无效时，任务保持排队并报告原因，不跨云回退。配置和部署见 [Deploy.md §4.3](Deploy.md#43-训练云默认配置)。

AutoDL 的私有云 API 地址与 Token 目录由 8080 独立管理：地址保存到 8081 `runtime-config/autodl` 并热投影到后续 provider/测通调用；Token 保存在独立 `autodl_token` 表，选用时推送到 8081 当前 `AUTODL` 凭据。TrainingJob 不保存 Token 快照，后续调用始终读取当前 Token。管理员可通过只读 `task-defaults` 查看 8 个训练默认值字段的来源/状态/原因，并通过 `diagnostics` 查看 8081 可达性、连接来源、脱敏当前 Token、13 个默认值属性键和进程内最近一次已保存 Token 测通结果；响应不得包含完整 Token、密钥或原始云响应。

8081 的 `STARTING` / `QUEUED` 与实例启动阶段在 8080 保持业务 `QUEUED`，只有明确收到 `RUNNING` 才进入业务 `RUNNING`。任务详情与 SSE 同时带 `computeStatus`、`cloudStatus`、`computeStatusReason`、`cancellationPending`、`cleanupPending` 和 `updatedAt`。`cleanupPending` 只在该 attempt 可能已请求云端且 8081 尚未确认清理时为 true；旧记录及缺失 `cleanupConfirmed` 的响应均按未确认处理。活动 `QUEUED` / `RUNNING` 即使已确认清理仍继续轮询任务终态；FAILED/CANCELLED/COMPLETED 的云端任务则在清理确认前继续轮询，删除和重试也会等待确认。

ECI 派发失败或配置缺失时，backend 将 `dispatch_next_attempt_at` 持久化为 30 秒后的重试时间；恢复扫描和实际 claim 都受该时间约束。取消中的任务若 ECI task ID 尚未绑定，也会沿同一退避与恢复路径收敛。

新 attempt 发出 ECI 创建请求前，backend 先持久化 `dispatch_request_sent_at`。它与绑定的 `eci_task_id` 一起标识可能存在云资源的 attempt；单独的活动 claim 不代表请求已发出。升级迁移会把旧 `dispatch_claimed_at`（包括缺少 claim 时间的活动旧 claim）保守回填为请求证据；迁移后 `dispatch_claimed_at` 仅在 `dispatch_claim_active` 为 true 时用于判断 lease 是否过期。已知请求未发出的 claim 释放时清空该时间；请求结果不明时保留时间戳供兼容，但清理责任只由 `dispatch_request_sent_at` 表达。取消的本地意向先提交，再尝试从 Redis 队列移除，Redis 故障不会撤销意向。已有 `dispatch_request_sent_at` 的重试继续使用同一 `client_request_id` 解析创建结果。

调度责任留在主 backend：链路为用户上传 → Redis → 主 backend `TrainingDispatchScheduler` → eci-manager → 本次所选训练云。真云 OSS 预签名 URL 有效期须配置为至少 1440 分钟，以覆盖最长 21600 秒任务和余量。独立 3DGS 标准任务样例见 [`eci-manager/scripts/submit-3dgs-standard.sh`](../eci-manager/scripts/submit-3dgs-standard.sh)，不改变上述应用派发链路。

**与 PLY/SPZ 模型上传的区别：** 图片数据集走 OSS + 训练队列；PLY/SPZ 走 `/projects/{id}/models/upload` 存本地盘，供查看器加载，**不是**训练输入。

删除数据集和项目会先清理其 OSS 前缀中已存在的对象，再删除数据库记录；云端清理失败时记录保留，可重试。排队、运行或取消/清理尚未收敛时拒绝删除。取消上传先中止 PUT；在途预签名 PUT 仍可能在清理后写入，接受偶发残留。上传可以在当前页面会话内暂停与继续，当前文件结束后停止，继续时从下一文件开始；页面离开或项目切换只中止 PUT 并保留 UPLOADING 记录。AutoDL 真实训练、产物下载、资源清理的端到端路径仍需单独验收；不得删除本机 H2 或云端对象来执行本阶段验证。

**Job 状态枚举：** `PENDING | UPLOADING | QUEUED | RUNNING | COMPLETED | FAILED | CANCELLED`

---

## 5. 后端包结构（`com.xjicloud.*`）

| 包 | 职责 |
|----|------|
| `auth/` | 用户注册登录、JWT |
| `project/` | 工程项目 CRUD |
| `model/` | PLY/SPZ 本地上传下载、viewer-config、export |
| `job/` | 训练任务、数据集 API、`TrainingJobService` |
| `worker/` | legacy Worker 注册/心跳；旧队列领取与进度/完成/失败回调已停用 |
| `admin/` | 管理员账户、Admin API |
| `oss/` | S3 兼容存储、presigned URL、DB 热更新配置 |
| `queue/` | Redis 列表队列 |
| `sse/` | `JobProgressSseService`（SseEmitter） |
| `config/` | Security、Redis、各 Properties |

**入口：** `services/backend/src/main/java/com/xjicloud/XjiCloudApplication.java`（`@EnableScheduling`）

**配置：** `services/backend/src/main/resources/application.yml`  
关键前缀：`xjicloud.jwt` / `storage` / `oss` / `worker` / `eci-manager` / `admin` / `cors`

**OSS 运行时配置：** 默认读 yml，管理员可通过 Admin API 写入 `system_config` 表并 `reloadClients()`。`endpoint` 保持公网兼容语义，另有 `eciEndpoint`、`autodlEndpoint`；三者共享 Bucket、Region 和当前 OSS Access Credential，专用地址为空时回退公网。

---

## 6. REST API 速查

前缀 `/api/v1`。统一响应：`{ success, message, data }`。

### 6.1 用户（Bearer 用户 JWT）

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/auth/register`, `/auth/login` | 公开 |
| GET/POST | `/projects` | 项目 |
| GET | `/projects/{id}/models` | 模型列表 |
| POST | `/projects/{id}/models/upload` | multipart PLY/SPZ → 本地盘（兼容旧客户端） |
| POST | `/projects/{id}/models/upload-sessions` | 创建分片上传会话 |
| GET | `/models/upload-sessions/{sessionId}` | 查询已收字节（续传） |
| PUT | `/models/upload-sessions/{sessionId}/chunks` | `Content-Range` 原始分片写入本地盘；已写入范围重放会读完请求体后直接返回，避免连接被重置 |
| POST | `/models/upload-sessions/{sessionId}/complete` | 收齐后入库为 ModelAsset；可重复调用（幂等） |
| DELETE | `/models/upload-sessions/{sessionId}` | 取消未完成上传 |
| DELETE | `/models/{id}` | 删除模型记录、viewer 配置与磁盘目录 |
| POST | `/models/{id}/download-token` | SuperSplat 短期下载 token |
| GET | `/models/{id}/download` | 下载（Bearer 或 `?access_token=`，支持 Range） |
| GET/PUT | `/models/{id}/viewer-config` | 查看器 JSON v2 |
| POST | `/models/{id}/export` | SuperSplat 覆盖当前模型：清空该模型旧 `exports/` 与 `model_versions`，把 live 拷到唯一历史 `exports/{versionId}.ply\|spz`，再流式覆盖 live，`ModelAsset.version + 1`。每模型只保留 **现有 + 1 条历史**。不要把整文件读进堆。另存为新模型走分片上传，不走本接口。 |
| GET | `/models/{id}/versions` | 现有（id=`current`）+ 至多 1 条历史（id 为 UUID）。整数 `version` 仅内部修订号，产品文案不用 v1/v2。 |
| GET | `/models/{id}/versions/{versionId}/file` | 下载该模型唯一历史快照（需用户 JWT；versionId 必须属于该模型） |
| POST | `/models/{id}/versions/restore` | body `{ versionId }`：把快照暂存后剪枝历史，将当前 live 归档为唯一历史，再把快照拷回 live 并 bump version |
| POST | `/projects/{id}/datasets` | 创建上传中数据集并返回 presigned URLs |
| GET | `/projects/{id}/datasets` | 数据集列表与可选训练任务摘要 |
| POST | `/datasets/{datasetId}/complete` | 确认上传完成，不入队 |
| POST | `/datasets/{datasetId}/training` | 显式开始或重新训练；使用管理端默认供应商（初始为 `AUTODL`），旧客户端传入的 provider 不生效；复用任务记录但开启新执行 |
| DELETE | `/datasets/{datasetId}` | 先清理 OSS 前缀，再删除数据集及关联记录 |
| GET | `/jobs/{id}` | 任务详情含当前 `provider` 与 `executionId` |
| GET | `/jobs/{id}/events` | **SSE** 进度（需 Authorization，前端用 fetch 流式读） |

**数据库前提：** 数据集解耦版本要求目标库预先具备完整目标 schema，包括 `datasets`、`dataset_assets.dataset_id` 和唯一的 `training_jobs.dataset_id` 等全部业务表、字段与约束；本规格不提供旧数据迁移。旧库不能只运行下面的历史迁移后就直接升级。`application.yml` 中 prod 默认 `ddl-auto: validate` 只校验、不建表或补列；`deploy/config/application-prod.yml.example` 显式设置 `update`，实际生效策略可能被外部配置覆盖，且 `update` 不保证完成旧数据迁移。不得擅自删除或重建现有数据库。

以下 `model_versions` 为历史表结构示例，不能替代完整目标 schema：

```sql
CREATE TABLE model_versions (
  id UUID PRIMARY KEY,
  model_id UUID NOT NULL,
  version INTEGER NOT NULL,
  file_name VARCHAR(512) NOT NULL,
  size_bytes BIGINT NOT NULL,
  storage_path VARCHAR(1024) NOT NULL,
  created_at TIMESTAMP NOT NULL,
  CONSTRAINT uk_model_versions_model_version UNIQUE (model_id, version)
);
```

本地 H2 启动时，Hibernate 为 `eci_cleanup_confirmed` 添加 `DEFAULT FALSE`，backend 在派发和任务服务初始化期间以事务执行旧 claim 证据回填，并在既有 `system_config` 表写入一次性标记，重启不会把新 claim 误认成旧数据。以下云端状态字段 SQL 仅为历史迁移，不包含数据集解耦 schema，也不能单独用于旧库升级。若实际生效策略为 `ddl-auto: validate`，Hibernate 不会自动补列：

```bash
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f services/backend/db/migration/V20261019_01__training_cloud_status_fields.sql
```

该迁移为请求发出时间、实例/云端状态、状态原因和清理确认添加字段，并将旧 claim 时间回填为 `dispatch_request_sent_at`；无 claim 时间的活动旧 claim 使用任务创建时间作为保守证据。历史记录的 `eci_cleanup_confirmed` 默认 `false`；旧 claim 或绑定旧 ECI task 的任务因此必须在新接口返回清理证据后，才能删除或重试。H2 使用相同回填规则，并由启动初始化自动执行一次。

生产新增云访问密钥标签字段时，`ddl-auto: validate` 不会自动升级已有表。部署包含标签能力的 backend 前，先执行迁移；该列保持可空以兼容历史行，历史 `null` 标签继续由 API 规范化为 `""`：

```bash
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f services/backend/db/migration/V20261022_01__cloud_access_key_label.sql
```

训练服务商字段的 PostgreSQL 升级步骤见 [Deploy.md §4.2.1](Deploy.md#421-postgresql-训练服务商迁移)，不要将该增量迁移当作完整 schema。

生产启用 AutoDL Token 目录前，先创建独立 Token 表；该迁移不修改 `training_jobs`：

```bash
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f services/backend/db/migration/V20261130_01__autodl_token.sql
```

### 6.2 Worker（Bearer worker JWT + 注册时 X-Worker-Secret）

| 方法 | 路径 |
|------|------|
| POST | `/worker/register` |
| POST | `/worker/heartbeat` |
| GET | `/worker/jobs/next` | legacy 路由已停用消费，返回空任务 |
| POST | `/worker/jobs/{id}/progress` | legacy 回调已停用，返回 410 |
| POST | `/worker/jobs/{id}/complete` | legacy 回调已停用，返回 410 |
| POST | `/worker/jobs/{id}/fail` | legacy 回调已停用，返回 410 |

### 6.3 Admin（Bearer admin JWT）

| 方法 | 路径 |
|------|------|
| POST | `/admin/auth/login` | 公开 |
| POST | `/admin/config-backup/export`、`/preview`、`/restore` 密码加密备份、脱敏差异、凭一次性预览票据合并运行配置。启动项见 Deploy.md |
| GET | `/admin/dashboard` |
| GET/PUT | `/admin/oss` |
| GET/PUT | `/admin/training-settings`（供应商开关、默认路由与训练配置；PUT 带 revision 防止覆盖并发修改） |
| POST | `/admin/oss/test` |
| GET/POST | `/admin/eci/access-keys`（阿里云 ECI 独立凭据边界；仅返回脱敏值） |
| PUT/DELETE | `/admin/eci/access-keys/{id}`（仅改名；当前凭据不可删除） |
| POST | `/admin/eci/access-keys/{id}/select`、`/admin/eci/access-keys/{id}/test`（选用并热更新 8081；测已保存凭据） |
| GET/PUT | `/admin/autodl/connection`（读取/保存 8081 当前 AutoDL API 地址并立即生效） |
| GET/POST | `/admin/autodl/tokens`（独立 Token 列表；列表仅返回脱敏值） |
| PUT/DELETE | `/admin/autodl/tokens/{id}`（仅改名；当前 Token 不可删除） |
| POST | `/admin/autodl/tokens/{id}/select`、`/admin/autodl/tokens/{id}/test`（选用并热更新 8081；测已保存 Token） |
| GET | `/admin/autodl/task-defaults`（只读展示 AutoDL 镜像与资源默认值、状态和来源） |
| GET | `/admin/autodl/diagnostics`（8081 可达性、连接、脱敏 Token、默认值属性键和最近测通结果） |
| GET/POST | `/admin/cloud-access-keys`（GET 必传 `resource=ECI_OPENAPI|OSS`；POST 用 `resources` 绑定一个或多个资源，并可带独立 `label`） |
| GET/PUT/DELETE | `/admin/cloud-access-keys/{id}`（PUT 可更新 `label`） |
| POST | `/admin/cloud-access-keys/{id}/select`（body 指定单个 `resource`）、`/admin/cloud-access-keys/{id}/test` |
| POST | `/admin/cloud-access-keys/test` |
| GET/PUT/DELETE | `/admin/cloud-resource-config`（GET 读网络、OSS、高级及 AutoDL 只读视图；PUT/DELETE `/{section}`，section 仅 `network|oss|advanced`，PUT body 为配置键到文本值的 Map；AutoDL 写入走独立 connection API） |
| GET | `/admin/workers` |
| POST | `/admin/workers/{id}/offline` |
| GET | `/admin/jobs` |
| POST | `/admin/jobs/{id}/retry`, `/cancel` |
| GET | `/admin/stats` |

云访问密钥 `label` 可重复，创建和更新时会去除首尾空白，最长 128 个字符。创建时省略或传 `null` 会保存为空字符串；更新时省略或传 `null` 保留原值，传空串或纯空白会清空。旧记录的 `null` 标签在响应中返回 `""`。标签操作不调用 8081，也不改变当前选用项；目录名称仍保持唯一。列表与详情仅返回脱敏 AK 提示和 Secret 配置状态，不返回 AK/SK 明文。

云资源配置由 8081 负责默认值、校验和持久化，8080 只做管理员鉴权、转发和错误格式转换，配置不落 8080 存储；字段级错误沿用统一 `{success,message}` 响应。

**默认管理员：** `admin` / `admin123`（`AdminDataInitializer` 首次启动创建，生产必改）

---

## 7. 当前用户前端（`apps/web2/`）

**这是当前 Web 用户产品面。** Android 客户端另见 `apps/android`；Web 完整架构知识库：[WEB2_FRONTEND.md](./WEB2_FRONTEND.md)。包说明：[apps/web2/README.md](../apps/web2/README.md)。Agent 硬规则：[apps/web2/AGENTS.md](../apps/web2/AGENTS.md)。

- 包名 `@xjicloud/web2`，端口 **5176**，`/api` 代理到 8080
- 在旧版 `apps/web` 的产品能力之上，用前端 DDD 重构：`features/{bc}/{domain,application,infrastructure,presentation}` + `app/create-container.ts` 组合根
- BC：identity、project、dataset-training、model-asset、viewer、editor
- **UI 主题：** 浅色产品壳（`--surface #f5f6f8`，强调色 `--accent #3d6b8a`，`system-ui`）+ 暗色 3D 画布。不是旧版 Twilight Amber 暗色壳。
- `/app/layer` 为 Native3DGS WebGPU 只读查看；独立 Vue demo 位于 `apps/web2/demo/native3dgs`（`:5186`），与云页复用同一组件。固定 SDK `0.2.2-preview.4` 要求 Node 24.14+，支持有界 SPZ v4 解码，资产按 manifest 校验后部署；`/app/supersplat` 允许无云端模型进入并打开本地文件；`/app/settings` 管理 OPFS 模型缓存
- `GET /models/{id}/download` 的字节由 web2 `model-asset` 仓储经 OPFS 按 modelId + 修订（`updatedAt`+`sizeBytes`）缓存，查看器与高级编辑共用；覆盖导出/恢复会使该模型缓存失效
- 测试：`pnpm test:web2`；构建：`pnpm build` / `pnpm build:web2`；开发：`pnpm dev`（指向 web2）
- 查看器只负责本机/工程模型浏览、取消/关闭、固定/自由、适配/重置/Y 翻转、缩放/PNG 截图；不提供上传/删除/编辑。云模型仍由已有鉴权仓储下载为 File 并缓存，下载支持可选 AbortSignal。不使用 SDK 裸 URL 绕过用户 JWT；PLY/SPZ 不迁 OSS。
- SDK 需要 HTTPS/localhost 与 WebGPU；整套 Worker/mjs/wasm/threaded/manifest/licenses 同版本部署。云壳不新增 COOP/COEP，auto 可回退单线程；旧默认视角因缺坐标元数据采用自动取景并提示，不覆盖配置。完整说明见 web2 README。

## 7.1 已弃用：旧用户前端（`apps/web/`）

包名 `@xjicloud/web`，端口 **5174**。Pinia + `src/api` 直连。仅作对照与历史构建：`pnpm dev:web-legacy` / `pnpm build:web-legacy`。

**不要**在此包开发新功能，除非任务明确要求改旧版。渲染库仍通过 `@xjicloud/spark`。

## 8. 管理面板（`apps/admin/`）

- `base: /admin/`，端口 5175，包名 `@xjicloud/admin`
- 共用 `@xjicloud/shared`；构建：`pnpm build:admin`

## 9. Legacy GPU Worker 源码（`services/gpu-worker/`）

该目录仅保留旧 Redis Worker 源码供兼容参考，不是 ECI 训练镜像的构建上下文。活动 Compose、Kustomize、构建/导入脚本和本地部署脚本均不构建或启动它；`deploy/k8s/gpu-worker/deployment.yaml` 是未被活动资源引用的历史清单。旧 Worker API 路由仍保留，行为见 §6.2。

## 10. 本地开发

```bash
pnpm install

cd services/backend && mvn spring-boot:run

pnpm dev
pnpm dev:admin
pnpm dev:web-legacy
```

部署见 [Deploy.md](Deploy.md)；本地 Compose 不启动训练 Worker。

## 11. 已知限制

1. SuperSplat：使用 `vendors/supersplat` 预编译资源；web2（及旧版 web）`predev`/`prebuild` 自动复制到各自 `public/supersplat`
2. OSS CORS / 用户 PC 网段防火墙（Deploy.md §5.1.5）
3. SSE 需 Nginx `proxy_buffering off`
4. 旧 Worker API 保留兼容语义；活动训练路径通过 ECI Manager 使用所选云的 3DGS 镜像
5. 真云训练格式目前仅有 JPG/JPEG 验证证据；PNG/WebP 尚待确认

## 12. Agent 约定

完整规则与检查清单：[TEAM_ENGINEERING.md](./TEAM_ENGINEERING.md)。摘要：

- 开场读 TEAM_ENGINEERING + 本文；只改任务点名的板块。结束必须实跑验证，并对本次 diff 做 Code Review（回复含 `## 验证` 与 `## Code Review`）
- 不改 `packages/spark/`、`rust/`（除非任务要求）
- **用户前端只改 `apps/web2`**（先读 `apps/web2/AGENTS.md`）。不要改已弃用的 `apps/web`，除非任务点名旧版。管理端改 `apps/admin`；后端改 `services/backend`
- 关键配置：`services/backend/src/main/resources/application.yml`、`pnpm-workspace.yaml`、`apps/*/vite.config.ts`

## 13. 实体与 Redis

JPA：`users`, `projects`, `model_assets`, `viewer_configs`, `training_jobs`, `dataset_assets`, `worker_nodes`, `admin_users`, `system_config`, `cloud_access_key`, `autodl_token`

Redis 列表：`xjicloud:jobs`

OSS：`projects/{projectId}/datasets/{datasetId}/images/`、`projects/{projectId}/datasets/{datasetId}/jobs/{jobId}/model.ply`

---

*重大架构变更后请同步更新本文与根 README。工程规则变更同步 [TEAM_ENGINEERING.md](./TEAM_ENGINEERING.md)。*
