# XJICloud 云资源设计与调用手册

训练配置由管理端 `/api/v1/admin/training-settings` 维护，未保存时使用部署配置。用户显式选择已启用的供应商；未指定时使用管理员设置的默认项，不按库存、价格自动选择，也不自动跨供应商故障转移。关闭供应商仅阻止新提交和新一轮重试，已排队或运行的执行继续处理；停用供应商的配置保持不变或更新为有效配置，以便尚未派发的排队任务继续执行；原本未配置的停用供应商可保持未配置。管理端重试保留原供应商。训练配置页可测试当前保存的凭据，凭据只读测试不能证明 GPU 库存、拉取镜像或端到端训练可用。

每次派发在网络请求前持久化完整请求快照；超时重试使用相同快照和 clientRequestId。升级前发出但尚未绑定云任务、且缺少快照的旧执行通过 clientRequestId 只读查找已有任务，绑定后正常轮询和取消；查询不到不能证明资源不存在，仍需人工核对。升级 PostgreSQL 时先执行 `services/backend/db/migration/V20261210_01__training_dispatch_request_snapshot.sql`；生产 `ddl-auto=validate` 不会自动新增字段，并需同时升级 eci-manager 才能使用按请求标识查询。

> 本文是云资源职责、生命周期和重要决策的总览；精确字段、配置键及完整操作步骤以各模块 API/配置和操作文档为准。最后核对：2026-11-26。

## 1. 范围与验收边界

XJICloud 目前有两类云资源用途：

- **3DGS 训练执行资源**：数据集训练可选择阿里云 ECI 或 AutoDL 私有云弹性部署。每次执行有独立 execution/attempt 身份，训练产物回到既有 OSS 数据流。
- **eci-manager 通用 ECI 资源管理**：通过任务 API 运行容器并自动收尾，或通过实例 API 创建供运维调试的独立 ECI 实例。

AutoDL 实现已经进入代码和本地自动化测试，但目标私有云的部署列表字段与分页语义、真实连通性、训练产物和清理仍未真云验收。不得把官方接口示例、本地 mock/隔离测试或代码审查描述成真云证据。任何会计费的云操作都须单独获得明确授权。

## 2. 架构与职责

```text
apps/web2 ──用户 JWT──> services/backend ──X-Api-Key──> eci-manager
                              │                              ├─ Aliyun ECI OpenAPI
                              │                              └─ AutoDL 私有云部署 API
                              └─ OSS / Redis / 数据库
```

- **apps/web2**：提供数据集与训练用户流程，用户选择本次训练云服务；不直接持有云凭据或调用云 API。
- **services/backend**：用户身份与数据集所有权、任务记录、队列/恢复、provider 选择、状态投影、取消意图与结果交付的权威层。训练执行的云端编排委托 eci-manager。
- **eci-manager**：独立 Java 服务，管理本地持久化的云任务/实例状态，适配 Aliyun ECI 与 AutoDL；运行时调用使用服务间 `X-Api-Key`。云凭据由其运行时凭据管理能力保存和热切换。
- **对象存储**：输入图像与输出模型沿用现有 OSS。训练容器通过短期签名地址读写，不注入长期 OSS AK/SK。

用户 API 的前缀为 `/api/v1`，服务端响应统一 `{ success, message, data }`；eci-manager API 前缀为 `/api/v1/eci`，响应也使用相同响应壳。真实主机、token、Api-Key 和私有云地址只配置在受控运行环境，禁止写入本文档或仓库示例。

## 3. 数据集训练路径

1. 用户上传数据集到项目对应的 OSS 前缀并完成数据集确认；完成上传本身不启动训练。
2. 用户调用 `POST /api/v1/datasets/{datasetId}/training`，请求可指定 `provider`：`ALIYUN` 或 `AUTODL`；省略时沿用 `ALIYUN`。
3. backend 对数据集和任务加锁，保证每个数据集最多一个活动执行；合规终态任务可复用任务记录开启新 attempt。每次执行保留 provider、attempt 和稳定请求关联标识，避免恢复时重复创建云任务。
4. backend 调度器组装 provider 专属参数并通过 eci-manager 创建任务。输入与输出以 OSS key 交给 eci-manager，由它签发短期 URL 并注入容器运行环境。
5. backend 轮询云任务并映射到产品任务状态；用户通过 `GET /api/v1/jobs/{jobId}` 或 SSE `GET /api/v1/jobs/{jobId}/events` 观察。SSE 是增量通知，REST 快照用于恢复和校正。
6. 成功必须来自本次执行的有效、非空产物，训练命令失败不得因遗留模型被判成功；成功状态还要求云资源清理已确认。取消表示用户意图，不代表资源已释放；状态中的取消/清理待收敛字段应继续观察。

