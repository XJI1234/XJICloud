# 数据集与训练任务派发

本文描述当前实现，供维护上传、训练和删除链路时查阅。整体架构和其他模块见 [Agent 上下文](AGENT_CONTEXT.md)，部署配置与数据库前提见 [部署文档](Deploy.md)。本文不代表真实云端或设备端到端验收已通过。

## 模型与身份

- 一个项目有多个数据集。数据集有独立的 ID、名称、图片数、总大小、创建/更新时间和 OSS 前缀；状态为 UPLOADING（上传中）或 READY（就绪）。项目访问先校验当前用户所有权。
- 数据集第一次开始训练时创建任务；任务的 datasetId 有唯一约束，重新训练复用同一条任务记录和输出 key。数据集列表每行包含可空的任务摘要；无任务的数据集不订阅任务 SSE。
- dataset_assets 按 datasetId 保存文件名、OSS key、大小和 MIME。**派发输入以这些数据库行的 OSS key 为准**，不是读取 manifest 或扫描桶；manifest 是客户端生成并上传的清单，当前后端完成接口与派发流程不解析它。
- 训练任务继续使用 PENDING、UPLOADING、QUEUED、RUNNING、COMPLETED、FAILED、CANCELLED 枚举；新上传状态属于数据集，正常新流程不创建 UPLOADING 任务。

实现入口：[数据集服务](../services/backend/src/main/java/com/xjicloud/job/DatasetService.java)、[任务实体](../services/backend/src/main/java/com/xjicloud/job/TrainingJob.java)、[派发服务](../services/backend/src/main/java/com/xjicloud/job/TrainingDispatchService.java)。

## 上传、暂停与完成

1. 用户在项目中选择 JPG/JPEG、PNG 或 WebP 图片。Web/Android 客户端做逻辑归档：过滤、稳定排序、按 0001.jpg 形式命名，并生成 manifest；这不是 ZIP 压缩。客户端逐文件向预签名地址 PUT 图片和 manifest。
2. POST /api/v1/projects/{projectId}/datasets 校验项目归属，事务内创建 UPLOADING 数据集和资产行，返回 datasetId、图片 PUT 地址和 manifest PUT 地址；此时没有训练任务或入队。预签名 PUT 直接访问 OSS，不应携带用户 Bearer。
3. 所有 PUT 成功后调用 POST /api/v1/datasets/{datasetId}/complete，后端仅把 UPLOADING 改为 READY，不建任务、不入队。它只接受 UPLOADING，**不核验 OSS 上每个对象是否存在**，客户端必须在所有上传确认后调用。
4. Web 的暂停仅保存在当前页面会话：正在传的文件完成后，不启动下一个文件或完成请求；继续从下一个未传文件接续。主动取消会中止当前请求并请求删除数据集；页面关闭或切换项目则中止本地发送，保留 UPLOADING 记录供重新进入后删除。预签名地址过期后不能补签。
5. Android 切后台中止当前 PUT，保留已确认文件和本地检查点；回前台先按项目数据集列表和 ID 查询。READY 表示完成，不重复 complete。普通上传尚未完成时，服务器仍为 UPLOADING 且当前进程保有未过期签名、来源可用，才继续未确认项。若 complete 响应未知且检查点为 completing：查询到 READY 按完成处理；仍为 UPLOADING 时普通恢复不重发 complete，用户须核对所有图片和 manifest 已确认后明确确认重试（retryCompletion=true），且当前进程仍须保有未过期签名。签名过期或进程重启后无法恢复签名，需核对并重新上传。创建响应丢失也不盲目重复创建。

Web 实现见 [上传用例](../apps/web2/src/features/dataset-training/application/use-cases/submit-dataset.usecase.ts) 和 [上传面板](../apps/web2/src/features/dataset-training/presentation/DatasetUploadPanel.vue)；Android 恢复见 [ResumeDataset](../apps/android/lib/features/dataset_training/application/resume_dataset.dart)。

## OSS 布局与删除

| 数据 | OSS key / 存储位置 |
|---|---|
| 输入图片 | projects/{projectId}/datasets/{datasetId}/images/{archivedName} |
| 清单 | projects/{projectId}/datasets/{datasetId}/manifest.json |
| 训练产物 | projects/{projectId}/datasets/{datasetId}/jobs/{jobId}/model.ply |
| 用户上传的 PLY/SPZ 模型 | 后端本地盘，不属于图片数据集输入 |

DELETE /api/v1/datasets/{datasetId} 清理数据集前缀并删除资产、关联任务及数据集；DELETE /api/v1/projects/{projectId} 清理项目整个前缀，再执行数据库和既有本地模型清理。前缀通过 listObjectsV2 分页列出、deleteObjects 每批最多 1000 个删除，并检查批量响应的部分错误。云端清理失败时接口失败，数据库记录保留，可重试；若数据库事务之后失败，已删除的 OSS 对象不能回滚，重试依赖删除的幂等性。本地项目目录清理在数据库提交后执行。

