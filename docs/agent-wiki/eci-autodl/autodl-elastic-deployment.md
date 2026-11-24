# AutoDL 私有云弹性部署接入方案

## 状态与来源

- 决策记录日期：2026-11-23。
- 该日基准仓库：`XJICloud@1e77d42`，分支 `codex/web2-image-preprocessing`。
- 决策来源：用户在本 Codex 对话中逐项确认，最后确认只创建本设计记录、暂不改代码（2026-11-23）。本页是决策摘要，不是对话记录的副本。
- 实现状态：**未实现**。本记录创建仅用于保存设计，不代表代码、数据库、UI 或 AutoDL 真云已经具备下述行为。
- Wiki 索引：[index.md](./index.md)。项目领域词汇见仓库根目录 [GLOSSARY.md](../../../GLOSSARY.md)。

## 目标

在现有阿里云 ECI 训练路径基础上纳入 AutoDL **私有云弹性部署**，并最终从 XJICloud 成功提交一次训练，确认训练确实成功且模型产物可取得。阿里云路径继续可用。这里讨论的是私有云弹性部署，不把公有算力云同名 API 或未确认的 Serverless 语义混入接口契约。

## 已确认的产品与领域决策

1. **数据集是长期业务记录，训练不是历史记录。** 同一数据集最多一个活跃训练执行。每次开始或重试都作为新执行，并重新选择云服务；不积累可浏览的训练历史。系统只保留当前执行恢复、状态查询、取消和云清理所必需的运行态；最终模型仍关联数据集。
2. **每次提交选择云服务。** 用户在现有数据集训练入口选择阿里云或 AutoDL，默认阿里云。提交页面不新增另一套 AutoDL 工作流。
3. **镜像不由用户选择。** 阿里云和 AutoDL 镜像标识不同，不能将阿里云 `imageSnapshotId` 当作 AutoDL `image_uuid`。每个云服务的固定镜像属于服务端本地默认配置。
4. **后端分服务商提交契约、共用训练业务。** 对用户仍是同一训练入口；后端内部为 AutoDL 单独设计提交接口/参数，阿里云沿用既有 ECI 接口。两者共用排队、数据输入、3DGS 执行、OSS 产物交付、业务状态和清理目标，不因接入第二家云而复制整套训练业务逻辑。
5. **两家云的默认训练资源独立配置。** 在一个本地 YAML 配置文件中分别配置阿里云和 AutoDL 默认值，由两个独立、明确的默认配置读取函数获取。镜像和 GPU/CPU/内存等均由服务端配置，不在提交页面选择。具体资源数值尚未敲定；不得在本设计中臆定 AutoDL GPU 型号或配额。
6. **AutoDL Token 沿用运行时凭据管理。** 扩展现有 ECI runtime credentials 的配置、存储、测试和热切 API 模式；AutoDL 使用单 Token 字段，并由服务端 API 测试连通性。GET 只返回配置状态/脱敏提示，不返回明文 Token。运行中的任务查询、取消使用热切后的当前 Token；替换 Token 必须仍有权限管理原 Token 创建的活跃部署。系统不保留旧 Token 快照。
7. **首版启动参数路径。** 使用 AutoDL 私有云弹性部署官方创建请求支持的 `container_template.cmd` 启动命令传入本次执行参数，调用镜像中可用的训练入口；这是首版取舍，后续可优化，不视为最终传参协议。
8. **统一、可信的成功判定。** 训练命令非正常退出即为训练失败，即使仍发现或上传了 PLY。允许上传可用 PLY 供排查，但不得因此标成功。成功至少要求：本次训练正常完成、非空模型产物成功上传、对应云资源清理已确认。不得仅凭容器退出/关机或 OSS 中遗留的旧模型判成功；成功记录/产物必须能对应当前执行。
9. **验收。** 必须有一次真实 AutoDL 私有云弹性容器训练从 XJICloud 当前入口提交、通过 OSS 交付模型，并由应用侧确认成功。未获用户对可能计费资源的明确授权前，不创建 AutoDL/GPU 资源。

## 基准代码事实（仅成立于 `XJICloud@1e77d42`，2026-11-23）

以下是帮助未来实现者理解为何做这些决策的代码快照；它们不意味着设计已实现，之后必须重新查当前代码：

- `services/backend/src/main/java/com/xjicloud/job/DatasetService.java` 的 `start` 在已有数据集任务时调用 `retryJob`，当前重试复用并重置 `TrainingJob`；这与本设计“不积累训练历史、每次执行重新选服务”不同。
- `services/backend/src/main/java/com/xjicloud/job/TrainingJob.java` 存储训练状态、ECI 任务 ID、云状态及清理状态；backend JPA 配置存在 `ddl-auto: validate`，任务执行态重塑需谨慎评估 schema 变更和迁移。本设计要求记录必要的当前执行态，不允许因为“不留历史”而失去异步恢复/正确清理能力。
- `services/backend/src/main/java/com/xjicloud/job/TrainingDispatchService.java` 创建训练任务时将资源值和实例规格直接传给 ECI manager；阿里云和 AutoDL 的配置读取函数及本地 YAML 尚未实现，资源值待确认。
- `eci-manager/src/main/java/com/xjicloud/eci/provider/EciProvider.java` 是现有容器调用抽象；`ProviderConfig` 根据启动配置装配 Mock 或阿里云 provider。该模式本身不是已确认的 AutoDL 任务级路由方案。
- `eci-manager/src/main/java/com/xjicloud/eci/credential/RuntimeCredentialController.java` 提供 `GET/PUT /api/v1/eci/runtime-credentials` 和 `POST .../test`；`RuntimeCredentialService` 将运行时凭据存入 `eci_runtime_config` 并在更新后热应用。扩展 AutoDL 凭据的 API 字段/资源键尚未实现。
- `eci-manager/scripts/3dgs-bootstrap.py` 在训练脚本失败后尝试从导出目录或旧的结果目录找 PLY，上传后仍返回成功码；本设计明确要求共同训练入口不能把训练失败误报成功。修改前要覆盖 PLY 失败回退等行为。
- `eci-manager/src/main/java/com/xjicloud/eci/lifecycle/TaskLifecycleWatcher.java` 将云侧成功证据与资源删除/清理闭环结合后再使任务成功；接入 AutoDL 时需保持统一的任务成功和清理不变量。