ECI 创建首次明确返回 `OperationDenied.NoStock` 时，任务失败并显示库存不足提示，任务实例继续进入清理确认；管理员可在清理确认后调整可用区或训练规格并重试。若此前创建结果未知，即使后续返回库存不足，也继续使用原 client token 对账，不能仅凭本次拒绝认定云资源不存在。管理端的网络配置影响之后提交的任务；已提交任务使用其网络快照。管理端 ECI 默认镜像不是 backend 指定的训练镜像，训练镜像和训练资源默认值仍由 backend 配置维护。

主要用户调用（需用户 Bearer JWT）：

```http
POST /api/v1/datasets/{datasetId}/training
Authorization: Bearer <USER_JWT>
Content-Type: application/json

{"provider":"AUTODL"}
```

```http
GET /api/v1/jobs/{jobId}
Authorization: Bearer <USER_JWT>
```

```http
POST /api/v1/jobs/{jobId}/cancel
Authorization: Bearer <USER_JWT>
```

省略 body 或 provider 即使用默认 provider。训练失败/终止后，重新请求训练会再次选择 provider；数据集本身保留。数据集上传、OSS 前缀、状态映射和恢复细节见 [数据集训练派发说明](./DATASET_TRAINING_DISPATCH.md) 与 [AGENT_CONTEXT §4、§6](./AGENT_CONTEXT.md)。

## 4. eci-manager 能力与服务间 API

Base URL 默认 `http://127.0.0.1:8081`（部署时按环境配置），HTTP API 使用 `X-Api-Key: <ECI_API_KEY>`。健康检查 `/actuator/health` 不需该 key。完整请求/响应字段以 [eci-manager API 文档](../eci-manager/docs/API文档.md) 为准。

### 4.1 任务型容器（业务主路径）

| 方法 | 路径 | 用途 |
|---|---|---|
| `POST` | `/api/v1/eci/tasks` | 创建异步任务；内部 `provider` 默认 `ALIYUN`，训练接入时可传 `AUTODL` 与对应 AutoDL 参数 |
| `GET` | `/api/v1/eci/tasks` | 查询任务列表 |
| `GET` | `/api/v1/eci/tasks/{id}` | 查询任务状态与结果 |
| `GET` | `/api/v1/eci/tasks/{id}/logs` | 查询日志尾部 |
| `POST` | `/api/v1/eci/tasks/{id}/cancel` | 请求取消并清理关联资源 |

任务和实例是不同资源：任务由 watcher 管理生命周期；终态成功/失败、超时或取消后自动清理云实例。Aliyun ECI 任务还支持 `storage` 模式，由 eci-manager 基于 OSS key 签发短期读写地址；AutoDL 使用其弹性部署适配参数。两者共享训练业务目的，但不是同一套云端请求字段。

服务间示意调用（省略各 provider 的详细 body）：

```bash
curl -X POST "$ECI_MANAGER_URL/api/v1/eci/tasks" \
  -H "X-Api-Key: $ECI_API_KEY" \
  -H 'Content-Type: application/json' \
  -d '{"provider":"AUTODL","clientRequestId":"<stable-attempt-id>"}'
```

实际训练 body 由 backend 的 `EciManagerTaskRequest` 和 `TrainingDispatchService` 生成；不要用此最小示例直接提交任务。

### 4.2 手动 ECI 实例（运维/调试）

| 方法 | 路径 | 用途 |
|---|---|---|
| `POST` | `/api/v1/eci/instances` | 创建无关联任务的实例 |
| `GET` | `/api/v1/eci/instances` | 列表 |
| `GET` | `/api/v1/eci/instances/{id}` | 详情 |
| `POST` | `/api/v1/eci/instances/{id}/refresh` | 刷新云侧状态 |
| `DELETE` | `/api/v1/eci/instances/{id}` | 删除实例 |

手动实例不属于训练任务，不会由训练生命周期自动删除，调用者必须显式删除并核实云端无残留。

### 4.3 凭据与运行时配置

| 方法 | 路径 | 用途 |
|---|---|---|
| `GET` | `/api/v1/eci/runtime-credentials` | 读取当前凭据配置状态与脱敏提示，不返回 Secret |
| `PUT` | `/api/v1/eci/runtime-credentials` | 设置/切换对应云服务凭据 |
| `POST` | `/api/v1/eci/runtime-credentials/test` | 只读测通凭据 |
| `GET` | `/api/v1/eci/runtime-config` | 查询云资源运行配置 |
| `PUT` | `/api/v1/eci/runtime-config/network`、`/oss`、`/advanced`、`/autodl` | 更新运行配置；`/autodl` 保存后立即用于后续 provider/测通 |
| `DELETE` | `/api/v1/eci/runtime-config/network`、`/oss`、`/advanced`、`/autodl` | 清除对应运行配置 |

