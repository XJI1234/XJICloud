# 训练任务 ECI 云状态同步 Implementation Plan

**Goal:** Android 训练任务面板同步展示 ECI 云生命周期状态，取消、删除、观察与清理提示规则对齐 web2；业务终态不再提前结束尚未完成的云资源清理观察。

**Architecture:** 沿用 Dataset-training 的 Domain / Application / Infrastructure / Presentation 四层。字段转换留在 mapper，业务判断留在纯 Dart policy，SSE 与 GET 的生命周期留在现有共享 watcher；面板仅消费领域对象与策略。唯一组合根、已有 Result 与会话代际机制不变。

**Tech Stack:** 沿用项目 Flutter/Dart、Flutter SDK controller、Dio、现有 l10n 和 flutter_test；不新增依赖，不升级 lockfile。运行环境为当前 WSL2 Ubuntu 24.04；历史 Windows 环境记录仅作参考，版本以本轮实际检测与构建证据为准。

**Spec:** [架构](../docs/ARCHITECTURE.md)、[API 复用](../docs/API_REUSE.md)、[原计划](2026-10-19-flutter-mobile.md)。日期：2026-11-11（Asia/Shanghai）。

**实施状态（2026-11-12 收口）：** 本文契约已实现并完成审查闭环——t3 实现、t5 审查（needs_revision：R1 High / R2 Medium / R3 Low）、t7 修复、t8 复审 verdict=pass（另记非阻断 Medium R4）。三条门禁证据见 [独立验证记录](../docs/verification/training-cloud-status-2026-11-11.md)（t4 时点 264 项测试 / APK `902f727d…`，t7 复验 269 项 / APK `c21d143a…`）。下文勾选表示代码/测试/文档已落地，不代表设备或真云验收；仍未做设备/真云 E2E、Phone/Pad 云状态单测，未创建 commit（等待用户确认）。实施结果与未覆盖项见 §9。

## Global Constraints

- 本计划实施仅修改 `apps/android` 下的实现、测试和对应文档。本次方案交付只创建本文，不执行实现或环境安装。
- 不改 backend、ECI Manager（8081）、web2、admin、旧 web、Spark、Rust；这些源码只用于核对既有契约。不新增 API、用户 retry、后台服务、推送或数据库迁移。
- 不加第三方依赖，不改 pubspec、Gradle、权限或配置文件结构；使用现有官方 Flutter / Android CLI。环境缺项单独记录，不能通过更改业务契约或跳过检查绕过。
- 本功能不要求创建付费 ECI/GPU 任务。受控 fixture 与设备 UI 测试不得宣称真云训练、云清理已经验证。
- 以下 Android 文件路径相对 `apps/android`；标记 Create 的路径是计划新增，不是当前已有文件。每个任务都以可审查的小改动完成；新增函数按本仓库规则写简短职责注释。

## 1. 当前差异与来源

| 来源（只读） | 已核对事实 | 实施约束 |
|---|---|---|
| [JobResponse.java](../../../services/backend/src/main/java/com/xjicloud/job/dto/JobResponse.java) | 三个可空 String、两个 primitive boolean；另有 Instant updatedAt | REST 不扩接口，只补映射 |
| [JobProgressSseService.java](../../../services/backend/src/main/java/com/xjicloud/sse/JobProgressSseService.java) | progress 事件带同名五字段及 updatedAt；无下载链接和详细错误；短 publish 重载传 null / false | SSE 不能替代终态完整 GET |
| [web2 policy](../../web2/src/features/dataset-training/domain/services/job-policy.service.ts) 与 [cleanup 测试](../../web2/src/features/dataset-training/domain/services/job-policy.cleanup.spec.ts) | 活动且未取消中可取消；终态无 pending 才能删除；pending 影响观察与提示 | 精确定义见 §3 |
| [web2 面板](../../web2/src/features/dataset-training/presentation/TrainingJobPanel.vue) | 算力状态分类、取消请求标签、取消中与清理提示、状态原因；无 mutation 时按钮禁用 | Android 保持原生按钮布局，能力可用性一致，见 §5 |
| [Android policy](../lib/features/dataset_training/domain/job_policy.dart) | 旧 canCancel 只排除 COMPLETED/CANCELLED，因此错误允许 FAILED | 改为接收完整 TrainingJob，全部调用点同步 |
| [Android watcher](../lib/features/dataset_training/application/watch_job.dart) | COMPLETED/FAILED 完整 GET 后立即 finished；CANCELLED 关闭 SSE、持续 15 秒校正 | 终态停止必须再检查两个 pending |
| [API 复用说明](../docs/API_REUSE.md) §3 与 [架构](../docs/ARCHITECTURE.md) §5 | 尚列旧 payload 和 CANCELLED 持续校正规则 | 实现落地时同步到本文契约，不把旧描述当当前云清理规则 |