## AutoDL 官方资料

只以私有云官方页面作为 AutoDL 接口契约；公有算力云接口字段不得互相代用。2026-11-23 核对的资料：

- [私有云弹性部署概览](https://private.autodl.com/docs/elastic_deploy/)：容器、Job、ReplicaSet 调度语义；容器生命周期与 `cmd` 启动方式。
- [私有云弹性部署 API](https://private.autodl.com/docs/esd_api_doc/)：创建部署、查询部署/容器/事件、停止和删除等公开接口。创建字段中使用 AutoDL 镜像 UUID 和 `container_template.cmd`。
- [私有云文件存储说明](https://private.autodl.com/docs/fs/)：共享存储能力；不等同于专用训练产物下载 API。

官方资料支持把启动命令用于启动容器进程，但没有据此假定弹性部署 API 提供训练退出码或训练专属产物下载服务。因此训练是否成功由共用训练入口/应用侧证据判定，产物继续走既有 OSS 路径。

## 尚未完成的实现与验收

本页只保留已确定的边界，不替用户补定具体值。实现前仍需：

- 在用户确认后确认本地 YAML 文件路径/结构、实际镜像和资源参数值（本机配置不提交凭据）。
- 实现训练执行标识/当前执行状态与每次重试重新选择服务的端到端传递；检视所需 DB 迁移，遵守仓库数据结构变更规则。
- 实现 provider 级提交/查询/取消/清理，同时保持原阿里云路径和共享业务不变量。
- 扩展运行时 Token API 与只读连通性测试，并验证热切 Token 可管理活动部署。
- 修正训练失败误报，并以本次执行为边界绑定成功证据和产物。
- 按仓库规则完成前后端测试、用户路径验证和自我 Code Review。
- 在用户批准可能收费的云操作、提供可用凭据/镜像/网络条件后，完成 AutoDL 真云训练验收；否则不得声称目标完成。

## 记录更新规则

本页是带日期的历史决策记录，不是“当前代码状态”说明。后续设计改变时，追加新的日期条目并明确取代哪条旧决定；不要改写旧结论使其看起来从未存在。代码状态断言必须附当时的 repo/commit，并在实现后新增记录，不得把本页当作接口规格覆盖实际官方文档。
## 2026-11-24 补记：部署列表对账预检（工单 11）

以 `XJICloud@0834299` 的实现为核对基准。官方 API 的「获取部署列表」使用只读 `POST /api/v1/dev/deployment/list`，请求样例从 `page_index: 1` 开始；响应样例包含 `data.list[].name`、`data.list[].uuid`，以及 `page_index`、`page_size`、`max_page`、`result_total` 等分页字段。创建接口返回的是 `data.deployment_uuid`，与列表中的 `uuid` 字段名不同。这些是**公开文档样例**，尚未验证目标私有云版本的实际响应，尤其是空列表及最后一页的 `max_page`。

工单 06 提交前先做只读预检，不调用创建、停止或删除接口：

1. 使用经确认的私有云 API 地址和仅由操作者保管的 Token，请求部署列表第一页（`page_index=1`、`page_size=1`）。预期获得业务 `Success` 与数组 `data.list`；有现存部署时，与控制台核对 `name` 和 `uuid`。空列表不能验证部署项字段，也不为验证而新建部署。
2. 若有多页，再查询第二页和末页；核对页码、每页条目数、`max_page`、结果总数及是否漏项。记录脱敏结构和值，不记录 Token、私有地址、原始响应或其中的容器启动命令。
3. 如果目标环境不满足实现依赖的名字、UUID 或分页契约，先暂停真云提交。创建对账不能把不可靠的列表当作“没有部署”；清理也不能据此确认部署不存在。确认真实字段语义后再修正对账逻辑。

## 2026-11-24 实施状态补记

当前实现核对基准为 `XJICloud@b5697f8bd9f98857c2ed1a9e3f12a0866c7d13c8`（分支 `codex/autodl-pre-acceptance`）。01–05、07–10 的代码实现、自动化验证及所需本地浏览器走查已完成；AutoDL 官方 API 文档字段已记录。启动恢复会校验本次任务产物，重试使用独立本地输出目录；生产 PostgreSQL 发布前的 provider 列迁移步骤已写入部署文档。

仍不能宣称整体验收完成：本环境未配置 `ECI_AUTODL_BASE_URL`，也未提供受控 AutoDL Token，因此工单 01 的真实私有云连通性及工单 11 的目标私有云列表语义尚未核实。工单 06 的真实 GPU 训练另需用户明确授权可能计费操作、确认有效镜像/资源与测试数据，并验证 OSS 网络和资源清理。未做上述真实云操作。