生产运行时凭据 API 仅应由受信任管理端/运维调用，不能暴露给普通用户。请求字段、`resource` 枚举、加密存储及轮换限制见 [云访问密钥管理说明](../eci-manager/docs/云访问密钥管理说明.md) 和 API 文档 §5。Aliyun 成对 AK 使用 `STATIC_AK`；AutoDL 使用其 Token。`.env` 仅作为启动初始化种子，不应作为运行时唯一密钥管理手段。

OSS 运行配置包含公网、ECI 内网和 AutoDL 三个 endpoint，共享同一 Bucket、Region 与当前 OSS Access Credential。ECI/AutoDL 专用地址为空时按 provider 回退公网；管理端连接测试只验证公网路径，不代表容器内网可达。
8080 为管理端提供独立 AutoDL 边界：`GET/PUT /api/v1/admin/autodl/connection` 管理 8081 运行时地址；`GET/POST /api/v1/admin/autodl/tokens` 管理独立 Token 目录；`PUT/DELETE /api/v1/admin/autodl/tokens/{id}` 改名或删除非当前项；`POST .../{id}/select` 和 `.../{id}/test` 分别热更新当前 Token、测通已保存 Token。完整 Token 只写入 8080 独立表和 8081 当前凭据，列表只返回脱敏值；TrainingJob 不保存 Token 快照。

## 5. 重要设计决策

1. **Dataset 与 execution 分离**：数据集是可复用输入；每次训练是独立 attempt。重试可切换 provider，避免旧执行状态或旧产物污染新结果。
2. **Aliyun 保持默认**：兼容已有训练入口；AutoDL 必须显式选择，避免升级后无意改变既有资源路径。
3. **共用业务流程、隔离 provider 请求**：队列、输入准备、进度展示、产物交付和取消语义共用；云 API 参数、凭据和部署生命周期由 provider adapter 负责。
4. **服务端持有云默认值**：镜像、GPU/CPU/内存/运行时等训练资源默认值来自 backend 本地 YAML 配置读取器，不由浏览器任意指定。修改配置应对照当前 `application.yml` 绑定类和部署配置，不在本文复制一份可漂移的完整默认数值。
5. **以持久化状态驱动恢复**：创建请求可能已发出但响应未知时，使用稳定请求 ID 和状态对账收敛；取消、云端终止、产物存在和资源释放是不同事实，不把单个 UI 状态当成云端事实。
6. **成功证据绑定本次执行**：必须确认训练命令成功、本次执行产物有效且非空，并完成资源清理；历史文件不能作为本次成功证据。
7. **手动实例与任务资源分开**：前者供运维调试且人工回收，后者归任务生命周期 watcher 管理。
8. **Mock 与真云证据分开**：自动化测试默认隔离/Mock；真云运行有费用，必须明确授权、使用专用测试数据并在结束后确认无残留。

## 6. 配置、部署与操作边界

- backend 的 provider 默认资源配置见 `services/backend/src/main/resources/application.yml` 及 `TrainingCloudDefaults` 配置绑定；AutoDL Token 目录由 8080 管理，选用后热更新到 eci-manager 当前凭据。
- eci-manager 的监听、Mock、HTTP Api-Key、Aliyun 配置和初始凭据方式见 `eci-manager/src/main/resources/application.yml`、[设计与使用说明](../eci-manager/docs/设计与使用说明.md) 与 [密钥管理说明](../eci-manager/docs/云访问密钥管理说明.md)。
- 数据集训练 schema 变更的生产前置 migration：`services/backend/db/migration/V20261124_01__training_provider.sql`；AutoDL Token 表迁移为 `services/backend/db/migration/V20261130_01__autodl_token.sql`。部署人员必须按 [Deploy.md](./Deploy.md) 的数据库流程执行；不要假定 `ddl-auto` 会替代迁移。
- 真云操作前应先完成凭据配置与只读测通，再由授权人员确认目标环境、资源规格、费用上限、清理责任与回滚办法。本文不授权执行这些操作。
- 当前未核实 AutoDL 目标私有云部署列表是否总含部署名及分页字段语义。该假设确认前，不应把本地对账测试等同于对目标云的可靠性证明。

## 7. 权威参考

- 本文：跨模块云资源职责、生命周期和决策总览。
- [eci-manager API 文档](../eci-manager/docs/API文档.md)：HTTP 契约与请求字段。
- [eci-manager 设计与使用说明](../eci-manager/docs/设计与使用说明.md)：架构、状态机、配置、实例与任务运维。
- [eci-manager 3DGS 使用说明](../eci-manager/docs/3dgs-ECI使用说明.md)：命令行训练操作与验收。
- [数据集训练派发说明](./DATASET_TRAINING_DISPATCH.md)：backend 数据集、OSS、队列、训练取消与恢复。
- [AutoDL 弹性部署设计记录](./agent-wiki/eci-autodl/autodl-elastic-deployment.md)：需求依据、阶段记录和未验收事项；其中历史基线只适用于所标 commit，不覆盖后续实现状态。