## 2. 后端字段与 Android 映射契约

### 2.1 完整 JobResponse 与 progress 事件

REST 的 GET 详情、GET 列表项、dataset complete 和 cancel 响应均经同一个 JobMapper.job；包裹仍是已有 success/message/data。SSE 为 event=progress、data JSON，无 REST wrapper。

| 字段 | JobResponse Java / JSON | SSE publish / JSON | Android 完整 TrainingJob | 旧 REST / SSE 缺失兼容 |
|---|---|---|---|---|
| computeStatus | String，可空 / string 或 null | String，可空 / string 或 null | String? | null |
| cloudStatus | String，可空 / string 或 null | String，可空 / string 或 null | String? | null |
| computeStatusReason | String，可空 / string 或 null | String，可空 / string 或 null | String? | null |
| cancellationPending | boolean，非空 / boolean | boolean，非空 / boolean | bool，构造默认 false | false |
| cleanupPending | boolean，非空 / boolean | boolean，非空 / boolean | bool，构造默认 false | false |
| updatedAt | Instant 引用类型，声明未加非空约束；正常完整响应为 ISO-8601 string | Instant 可空；长重载为更新时间、短重载为 null | 沿用必填 DateTime | REST 沿用必填校验，不造时间；SSE 缺失/null 不更新时间 |

- 三个字符串允许未知值、空串及 null，不将云状态建成封闭业务 JobStatus 枚举。沿用现有 text 长度检查，不自动 trim 或改写原始字段；分类时只做大小写转换。
- JobProgress 新增同名五字段（兼容默认 null / false）与可空 DateTime updatedAt。缺失五字段的旧 SSE 按上表默认，和 web2 当前 mapper 一致；不把字符串 `"true"`、数字 1 或任意对象强转成 bool。
- 两个 bool 在当前后端不会为 null；为兼容 web2 的空值归一化，显式 null 同缺失映射 false。除 null 外的非 bool 一律 FormatException；字符串字段除 null 外的非 String 一律 FormatException。
- REST 的 createdAt/updatedAt 继续必填、可解析；SSE updatedAt 缺失/null 允许，出现非字符串或无效时间则协议失败。SSE 的旧 stage/message 缺失继续映射空串。已有 UUID、progress 0–100、JobStatus 校验保留，不拓展未知业务状态语义。
- JobMapper.job/progress 统一处理上述规范。HTTP mapper 异常沿用 Failure(DomainError('protocol'))；SSE 解码失败经现有 ApiClient/adapter 映射为流错误并降级 GET，不把坏帧当“清理完成”。
- TrainingJob.progressUpdate 替换事件覆盖的 status/progress/stage/message 与五个云字段；有事件 updatedAt 则采用，无则保留当前值。必须保留 id/projectId/name/createdAt/downloadUrl/errorMessage，不能因一次进度更新丢失完整快照信息。
- updatedAt 是状态更新时间，不是本地接收时间。保留现有 epoch、request、revision 防迟到保护；时间可比较时拒绝更旧快照/事件，相同时允许后到的完整快照补齐信息。缺少 SSE 时间不能取消既有序号保护。不新增纳秒时间框架，Dart DateTime 的微秒精度限制列入未覆盖项。

### 2.2 字段语义

- status 是业务训练状态；computeStatus/cloudStatus 是云任务/实例投影，二者不能覆盖业务 status。
- cancellationPending 表示取消仍待收敛，不能在按下取消按钮时本地伪造为已取消。
- cleanupPending 表示云资源清理尚未确认；活动任务可能已经是 true，并不意味着此刻应展示“正在清理云端资源”。不由 computeStatusReason 或云状态字符串猜测 pending。
- 只有服务端有效完整快照才能确认终态清理结束。字段缺失默认 false 是旧版本兼容，并非客户端获得真实云清理证据；其局限见 §8。

## 3. web2 行为对齐矩阵

活动集合 A = {PENDING, UPLOADING, QUEUED, RUNNING}；终态集合 T = {COMPLETED, FAILED, CANCELLED}。下文 C 表示 cancellationPending，L 表示 cleanupPending；领域对象中的二者已规范化为非空 bool。

| Android 策略 | 与 web2 一致的精确定义 | 边界 |
|---|---|---|
| canCancelJob(job) / canCancel | status 属于 A 且 C 不为 true | 不检查 L；FAILED 不可取消 |
| canDeleteJob(job) / canDelete | status 不属于 A 且 C 不为 true 且 L 不为 true | 当前七个有效枚举中等价于 status 属于 T 且 !C 且 !L |
| shouldWatchJob(job) / shouldWatch | status 属于 A 或 C 为 true 或 L 为 true | 活动任务即使两个标记 false 也继续；终态任一 pending true 继续 |
| isCleanupPending(job) | L 为 true 且（C 为 true 或 status 不属于 A） | 活动、C=false、L=true 不显示清理提示 |