数据集任务为 PENDING、QUEUED、RUNNING，或 cancellationPending / cleanupPending 未收敛时拒绝删除；项目下有任何此类任务也拒绝删除。当前实现按项目 → 数据集 → 任务的顺序加锁，任务首次读取即取悲观写锁，避免与创建、复训或删除并发时按过期状态清理。

**已接受的竞态：** 取消上传先 abort 再删除，但已签发且在途的 PUT 仍可能在清理之后写入对象。删除成功表示清理了操作时列出的对象并删除记录，不保证该前缀永久为空；记录删除后不能靠该记录重试清理。所需云权限与部署前提见 [部署文档](Deploy.md)。

## 开始、派发与观察

AutoDL 的 `training.clouds.autodl.max-steps` 控制训练迭代步数，默认为 15000，必须为正整数；可在生产配置中覆盖并重启 backend。此配置不影响阿里云训练步数。

1. POST /api/v1/datasets/{datasetId}/training 要求 READY。首次创建 QUEUED 任务；已有任务仅在 COMPLETED、FAILED 或 CANCELLED 且取消/清理均已收敛时重置同一条记录。新 attempt 更新 attempt 编号和 clientRequestId，清除旧云端状态、进度、错误和下载 URL；事务提交后入 Redis 队列。
2. [Redis 队列](../services/backend/src/main/java/com/xjicloud/queue/RedisQueueService.java) 承载 jobId；[调度器](../services/backend/src/main/java/com/xjicloud/job/TrainingDispatchScheduler.java) 消费队列。backend 对任务加锁、记录 claim/请求证据，并把数据集资产 key 和输出 key 以 storage.mode=keys 发给 ECI Manager，使用每次 attempt 的稳定 clientRequestId。
3. [ECI Manager 存储解析](../eci-manager/src/main/java/com/xjicloud/eci/task/storage/TaskStorageResolver.java) 为输入签发 GET、输出签发 PUT，将输入列表写入 XJI_INPUT_FILES_JSON，输出地址写入 XJI_OUTPUT_UPLOAD_URL。容器中的 [bootstrap](../eci-manager/scripts/3dgs-bootstrap.py) 下载输入，运行准备、COLMAP、训练步骤，并上传 PLY；容器不直接回调 backend。
4. backend 轮询绑定的 ECI 任务并投影状态。ECI 的 PENDING/QUEUED/STARTING 对应业务 QUEUED，确认 RUNNING 才显示 RUNNING，SUCCEEDED 映射 COMPLETED，失败及取消分别映射 FAILED/CANCELLED。结果可通过 GET /api/v1/jobs/{jobId} 查询；GET /api/v1/jobs/{jobId}/events 提供 SSE，客户端仍以 REST 快照补全及校正。

POST /api/v1/jobs/{jobId}/cancel 停止训练意向而保留数据集：backend 先提交 CANCELLED/取消待收敛状态，再尽力从 Redis 移除；可能已发出的 ECI 创建请求或已绑定实例由调度/轮询继续确认与取消。状态快照携带 computeStatus、cloudStatus、computeStatusReason、cancellationPending、cleanupPending、updatedAt；不能把按下取消当作云端资源已释放。

## 恢复与限制

- 派发配置缺失或创建请求失败会持久化重试时间；恢复扫描重新入队。已发送但结果未知的创建请求使用同一 attempt 的 clientRequestId 继续收敛，避免重复创建。claim 通过 token、时间及 attempt 保护迟到结果。
- Web 的 job-watch-hub 观察期间使用 SSE 和约 30 秒 REST 快照校正；SSE 401 或三次重连耗尽时删除 watcher 并清除 REST 定时器，不会继续后台轮询。之后需通过刷新列表等调用重新 watch，且任务仍满足观察条件；终态详情已收敛时也会停止观察。Android 前台共享 watcher 正常约 15 秒 REST 校正，连接降级时约 5 秒轮询；终态且取消/清理已收敛后停止，重新进入或收到新的活动任务快照可重新观察。
- 图片签名地址有效期有限，暂停过久可能上传失败；当前没有补签接口。客户端的本地进度不等于 OSS 服务端确认。
- 数据库 schema 需符合新实体；不提供旧数据迁移。旧 datasets/{jobId}/ 和 outputs/{jobId}/ 不在新 projects/{projectId}/ 前缀下，新数据集或项目删除不会清理这些历史对象；旧 job/asset 也不会自动关联新数据集。不要擅自清理历史数据或对象，需先另行确定处理方案。生产环境的实际 Hibernate 策略可能被外部配置覆盖，不应把自动建表或旧库升级当作已完成，详见 [部署文档](Deploy.md)。
- 本地重建后的 H2 元数据检查已确认数据集表、资产和任务的 dataset_id 存在，旧资产 JOB_ID 列不存在；服务健康检查通过。这不等于上传或训练已端到端验证。自动化测试使用隔离 H2/模拟 OSS 与 ECI；本次文档不新增运行证据。真实 OSS + ECI 完整训练、浏览器及 Android 设备端到端仍需在获授权环境验证；目前 JPG/JPEG 有既有真云证据，PNG/WebP 的真云训练兼容性未确认。