| 状态组 | C | L | canCancel | canDelete | shouldWatch | isCleanupPending |
|---|---|---|---|---|---|---|
| A（逐一遍历四状态） | false | false | true | false | true | false |
| A | false | true | true | false | true | false |
| A | true | false | false | false | true | false |
| A | true | true | false | false | true | true |
| T（逐一遍历三状态） | false | false | false | true | false | false |
| T | false | true | false | false | true | true |
| T | true | false | false | false | true | false |
| T | true | true | false | false | true | true |

**验收边界：** QUEUED/RUNNING、C=false/L=true 仍有取消能力；RUNNING、C=true 时不重复取消；FAILED、C=false/L=true 禁止删除；CANCELLED、C=true/L=false 继续观察但只提示取消中；COMPLETED、两 false 允许删除。策略不受 computeStatus/cloudStatus 文案影响。

## 4. 观察生命周期契约

### 4.1 正常、终态与清理

1. 前台且有页面订阅者时，沿用按账号 generation + jobId 去重的 JobWatchers；新 retain 或回前台立即 GET 当前完整快照。SSE 没有初始快照、无重放保证，不能等待首事件。
2. 活动任务保持 SSE + 每 15 秒 GET；连续健康事件不能推迟定时 GET。SSE 异常/非预期断流或 GET 失败保留错误展示，降级为每 5 秒 GET，成功恢复后回到 15 秒。预期主动关闭 SSE 不算连接失败。
3. 收到任何业务终态事件（COMPLETED、FAILED、CANCELLED），都立即发起 GET 完整 JobResponse。即使事件两个 pending 均为 false，也不能仅凭事件设置 finished；SSE 没有 downloadUrl/errorMessage。
4. 有效完整快照 status 属于 T，但 C 或 L 任一 true：不得 finished；成功校正后的固定节奏为 15 秒 GET，持续直到两个标记都 false。不能把 isCleanupPending 当观察判定，C=true/L=false 同样继续。
5. 有效完整快照 status 属于 T 且 C=false、L=false，并且终态事件要求的完整快照已经满足：停止定时 GET、关闭 SSE。COMPLETED/FAILED 的产物/错误已经经过完整映射；CANCELLED 同样按此规则停止。
6. 活动完整快照即使 C/L 都 false，也不停止。未知/错误响应、HTTP 失败、迟到被拒绝响应均不能确认清理结束。终态事件后 GET 暂时返回旧状态时保留待补齐标记并重试，不把不匹配的旧响应当完成。

### 4.2 CANCELLED 的关闭与后续校正

- CANCELLED 事件或从列表/取消响应得到的完整快照到达时立即关闭 SSE，并立即 GET 详情完整快照；若当前响应本身已是该次详情 GET，则视为已取得完整快照，不递归再 GET。只要任一 pending=true，前台有订阅者时保留 15 秒完整 GET。主动关闭不能触发 onDone 的 5 秒降级或重连风暴。
- 校正得到更新的 RUNNING/QUEUED 等活动状态时，接受服务端实际状态，恢复一次 SSE 与正常观察；不能因本地曾见 CANCELLED 永久拒绝更新。校正得到 COMPLETED/FAILED 时处理完整字段，再按 pending 决定继续或停止。
- 若终态事件后的 GET 返回不匹配的旧状态，继续查询；可比较的更新 updatedAt 证明是后续真实状态时允许上述校正，不无限等待一个已被服务端替代的 CANCELLED。
- 终态完整快照两标记 false 后停止，不再沿用旧 Android 对所有 CANCELLED 无限校正的规则。离页重新进入、主动刷新或回前台仍立即 GET；若发现新的活动状态或 pending，重新建立观察。

### 4.3 取消返回、共享与资源释放

- cancel 返回的完整对象必须更新所有云字段；mutation 用例执行前再次检查整份 job 的 policy。现有 mutating 去重保留，不因隐藏按钮而放弃用例保护。
- controller 必须把新收到的完整对象同步到 watcher 或触发可重启的 refresh。watcher 已结束时，显式 refresh 也能重新 GET 并重新判定 shouldWatch，避免 _finished 导致取消后的 pending 状态不再观察。
- _reconcileWatches 只为 shouldWatch=true 的列表对象建立持续观察；已有观察直到完整快照确认停止。仅 SSE 终态更新不能提前释放 lease；新列表/取消响应出现 pending 时能够重建 lease。不要把“面板不再可见”误当“云资源已清理”。
- 后台、最后一位订阅者释放、退出/账号更换均停止 Timer/SSE 并失效旧 epoch；恢复前台重新 GET。主页摘要和工程面板共享一次网络观察，旧账号/工程响应不得覆盖当前列表。

## 5. 面板与 zh/en 文案契约

### 5.1 云状态分类与显示

按顺序尝试 computeStatus、cloudStatus：对每个候选只做 toUpperCase，命中首个已知类别就返回；未知 computeStatus 允许回退已知 cloudStatus，全部未知/null/空则不显示云状态行。不得把任意非空 computeStatus 当作已分类。

| 类别 | 接受值 | Android l10n key |
|---|---|---|
| waiting | PENDING / QUEUED / CREATE_PENDING / WAITING / WAITING_FOR_CREATE | jobComputeWaiting |
| starting | STARTING / CREATING / PROVISIONING | jobComputeStarting |
| running | RUNNING / ACTIVE | jobComputeRunning |
| succeeded | SUCCEEDED | jobComputeSucceeded |
| failed | FAILED | jobComputeFailed |
| cancelled | CANCELLED | jobComputeCancelled |

COMPLETED 不是 web2 云分类的 SUCCEEDED 别名，不额外扩展。业务状态行在 C=true 时显示“已接受取消请求”，否则显示原业务状态；另在 C=true 显示“取消中”，isCleanupPending=true 显示清理提示，两个提示可同时存在。非空 computeStatusReason 显示带前缀的原因，空/null 不显示。

| 新 key | zh | en |
|---|---|---|
| jobCancellationAccepted | 已接受取消请求 | Cancellation request accepted |
| jobCancellationPending | 取消中 | Cancellation in progress |
| jobCleanupPending | 正在清理云端资源 | Cleaning up cloud resources |
| jobComputeWaiting | 等待算力任务创建 | Waiting for compute task creation |
| jobComputeStarting | 算力实例启动中 | Compute instance starting |
| jobComputeRunning | 算力任务运行中 | Compute task running |
| jobComputeSucceeded | 算力任务已完成 | Compute task completed |
| jobComputeFailed | 算力任务失败 | Compute task failed |
| jobComputeCancelled | 算力任务已取消 | Compute task cancelled |
| jobComputeReason（String reason 占位符） | 状态原因：{reason} | Status reason: {reason} |

### 5.2 按钮可用性

- 完整工程面板：canCancel=true 才显示原“取消任务”，canDelete=true 才显示原“删除任务记录”；mutating 时保留按钮但禁用。不存在同时可取消和可删除的状态。
- 两策略均 false 时不提供可触发的取消/删除按钮；展示当前 pending 提示。web2 使用单一禁用 mutation 按钮承载这些文案，Android 沿用两个条件显示按钮，不另造占位按钮；交互能力和提示语义一致。
- 主页 summary 继续不显示 mutation 按钮，但同步云状态、取消/清理与原因。活动 C=false/L=true 不展示清理提示，取消按钮仍在。
- 已完成任务的现有下载/本地打开能力不由 cleanupPending 禁用；不要借此改训练产物身份、下载策略或模型资产流程。

## Task 1：锁定测试与准备可构建环境

**Files**

- Modify: [test/features/dataset_training/job_policy_test.dart](../test/features/dataset_training/job_policy_test.dart)（完整对象签名与新矩阵；保留 Events/DelayedJobs 等既有被引用的测试辅助类型，避免无关重组）。
- Create: test/features/dataset_training/job_mapper_cloud_status_test.dart、job_progress_cloud_status_test.dart、watch_job_cleanup_test.dart、mutate_job_cleanup_test.dart、training_job_cloud_status_panel_test.dart。
- Modify: [test/features/dataset_training/sse_parser_test.dart](../test/features/dataset_training/sse_parser_test.dart)、[transport_test.dart](../test/features/dataset_training/transport_test.dart)、[training_panel_visibility_test.dart](../test/features/dataset_training/training_panel_visibility_test.dart)。

- [x] **1. 记录基线。** 改动前在仓库根执行 git status --short；保留他人改动，建议以本功能形成小而完整的提交。进入 apps/android 检测 flutter --version、dart --version、java -version、flutter doctor -v；核对项目 Dart SDK 约束、JDK 21、Android API 36、NDK 28.2.13676358 与已有固定 AAR。预期 Android toolchain 可用；不能照抄旧机器绝对路径。
- [x] **2. 核对环境职责。** 本轮 Flutter/Android 环境搭建由环境任务交付检测、官方获取步骤和实际日志，更新 [docs/ENVIRONMENT.md](../docs/ENVIRONMENT.md)。不因写计划启动 Docker/后端/8081，不修改系统全局配置、不安装业务新依赖；需要隔离外安装时由队长按既有授权处理。
- [x] **3. 先补需求断言。** 按 §7 写新增测试；现有 FAILED 可取消断言和“所有 CANCELLED 永久轮询”的旧断言按本次明确新契约改为对应状态场景，保留其迟到响应/恢复覆盖。记录 red 的具体断言，不通过删测试、放宽断言或跳过校验获得 green。

**Acceptance:** 测试能表达旧代码缺少云字段、清理中提前停止及 FAILED 取消错误；环境问题有独立证据，不伪称测试已执行。

## Task 2：领域字段、mapper 与纯策略

**Files**

- Modify: [domain/training_job.dart](../lib/features/dataset_training/domain/training_job.dart)（TrainingJob/JobProgress 五字段和事件 updatedAt、兼容构造默认值、progressUpdate 保留完整信息）。
- Modify: [domain/job_policy.dart](../lib/features/dataset_training/domain/job_policy.dart)（活动/终态集合、整对象 canCancelJob/canDeleteJob、shouldWatchJob/isCleanupPending、computeStatusCategory；终态快照判定覆盖 CANCELLED）。
- Modify: [infrastructure/job_mapper.dart](../lib/features/dataset_training/infrastructure/job_mapper.dart)（REST/SSE 类型校验、缺失默认与时间映射）。
- Verify only: [infrastructure/http_training_job_repository.dart](../lib/features/dataset_training/infrastructure/http_training_job_repository.dart)（已有通用 mapper 入口，不新增请求；由 transport 测试验证 list/get/complete/cancel 共用字段映射）。
- Verify only: [infrastructure/sse_job_event_adapter.dart](../lib/features/dataset_training/infrastructure/sse_job_event_adapter.dart)（现有 parser 调 JobMapper.progress 即可携带新字段；保持半帧/UTF-8/CRLF 逻辑，无需重写 parser）。

- [x] **1. 实现 §2 数据契约。** 不给调用端强加必填新参数；已有 fixtures 保持可构造。progressUpdate 不清除下载链接/错误。
- [x] **2. 实现 §3 四条策略和 §5 分类。** 参数统一整份 TrainingJob，纯 Dart，不导入 Flutter/l10n/DTO。
- [x] **3. 跑 mapper/progress/policy/SSE/transport 定向测试。** HTTP 错类型必须得到 protocol，SSE 错类型进入错误通道；缺失字段兼容通过。

**Acceptance:** 七业务状态 × 两 bool 全组合符合矩阵；云状态不影响业务 mutation，所有映射入口保留五字段。

## Task 3：完整快照、持续清理观察与 mutation

**Files**

- Modify: [application/watch_job.dart](../lib/features/dataset_training/application/watch_job.dart)（终态快照补齐、pending 继续 15 秒、停止条件、CANCELLED 关闭与校正、可重启 refresh，保留代际/序号防竞态）。
- Modify: [application/mutate_job.dart](../lib/features/dataset_training/application/mutate_job.dart)（以完整对象执行 policy，非法取消/删除不调用仓储）。
- Modify: [presentation/upload_controller.dart](../lib/features/dataset_training/presentation/upload_controller.dart)（按 shouldWatch 筛选持续 lease；取消返回/列表更新后恢复待观察任务；更新时保留五字段，不重复网络观察）。

- [x] **1. 调整 watcher 终止判定。** 按 §4 实施；isCleanupPending 只控制提示，shouldWatch 控制持续观察，两者不能混用。
- [x] **2. 贯通 controller 与用例。** 更新所有 canCancelJob/canDeleteJob 调用；取消成功的完整 pending 响应能唤醒结束过的 watcher。直接取消旧上传记录的现有分支改用 canCancelJob(value)，避免仍对 FAILED 或 C=true 发取消请求，不扩展上传重试流程；t7 补列表唤醒已结束 watcher 的回归。
- [x] **3. 运行虚拟时间回归。** 清理中经过 15/30 秒仍 GET、确认两 false 后再推进 30 秒无新增 GET；验证 CANCELLED 后恢复活动仅建一次 SSE；后台/离页立即停、恢复立即 GET。

**Acceptance:** 终态不能在 pending 仍 true 时停止；终态事件后完整 GET 失败可重试；共享 watcher、账号切换与迟到保护不回归。

## Task 4：面板、l10n 与同步文档

**Files**

- Modify: [presentation/training_job_panel.dart](../lib/features/dataset_training/presentation/training_job_panel.dart)（算力状态、取消/清理提示、原因、整对象按钮策略，summary 同步展示）。
- Modify: [lib/shared/l10n/app_zh.arb](../lib/shared/l10n/app_zh.arb)、[app_en.arb](../lib/shared/l10n/app_en.arb)（§5 全部 key；reason 声明 String placeholder）。
- Generate: [app_localizations.dart](../lib/shared/l10n/app_localizations.dart)、[app_localizations_zh.dart](../lib/shared/l10n/app_localizations_zh.dart)、[app_localizations_en.dart](../lib/shared/l10n/app_localizations_en.dart)（flutter gen-l10n 官方生成，不手改）。
- Modify: [docs/API_REUSE.md](../docs/API_REUSE.md) §3（新字段、类型/默认值、SSE 终态完整 GET、清理观察规则）；[docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md) §5（pending 结束条件与 CANCELLED 校正）。
- Create: [docs/verification/training-cloud-status-2026-11-11.md](../docs/verification/training-cloud-status-2026-11-11.md)（记录本轮实际结果；使用 §7.2 证据格式；t7 追加 §10、t6 追加 §11）。

- [x] **1. 完成双语资源与展示。** 执行 flutter gen-l10n；云分类用 domain policy，文案在 presentation 映射，不把 Flutter/l10n 引入 Domain。
- [x] **2. 实施按钮与可见性契约。** 完整面板/主页摘要都展示 pending 与原因；不添加假进度、占位重试或原始 DTO 输出。
- [x] **3. 更新两份协议/架构文档。** 明确旧 CANCELLED 无限轮询已收敛为 pending 驱动；不改本文只读来源文件及其他文档历史证据。
- [x] **4. 跑 panel/visibility/architecture 与完整验证。** 按 §7.1 命令执行，记录 Phone/Pad、zh/en、大字体与未做设备路径；Phone/Pad 云状态行未单独单测，已记入未覆盖项。

**Acceptance:** 中文/英文无缺 key，取消中/清理中按钮不可触发；QUEUED/RUNNING 只有 L=true 时仍可取消且不误报清理中。

## 7. 测试矩阵与验证证据

### 7.1 自动化矩阵

| 测试文件（相对 test/） | 必测输入/场景 | 必须断言 |
|---|---|---|
| Create features/dataset_training/job_mapper_cloud_status_test.dart | REST 五字段全部存在/全缺失/显式 null；false 与 true；字符串错用数字/Map、bool 错用字符串/0/1；无效 updatedAt | null/false 默认；错误抛 FormatException，不能误判可删除；既有必填校验不弱化 |
| Create features/dataset_training/job_progress_cloud_status_test.dart | SSE 五字段+updatedAt；缺失时间；progressUpdate | 状态与新字段更新；缺失时间保留旧值；产物/错误/id/name/createdAt 保留；旧事件默认可用 |
| Modify features/dataset_training/sse_parser_test.dart | 新字段同帧与分段 UTF-8/CRLF/多行 data；旧帧缺字段；非法类型、无效时间 | 完整帧才发一次，五字段/时间不丢；坏帧流失败，不伪造 false 成功 |
| Modify features/dataset_training/transport_test.dart | list/get/complete/cancel 的完整字段；无字段旧响应；坏字段；SSE 401/取消/异任务 ID | 仓储 Success 携带字段或 Failure(protocol)；认证与代际校验保留，不吞成空列表；adapter 过滤其他任务 |
| Modify features/dataset_training/job_policy_test.dart | §3 全部 7×4 组合；§5 每个别名/小写/未知回退/全部未知；双 pending 独立组合 | 四规则与表一致，尤其 FAILED 不可取消、活动 L=true 可取消、C-only 仍观察 |
| Create features/dataset_training/mutate_job_cleanup_test.dart | pending 中直接调用 cancel/delete；无 pending 终态删除；活动只有 L=true 取消 | 拒绝返回 job_state 且仓储调用次数=0；允许路径只请求一次 |
| Create features/dataset_training/watch_job_cleanup_test.dart | COMPLETED/FAILED/CANCELLED × C-only/L-only/双 true；终态事件即使两 false；终态 GET 失败/旧状态；清理确认；已停止后 refresh | 事件必 GET 全快照；成功 pending 时 15 秒继续；任一 true 不停；两 false 终态停；下载/错误可用；显式刷新可重启 |
| 同上 + 保留 job_policy_test.dart 既有 watcher 回归 | 健康事件频繁到达、SSE 异常 5 秒、CANCELLED 主动关闭、校正 RUNNING→COMPLETED；迟到 GET/SSE、更新较旧、账号 generation/epoch 变化 | 定时 GET 不被推迟；主动关闭不降级；恢复一次 SSE；过期回调不覆盖新值 |
| Create features/dataset_training/training_job_cloud_status_panel_test.dart | zh/en；C-only、L-only、双 true；活动 L=true/C=false；已清理终态；未知云状态/已知 cloud fallback；长原因；summary | 标签/提示/原因符合 §5，mutation 按钮按 §3 可见且不可越权触发；summary 无 mutation；Phone/Pad 与 200% 字体无 overflow |
| Modify features/dataset_training/training_panel_visibility_test.dart | pending 的主页/工程面板互切、offstage、后台、返回 | 离开停观察、返回即时校正、两面板不重复订阅；保留健康/降级分支 |
| Existing architecture/layer_rules_test.dart（运行，无需改规则） | 扫描新代码 import/export | Domain 无 Flutter/IO/Dio；Application 无 infra/presentation；面板无 DTO/HTTP；不新增组合根 |

在 apps/android 下按顺序执行（WSL 终端）：

1. 生成 l10n：命令 `flutter gen-l10n`；预期生成三份已有 Dart l10n 文件，无缺 placeholder。
2. 定向测试：命令 `flutter test test/features/dataset_training test/architecture`；预期矩阵全部通过，无 pending Timer/SSE 泄漏。
3. 静态分析：命令 `flutter analyze`；预期无错误、无新增诊断。
4. 全量回归：命令 `flutter test`；预期全部测试通过，保留项目其他功能回归。
5. arm64 构建：命令 `flutter build apk --debug --target-platform android-arm64`；预期生成 build/app/outputs/flutter-apk/app-debug.apk。此命令不启动服务、也不证明业务 API 配置或真机验收。

自动化通过后再做语义 Review。失败回到实现修复，不修改锁定断言降低标准；同一子任务修复—重审最多三轮，达到上限按团队规则上报。

### 7.2 证据格式

在 [docs/verification/training-cloud-status-2026-11-11.md](../docs/verification/training-cloud-status-2026-11-11.md) 记录：

| 项 | 必填内容 |
|---|---|
| 基线 | 时间/时区、branch/commit、改前 git status、Flutter/Dart/JDK/Android toolchain 实际版本、WSL 环境 |
| 命令 | 工作目录、原样命令、开始/结束时间、exit code、pass/fail/blocked、日志路径、失败原因；不得将未运行写 passed |
| 断言 | §7.1 场景与测试名对应关系；watcher 的 GET/SSE 次数与虚拟时间、pending 前后状态 |
| APK | 相对产物路径、构建结果、SHA-256（sha256sum build/app/outputs/flutter-apk/app-debug.apk）；不提交 APK/缓存或机器绝对路径配置 |
| UI | 设备/模拟器、Android/ABI、Phone/Pad 尺寸、语言、字体比例、用户操作与结果、截图路径；fixture 与真实 API 分开标注 |
| Review | diff 范围、正确性/取消竞争/释放/分层/测试结论、High/Critical、尚未覆盖项、独立审查结论 |

- [ ] **设备用户路径。** 如已具备授权与设备，用现有任务进入工程面板和主页摘要，观察云启动→运行、取消中、清理中→允许删除；切后台/返回与切 Tab 校正。不能为取证主动新建付费云任务。缺少真实状态样本时用受控测试标注来源。
- [x] **如实标注限制。** 未运行设备路径写“未做设备 E2E：原因”；未走浏览器写“未做浏览器 E2E（本轮仅 Android）”。不得把 widget fixture、APK 编译、历史设备记录标成真云清理通过。
- [x] **最终自查。** 查看本次 diff，确认所有修改仅 apps/android，无新增依赖、无秘密信息、无假成功；验证命令与 Review 一并交付。

## 8. 兼容、风险、回滚与未覆盖项

| 项目 | 处理与实际边界 |
|---|---|
| 旧 REST/SSE 没有五字段 | null/false 默认保证可读；不推测旧后端资源是否仍在，旧服务无法提供清理确认是明确限制。旧 SSE 默认值可能临时清空已有 pending/云文案，故终态必须经完整 GET 决定停止 |
| 活动任务 cleanupPending=true | 由 shouldWatch 保持观察，isCleanupPending 防误报；禁止简单用 L 阻止取消 |
| SSE 无产物/详细错误、事件可能丢失 | 终态完整 GET、15 秒校正与 5 秒降级保留；无重放/心跳承诺 |
| REST/SSE 乱序和服务端时间精度 | 保留 generation/epoch/request/revision，比较可用 updatedAt；Dart 微秒精度无法证明 web2 纳秒比较的所有边界完全一致，不新增独立时间库；必须覆盖可表达的更旧/相等时间 |
| CANCELLED 收敛后又变化 | pending 期间校正恢复活动；完整终态两 false 后停止，之后依赖主动刷新、回前台或重新进页 GET；不承诺停止后的实时推送 |
| 清理一直未确认或服务端异常 | 前台持续 GET；不加客户端超时伪造清理成功、强制删除或自动重试训练；后台/离页释放资源 |
| 历史环境说明来自 Windows | 本轮在 WSL 重新记录实际 toolchain，不能把历史版本/路径当验证证据；不为此功能改全局配置或另起服务 |

- [ ] **回滚准备。** 功能代码、测试和协议文档组成一个小而完整的提交，环境说明可独立提交；提交前核对 git status，不夹带他人文件，不自动 push。
- [ ] **回滚执行。** 若本功能已提交，使用 git revert <本功能提交> 恢复匹配的实现/测试/文档，再重跑三条完整验证命令；未提交时仅逐文件撤回本次 diff，不使用 reset --hard、clean 或删除其他工作。
- [ ] **回滚风险告知。** 回滚客户端会恢复旧的终态过早停止和按钮策略；后端字段仍兼容，不需数据库/8081 回滚或变更。回滚不是云资源清理动作。

**回滚状态（t6，2026-11-12）：** 本轮未创建 commit（等待用户确认）；需要撤回时按 `git diff` 逐文件恢复本次改动，不使用 reset --hard/clean，回滚后重跑三条门禁。

**未覆盖：** 后端清理算法是否正确、8081 实际删除资源、付费真云 ECI 全链路、完整真实训练/产物 E2E、其他 GPU/16KB 页、iOS、后台通知/持续观察、产物 URL 补签、用户训练重试。自动化与本次设备观察只证明客户端遵循返回契约，不外推服务端或发行就绪。

## 9. 实施结果与收口（2026-11-12）

**变更清单（相对仓库根，全部位于 `apps/android`）：**

- 领域/策略：`lib/features/dataset_training/domain/training_job.dart`（五字段 + 事件 `updatedAt`，`progressUpdate` 保留产物/错误）、`domain/job_policy.dart`（四策略、终态判定、云状态分类、时间比较）。
- 基础设施/应用：`infrastructure/job_mapper.dart`（REST/SSE 五字段与可空时间）、`application/watch_job.dart`（终态完整 GET、pending 15 秒、更旧快照拒绝、显式 refresh 唤醒）、`application/mutate_job.dart`（整对象策略）。
- 表现层：`presentation/training_job_panel.dart`（云状态/原因/取消中/清理中、按钮策略）、`presentation/upload_controller.dart`（按 shouldWatch 建租约、取消与列表唤醒已结束观察）、`lib/shared/l10n/app_{zh,en}.arb` 与三份生成物。
- 测试：新增 `job_mapper_cloud_status_test.dart`、`job_progress_cloud_status_test.dart`、`watch_job_cleanup_test.dart`、`mutate_job_cleanup_test.dart`、`training_job_cloud_status_panel_test.dart`；更新 `job_policy_test.dart`、`sse_parser_test.dart`、`transport_test.dart`、`training_panel_visibility_test.dart`。既有断言只增不删，唯一替换是 Task 1 授权的旧策略断言（验证记录 §6）。
- 文档：`README.md`、`docs/API_REUSE.md` §3、`docs/ARCHITECTURE.md` §4/§5、`docs/ENVIRONMENT.md`（历史说明指针）、`docs/verification/toolchain-2026-11-11.md`、`docs/verification/training-cloud-status-2026-11-11.md`、本文。
- 范围：`apps/android` 之外唯一的已跟踪改动是任务前已存在的根 `.gitignore`（忽略团队运行目录，与本功能无关）；无 `pubspec.yaml`/`pubspec.lock`/`android/`/`ios/` diff（无新增依赖、无 Gradle/权限变更），无 backend/8081/web2/admin 改动，工作区未暂存、未提交。

**门禁与测试（引用 t4 记录）：** t4 于 2026-11-12 00:14–00:24 在 `apps/android` 执行 `flutter analyze`、`flutter test`、`flutter build apk --debug --target-platform android-arm64`，三条全部 exit 0，264 项测试通过，APK 147,340,360 B / `902f727d…`（[验证记录 §3](../docs/verification/training-cloud-status-2026-11-11.md)）。t7 修复后复验：269 项测试通过，APK 147,340,331 B / `c21d143a…`（验证记录 §10.4）。本次 t6 只改文档，未重跑门禁。

**审查闭环：** t5 verdict=needs_revision（R1 High / R2 Medium / R3 Low）→ t7 修复并做反向验证 → t8 verdict=pass；R4（Medium 非阻断：取消响应两项均为 false 时，旧活动观察最迟在下一次 15 秒校正后收敛）作为已知后续项记录于验证记录 §11。

**未覆盖 / 后续：** 设备或模拟器 UI 路径、真实 ECI 云生命周期（不新建付费任务）、Phone/Pad 尺寸下的云状态行单测、真实后端/web2 响应对比、Dart 微秒精度边界、完整训练与产物 E2E、iOS；未创建 commit（等待用户确认）。

**链接：** [独立验证记录](../docs/verification/training-cloud-status-2026-11-11.md)、[README](../README.md)、[API 复用](../docs/API_REUSE.md)、[架构](../docs/ARCHITECTURE.md)、[WSL 工具链](../docs/verification/toolchain-2026-11-11.md)。

