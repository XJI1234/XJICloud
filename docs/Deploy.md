# XJICloud 云平台部署指南

> 双后端部署更新：`deploy/deploy-backend.sh` 支持 `--mode local`（两个 systemd 服务）或 `--mode container`（单容器内同时运行主 backend 与 eci-manager）。首次不带子命令运行可交互选择；两种方式使用同一个生产 YAML 配置向导。容器模式使用 Linux host 网络，8081 只监听本机；PostgreSQL、Redis 和 OSS 仍为外部服务，模型文件及 manager 的 H2 保存在 `xjicloud.storage.root`。
>
> 容器镜像由维护者从仓库根目录构建：`docker buildx build --provenance=false --sbom=false --output=type=docker -f deploy/Dockerfile.backend -t <仓库>/<镜像>:<标签> .`，再推送到镜像仓库。该参数关闭附加证明清单，以兼容不接受 OCI attestation 的 ACR；如需供应链证明，应另行保存。复制 `deploy/config/deploy.conf.example` 为 `deploy/config/deploy.conf`，填写 `BACKEND_IMAGE`；随后执行 `sudo ./deploy/deploy-backend.sh --mode container`。本地模式执行 `sudo ./deploy/deploy-backend.sh --mode local`。非交互部署先准备 `deploy/config/application-prod.yml`，再执行 `install --mode container --non-interactive`。部署会拉取镜像并等待两个健康检查；构建不会推送镜像。
>
> 构建节点访问 Docker Hub 受限时，可先从可信镜像站拉取相同的 `maven:3.9-eclipse-temurin-17` 和 `eclipse-temurin:17-jre`，并重新标记为上述名称，再执行构建。WSL 中若构建容器无法解析 Maven 中央仓库，可在构建命令增加 `--network=host`；这只影响构建过程的网络。隔离冒烟测试为 `bash deploy/tests/smoke_combined.sh`，会临时启动测试 PostgreSQL、Redis 和双后端，并占用本机 35432、36379、38080、38081 端口。
>
> 首次向导自动生成服务间 API key（已有值保留），填写地域、VPC、交换机、安全组和训练镜像；云资源也可通过管理员界面配置。OSS 公网、ECI 内网和 AutoDL 地址分别填写，云访问密钥可在管理端选用。manager H2 和凭据包含敏感数据，应限制存储目录权限，升级前停机备份数据库和生产配置。现有 PostgreSQL 升级仍须先确认完整目标 schema 并执行适用迁移；脚本不迁移旧数据。模式切换前先停止旧服务，避免端口与数据库同时被占用。训练云的完整资源默认值仍按 §4.3 配置。

本文档说明如何在 **Linux（Ubuntu / CentOS / Alibaba Cloud Linux）** 上部署 XJICloud。

**手机号注册部署更新（2026-10-26）：** 新注册依赖短信配置、Redis和数据库增量迁移，按 [手机号注册后端部署指南](./PHONE_REGISTRATION_DEPLOYMENT.md) 执行；短信设置已并入生产YAML和一键向导；该文说明PNVS生成/核验、旧环境文件迁移与配置备份升级。

**部署配置向导更新（2026-10-26）：** 首次配置使用YAML序列化和字段校验；交互升级逐项读取服务器原值、遮蔽密钥、提示新增项、备份保存，见[配置升级与校验](./BACKEND_DEPLOYMENT_CONFIG.md)。需Python3.8+和PyYAML。

**推荐生产拓扑：** 前端、后端与对象存储分机部署；生产环境使用 **阿里云 OSS**，主 backend 经 ECI Manager 按任务派发到**阿里云 ECI/CCI**或 **AutoDL 私有云弹性部署**，不部署常驻 Worker。各云镜像与资源配置见 [§4.3](#43-训练云默认配置)。

---

## 1. 架构概览

### 1.1 分机部署（推荐）

```mermaid
flowchart TB
  subgraph serverA [ServerA_Frontend]
    Browser[Browser]
    Nginx[Nginx]
    Static[dist_and_admin]
  end

  subgraph serverB [ServerB_Backend]
    API[SpringBoot_8080]
    PG[(PostgreSQL)]
    Redis[(Redis)]
  end

  subgraph serverC [ServerC_Storage]
    MinIO[MinIO_9000]
  end

  subgraph prodCloud [Production_Cloud]
    AliOSS[Aliyun_OSS]
    EciManager[ECI_Manager]
    CCI[Aliyun_CCI]
  end

  Browser --> Nginx
  Nginx --> Static
  Nginx -->|"/api proxy"| API
  Browser -->|"presigned PUT/GET"| MinIO
  Browser -.->|"生产"| AliOSS
  API --> PG
  API --> Redis
  API -->|"S3 SDK"| MinIO
  API -.->|"生产"| AliOSS
  API -->|"consume Redis queue"| Dispatch[TrainingDispatchScheduler]
  Dispatch -->|"create task"| EciManager
  EciManager --> CCI
  CCI -->|"presigned URLs"| AliOSS
```




| 服务器        | 角色          | 组件                               | 生产替代              |
| ---------- | ----------- | -------------------------------- | ----------------- |
| **A — 前端** | 静态站点 + 反向代理 | Nginx、`dist/`、`admin/dist/`      | 可叠加 CDN           |
| **B — 后端** | 业务 API      | Spring Boot JAR、PostgreSQL、Redis | RDS、云 Redis（可选）   |
| **C — 存储** | 对象存储        | **MinIO**（S3 兼容）                 | **阿里云 OSS**       |
| **算力** | 主 backend scheduler → ECI Manager → CCI one-shot 容器 | 无常驻 Worker | 每个用户训练任务按需创建实例 |


> **说明：** PLY/SPZ 模型文件仍存后端服务器 B 本地磁盘（`xjicloud.storage.root`）；图片数据集与训练产出走 OSS（C 或阿里云 OSS）。



### 1.2 流量与连接关系


| 来源          | 目标                 | 端口/协议            | 用途                         |
| ----------- | ------------------ | ---------------- | -------------------------- |
| 用户浏览器       | 服务器 A              | 443 HTTPS        | 访问前端页面                     |
| 用户浏览器       | 服务器 A `/api/`      | 443 → 代理到 B:8080 | REST、SSE 进度                |
| 用户浏览器       | 服务器 C / 阿里云 OSS    | 9000 或 HTTPS     | **浏览器直传**图片（presigned URL） |
| 服务器 B       | 服务器 C / 阿里云 OSS    | S3 API           | 签发 presigned URL、管理配置      |
| 服务器 B       | PostgreSQL / Redis | 5432 / 6379      | 元数据与任务队列                   |
| backend scheduler | ECI Manager | HTTP(S) | 消费 Redis 任务并创建 ECI task |
| CCI one-shot 任务容器 | OSS | HTTPS | 通过 presigned URL 下载图片、上传模型 |




### 1.3 预生产 vs 生产对照


| 项目           | 预生产（自建分机）                                         | 生产（阿里云）                                                    |
| ------------ | ------------------------------------------------- | ---------------------------------------------------------- |
| 对象存储         | 服务器 C：MinIO                                       | 阿里云 OSS（不再部署 MinIO）                                        |
| OSS endpoint | `http://10.0.1.30:9000`，`path-style-access: true` | `https://oss-cn-*.aliyuncs.com`，`path-style-access: false` |
| 算力           | ECI Manager mock 或测试 ECI | **CCI 按任务创建 one-shot 容器** |
| 数据库          | 服务器 B 本机 PostgreSQL                               | 推荐 **RDS PostgreSQL**                                      |
| 缓存           | 服务器 B 本机 Redis                                    | 可选 **云 Redis**                                             |
| 前端           | 服务器 A + 域名 + HTTPS                                | 同左，建议 WAF/CDN                                              |




### 1.4 运维能力说明

运维能力（OSS/DB 配置、Worker 监控）统一在 **Spring Boot 后端（8080）** 与 **Vue 管理面板**，无需单独部署额外运维服务。


| 能力                | 实现方式                                                                                            |
| ----------------- | ----------------------------------------------------------------------------------------------- |
| OSS / 数据库初始配置     | `sudo ./deploy/deploy-backend.sh configure` 写入 `/etc/xjicloud/application-prod.yml`             |
| OSS 运行时热更新        | 管理后台 **OSS 对象存储**（写入 `system_config` 表）                                                         |
| GPU 算力 / Worker   | 主 backend scheduler 经 ECI Manager 按任务创建 CCI one-shot 容器 |
| SSH 终端 / 节点 Agent | 运维直连 SSH；训练计算实例由 ECI Manager 管理 |
| K8s / Docker 部署   | `[deploy/k8s/scripts/](k8s/scripts/)` 与 `docker-compose`（K8s 用 secrets + configmap，不用 shell 向导） |
| ECI 容量策略          | 每个训练任务由 ECI Manager 创建并清理实例；平台不额外做队列深度扩缩或常驻 CCI 池 |


---



## 2. 环境要求


| 组件                       | 版本                                                | 部署位置                          |
| ------------------------ | ------------------------------------------------- | ----------------------------- |
| 操作系统                     | Ubuntu 22.04+ / CentOS 7+ / Alibaba Cloud Linux 3 | 各服务器                          |
| Java                     | 17+                                               | 服务器 B                         |
| Maven                    | 3.9+                                              | 构建机（可非生产机）                    |
| Node.js                  | ≥ 18                                                | 构建机                           |
| Nginx                    | 1.18+                                             | 服务器 A                         |
| PostgreSQL               | 14+                                               | 服务器 B 或 RDS                   |
| Redis                    | 7+                                                | 服务器 B 或云 Redis                |
| Docker                   | 24+                                               | 单机 Compose 演示（可选） |
| MinIO                    | 最新稳定版二进制                                          | 服务器 C（Linux 原生安装）             |


---



## 3. 网络与安全组规划

以下为 **最小放通** 建议（优先使用**内网/VPC 互通**，公网仅开放必要入口）。

### 3.1 服务器 A（前端）


| 方向  | 端口   | 来源          | 说明               |
| --- | ---- | ----------- | ---------------- |
| 入站  | 443  | 0.0.0.0/0   | HTTPS 用户访问       |
| 入站  | 80   | 0.0.0.0/0   | 可选，跳转 HTTPS      |
| 出站  | 8080 | 服务器 B 内网 IP | Nginx 反代 `/api/` |




### 3.2 服务器 B（后端）


| 方向  | 端口         | 来源              | 说明                       |
| --- | ---------- | --------------- | ------------------------ |
| 入站  | 8080       | 服务器 A 内网 IP     | API（勿对公网裸奔，或经 SLB + 白名单） |
| 入站  | 5432       | 本机或 RDS 安全组     | PostgreSQL               |
| 入站  | 6379       | 本机              | Redis                    |
| 出站  | 9000 或 443 | 服务器 C / 阿里云 OSS | S3 协议                    |
| 出站  | 8081 或部署端口 | ECI Manager | 任务创建与状态查询 |


`**xjicloud.cors.allowed-origins`：** 填服务器 A 的 **前端域名**（如 `https://cloud.example.com`），**不是**后端地址。

### 3.3 服务器 C（MinIO，预生产）


| 方向  | 端口   | 来源                                 | 说明                                 |
| --- | ---- | ---------------------------------- | ---------------------------------- |
| 入站  | 9000 | 服务器 B 内网 IP                        | 后端 S3 SDK                          |
| 入站  | 9000 | **用户 PC 所在网段**（如 192.168.203.0/24） | 浏览器 presigned 直传（**不是**服务器 A 的 IP） |
| 入站  | 9001 | 运维 IP                              | MinIO 控制台（可选，勿公开）                  |




### 3.4 ECI 训练容器

CCI 容器由 ECI Manager 按任务创建，不作为服务器 D 上的常驻服务。容器只需出站 HTTPS 访问 OSS presigned URL；训练任务不注册 Worker、不轮询 Redis，也不回调 backend。


---



## 4. 构建（在构建机或各服务器上执行）

```bash
git clone https://github.com/XJI1234/XJICloud.git
cd XJICloud
```



### 4.1 用户前端 + 管理面板

```bash
pnpm install
pnpm build:web
pnpm build:admin
# 产物：apps/web/dist/ 、apps/admin/dist/
# 或：pnpm build:all
```



### 4.2 后端

```bash
cd services/backend && mvn -DskipTests package
# 产物：services/backend/target/xjicloud-backend-1.0.0.jar
```

**数据库前提（数据集与训练解耦版本）：** 启动新 backend 前，目标 PostgreSQL 必须已具备与当前实体一致的完整 schema，包括 `datasets` 表、`dataset_assets.dataset_id` 和 `training_jobs.dataset_id`（唯一约束），以及所有其他现有业务表、字段与约束。旧的 `dataset_assets.job_id` / `training_jobs.input_oss_prefix` 不再是新模型的输入。仅执行下面的历史训练派发迁移不能创建这些结构，也不提供旧数据迁移，不能据此对旧库直接就地升级。旧数据如何处理不在已确认规格范围，须先另行确定方案。

仓库内 `application.yml` 的 prod profile 默认 `ddl-auto: validate`，只校验而不建表或补列；`deploy/config/application-prod.yml.example` 则显式配置 `update`，外部配置可能覆盖默认值，应核对实际生效配置。`update` 也不能作为旧数据迁移或完整 schema 升级的保证。切勿为了满足校验擅自清理现有数据库。

以下 SQL 仅是此前训练派发字段的历史迁移，不能单独用于将旧库升级到数据集解耦版本：

```bash
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f services/backend/db/migration/V20260923_01__training_dispatch_fields.sql
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f services/backend/db/migration/V20260923_02__training_dispatch_backoff.sql
```

第一项迁移将历史任务的 `dispatch_attempt` 回填为 `0`、将 claim/cancellation 标志初始化为 `false`；第二项添加持久化重试时间。这些操作均不解决新版本的数据集 schema 或旧数据兼容问题。



#### 4.2.1 PostgreSQL 训练服务商迁移

**部署新版 backend 到 PostgreSQL 前必须执行** [`V20261124_01__training_provider.sql`](../services/backend/db/migration/V20261124_01__training_provider.sql)。它只增加 `training_jobs.provider varchar(32) NOT NULL DEFAULT 'ALIYUN'`；已有任务保持阿里云语义。执行标识复用已有 `client_request_id`，不新增执行 ID 列。不论外部配置是否覆盖 `ddl-auto`，都按此步骤执行，不依赖 Hibernate 自动补列。此脚本不是完整建库或旧数据集迁移方案，目标库必须已符合上面的 schema 前提。

1. **确认目标库与备份。** 在获准的维护窗口，用 `psql` 客户端和有权修改 `training_jobs` 的迁移账号连接目标库。从包含该脚本的发布版仓库根目录执行以下命令；密码由批准的认证方式提供，不写入命令、文档或日志。预期数据库和 schema 与 backend 一致，且已核对可用的升级前备份；否则停止。

   ```bash
   read -r -p 'PostgreSQL 主机：' PGHOST &&
   read -r -p 'PostgreSQL 端口 [5432]：' PGPORT &&
   read -r -p '数据库名：' PGDATABASE &&
   read -r -p '迁移账号：' PGUSER &&
   export PGHOST PGPORT="${PGPORT:-5432}" PGDATABASE PGUSER &&
   : "${PGHOST:?未填写主机}" "${PGDATABASE:?未填写数据库名}" "${PGUSER:?未填写迁移账号}" &&
   psql -X -v ON_ERROR_STOP=1 -c 'SELECT current_database(), current_schema();' -c '\d training_jobs'
   ```

2. **执行并核对迁移。** 保持同一终端和目标库，执行：

   ```bash
   psql -X -v ON_ERROR_STOP=1 -f services/backend/db/migration/V20261124_01__training_provider.sql &&
   psql -X -v ON_ERROR_STOP=1 -c '\d training_jobs'
   ```

   预期脚本提交成功，表结构显示 `provider` 为 `character varying(32)`、`not null`，默认值为 `ALIYUN`（可能带类型转换）。若任一命令失败或列定义不符，不得继续发布，也不要删除、重建或清空数据库。

3. **发布并检查。** 迁移通过后，设置 `BACKEND_BASE_URL` 为实际后端访问地址（不带尾部 `/`），以实际部署方式发布新版 backend（分机见 [§5.2](#52-服务器-b--后端)，Kubernetes 见 [§12](#12-kubernetes-部署k3s--ack)）。部署后执行 `curl -fsS "${BACKEND_BASE_URL:?请先设置后端访问地址}/actuator/health"`，预期健康状态为 `UP`，启动日志无 schema 校验错误。未授权真云操作时，不提交训练验证迁移。

### 4.3 训练云默认配置

backend 从 classpath 的 `training-cloud-defaults.yml` 加载两家云的资源默认值，文件位于 `services/backend/src/main/resources/`。分机部署可在 `/etc/xjicloud/application-prod.yml` 顶层手工添加 `training.clouds` 下对应字段并重启 backend；现有向导不会提示填写这些字段。模板路径和字段语义见 [AGENT_CONTEXT §4](AGENT_CONTEXT.md#4-训练流水线图片--模型)。部署仓库不创建、构建或推送训练镜像。

- **阿里云：** 使用已上传的 3DGS 镜像，仍由 `xjicloud.eci-manager.training-image` 指定。实例规格和可选镜像缓存 ID 属于 `training.clouds.aliyun`。
- **AutoDL：** 使用已有私有训练镜像，在 `training.clouds.autodl` 填入实际 `image-uuid`、GPU 型号与数量、CUDA 版本、CPU/内存/价格范围等有效资源参数。ECI Manager 配置 `eci.autodl.base-url`（环境变量 `ECI_AUTODL_BASE_URL`），通过运行时凭据接口为 `AUTODL` 保存凭据。操作见 [ECI Manager API 文档](../eci-manager/docs/API文档.md)；不要把实际凭据或私有服务地址写入仓库或验收输出。未配置有效资源时，选 AutoDL 的任务会保持排队并报告原因，不会改投阿里云。

独立 ECI 标准档任务样例见 [`eci-manager/scripts/submit-3dgs-standard.sh`](../eci-manager/scripts/submit-3dgs-standard.sh)；产品训练仍经用户上传、Redis 和主 backend `TrainingDispatchScheduler` 派发。

backend 在生产 YAML 中同时配置可访问的 `xjicloud.eci-manager.base-url` 和服务间 HTTP 鉴权值 `xjicloud.eci-manager.api-key`。此 API key 用于 `X-Api-Key`，不是阿里云 AccessKey，必须与 ECI Manager `ECI_API_KEY` 一致并存放在受保护的生产 YAML 中；旧环境文件的手工迁移见 §5.6.1。阿里云 ECI/OSS AK/SK 继续由主 backend 云钥列表管理，选用后经现有 `/runtime-credentials` 接口推送给 ECI Manager；不要把 AK/SK 注入训练容器。

---



## 5. 分机部署步骤

以下 IP 为示例，请替换为实际内网地址：


| 角色      | 示例 IP       | 域名                                   |
| ------- | ----------- | ------------------------------------ |
| A 前端    | —           | `https://cloud.example.com`          |
| B 后端    | `10.0.1.20` | `api-internal.example.com`（可选内网 DNS） |
| C MinIO | `10.0.1.30` | —                                    |


---



### 5.1 服务器 C — MinIO（预生产专用，Linux 原生安装）

生产环境**跳过本节**，直接使用 [§5.5 阿里云 OSS](#55-生产环境--阿里云-oss)。

以下在**服务器 C** 上以 **Linux 二进制** 安装 MinIO Server 与 `mc` 客户端（不使用 Docker）。示例适用于 **Ubuntu / Debian / CentOS / Alibaba Cloud Linux**，架构为 `amd64`。

#### 5.1.1 安装 MinIO 与 mc

```bash
# 在服务器 C 上执行
sudo useradd -r minio -s /sbin/nologin 2>/dev/null || true
sudo mkdir -p /data/minio /etc/minio
sudo chown -R minio:minio /data/minio

# 下载 server 与 client（若 dl.min.io 较慢，可在能访问外网的机器下载后 scp 到本机）
curl -fsSL https://dl.min.io/server/minio/release/linux-amd64/minio -o /tmp/minio
curl -fsSL https://dl.min.io/client/mc/release/linux-amd64/mc -o /tmp/mc
sudo install -m 0755 /tmp/minio /usr/local/bin/minio
sudo install -m 0755 /tmp/mc /usr/local/bin/mc
rm -f /tmp/minio /tmp/mc

minio --version
mc --version
```



#### 5.1.2 环境变量与 systemd 服务

```bash
# 凭证与数据目录（生产请使用强密码）
sudo tee /etc/default/minio >/dev/null <<'EOF'
MINIO_ROOT_USER=minioadmin
MINIO_ROOT_PASSWORD=请替换为强密码
MINIO_VOLUMES="/data/minio"
MINIO_OPTS="--console-address :9001"
# 社区版仅支持全局 CORS，见 Deploy.md §5.1.5
MINIO_API_CORS_ALLOW_ORIGIN="http://192.168.203.129"
EOF
sudo chmod 0600 /etc/default/minio
sudo chown minio:minio /etc/default/minio

sudo tee /etc/systemd/system/minio.service >/dev/null <<'EOF'
[Unit]
Description=MinIO Object Storage
Documentation=https://min.io/docs/minio/linux/index.html
After=network-online.target
Wants=network-online.target

[Service]
User=minio
Group=minio
EnvironmentFile=/etc/default/minio
ExecStart=/usr/local/bin/minio server $MINIO_OPTS $MINIO_VOLUMES
Restart=always
RestartSec=5
LimitNOFILE=65536

[Install]
WantedBy=multi-user.target
EOF

sudo systemctl daemon-reload
sudo systemctl enable --now minio
sudo systemctl status minio --no-pager
```

验证 API 与控制台：

```bash
curl -I http://127.0.0.1:9000/minio/health/live
# 控制台（仅运维内网访问）：http://10.0.1.30:9001
```



#### 5.1.3 防火墙（若启用 firewalld）

```bash
# CentOS / Alibaba Cloud Linux 示例
sudo firewall-cmd --permanent --add-port=9000/tcp   # S3 API
sudo firewall-cmd --permanent --add-port=9001/tcp   # 控制台（可选，限制来源 IP）
sudo firewall-cmd --reload
```

放通范围见 [§3.3](#33-服务器-cminio预生产)：9000 需允许**整个内网网段 / 用户办公网**（浏览器所在 PC），**不是**只放通服务器 A、B 的 IP——直传请求从**用户电脑**发出，不会经过前端 Nginx。

#### 5.1.4 创建 bucket

```bash
# 将 MINIO_ROOT_PASSWORD 替换为 /etc/default/minio 中的实际密码
export MINIO_ROOT_USER=minioadmin
export MINIO_ROOT_PASSWORD='请替换为强密码'

mc alias set local http://127.0.0.1:9000 "${MINIO_ROOT_USER}" "${MINIO_ROOT_PASSWORD}"
mc mb --ignore-existing local/xjicloud
mc ls local
```



#### 5.1.5 CORS（社区版 MinIO：仅全局 CORS）

**社区版 vs 企业版：** 社区版 **不支持** bucket 级 `mc cors set` / `PutBucketCors`（会返回 NotImplemented）。浏览器直传必须在 **MinIO 全局 API CORS** 中配置，环境变量 `MINIO_API_CORS_ALLOW_ORIGIN` 或 `mc admin config set ... api cors_allow_origin`。

**为什么管理端 OSS 测试正常，但前端仍报 CORS / 网络错误？**


| 检测方式           | 谁发起 TCP 连接            | 是否跨域  | 需要什么                         |
| -------------- | --------------------- | ----- | ---------------------------- |
| 管理端 **OSS 测试** | 服务器 B → MinIO         | 否     | 防火墙放通 B；无需 CORS              |
| 用户 **图片上传**    | **用户 PC 浏览器** → MinIO | **是** | 防火墙放通 **用户 PC 网段** + 全局 CORS |


常见误区：在 MinIO 防火墙里只放行了 **服务器 A（129）和 B 的 IP**。页面虽由 A 托管，但 presigned PUT 是 **用户电脑** 直连 `192.168.203.130:9000`，源 IP 是用户 PC（例如 `192.168.203.50`），不是 129。连接被丢弃时，浏览器常同时报 `CORS` 和 `net::ERR_FAILED`。

---

**步骤 1：配置全局 CORS（服务器 C）**

方式 A — 写入 `/etc/default/minio`（推荐，与 systemd 一起生效）：

```bash
# 必须是完整 Origin：协议 + 主机 + 端口（非 80 端口不可省略）
# 多个 Origin 用英文逗号分隔，不要加空格
MINIO_API_CORS_ALLOW_ORIGIN="*"

sudo systemctl restart minio
```

控制台「全局 CORS」里填 `**http://192.168.203.129**`，不要只填 IP `192.168.203.129`（与浏览器 `Origin` 头不一致则无效）。

> 未设置时 MinIO 默认 `cors_allow_origin=*`，理论上允许所有 Origin。若你已改过全局 CORS 且填错，反而会导致失败；排查时可先设为 `*` 验证。

---

**步骤 2：防火墙放通用户 PC（不是只放 A/B）**

```bash
# 示例：整个内网段（按实际网段修改）
sudo firewall-cmd --permanent --add-rich-rule='rule family="ipv4" source address="192.168.203.0/24" port protocol="tcp" port="9000" accept'
sudo firewall-cmd --reload
```

---

**步骤 3：在后端 B 配置 API CORS（与 MinIO 无关，但** `/api/` **也需要）**

`deploy/config/application-prod.yml`：

```yaml
xjicloud:
  cors:
    allowed-origins: http://192.168.203.129
```

---

**步骤 4：验证（在「用户 PC」或任意浏览器所在机器上执行，不要只在服务器 C 本机测）**

```bash
# 4a. 网络是否可达（应返回 HTTP 403/405/200，不能超时）
curl -v --connect-timeout 3 http://192.168.203.130:9000/minio/health/live

# 4b. CORS 预检（必须有 Access-Control-Allow-Origin）
curl -i -X OPTIONS "http://192.168.203.130:9000/xjicloud/" \
  -H "Origin: http://192.168.203.129" \
  -H "Access-Control-Request-Method: PUT" \
  -H "Access-Control-Request-Headers: content-type"
```

4a 失败 → **防火墙 / 路由** 问题（与用户 PC 到 MinIO 不通）。  
4a 成功但 4b 无 `Access-Control-Allow-Origin` → **MinIO 全局 CORS** 未生效（检查 env、`mc admin config get`、是否 restart）。  
4a、4b 均成功但浏览器仍失败 → 检查浏览器地址栏 Origin 是否与配置 **完全一致**（`http` vs `https`、是否带端口）。

#### 5.1.6 后端对接

在**服务器 B** 的 `application-prod.yml` 中填写 C 的内网地址（见 [§5.2](#52-服务器-b--后端)）：

```yaml
xjicloud:
  oss:
    endpoint: http://10.0.1.30:9000
    path-style-access: true
    bucket: xjicloud
    access-key: minioadmin
    secret-key: 与 /etc/default/minio 中 MINIO_ROOT_PASSWORD 对应（root user 即 access key）
```

> **说明：** MinIO 原生安装与 Docker 版 API 完全兼容；后端与 Worker 仍通过 **presigned URL** 访问，无需改动应用代码。单机开发若仍用 Compose 内置 MinIO，见 [§7](#7-单机--开发环境可选)。

---



### 5.2 服务器 B — 后端

<<<<<<< HEAD

#### 依赖：PostgreSQL + Redis

=======

> > > > > > > origin/main



#### 依赖：Java 17+、PostgreSQL、Redis

**Java 17 为硬性要求**（Spring Boot 3.3 不支持 Java 8/11）。构建前请确认：

```bash
java -version
# 应显示 openjdk version "17.x" 或 "21.x"
```

若版本过低，在 **Alibaba Cloud Linux / CentOS** 上：

```bash
sudo yum install -y java-17-openjdk java-17-openjdk-devel
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
export PATH="$JAVA_HOME/bin:$PATH"
java -version
```

**Ubuntu / Debian：**

```bash
sudo apt update && sudo apt install -y openjdk-17-jdk
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

可与 JAR 同机安装 PostgreSQL、Redis；生产推荐 **RDS + 云 Redis**，在 `application-prod.yml` 中填**内网地址**。

```bash
# PostgreSQL（同机示例）
sudo apt update && sudo apt install -y postgresql-client


sudo -u postgres psql <<'SQL'
CREATE USER xjicloud WITH PASSWORD 'your-password';
CREATE DATABASE xjicloud OWNER xjicloud;
SQL

#配置权限
psql -h 127.0.0.1 -U postgres -d xjicloud
GRANT ALL ON SCHEMA public TO xjicloud;
GRANT CREATE ON SCHEMA public TO xjicloud;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO xjicloud;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO xjicloud;


# Redis（同机示例）
sudo systemctl enable --now redis
```



#### 配置

推荐交互向导（自动生成 JWT、Worker secret 与完整 `application-prod.yml`）：

```bash
chmod +x deploy/deploy-backend.sh
sudo ./deploy/deploy-backend.sh configure
```

高级用户可手动复制模板：

```bash
cp deploy/config/application-prod.yml.example deploy/config/application-prod.yml
vim deploy/config/application-prod.yml
```

**分机关键项：**

```yaml
xjicloud:
  cors:
    allowed-origins: https://cloud.example.com    # 服务器 A 的前端域名
  oss:
    endpoint: http://10.0.1.30:9000               # 服务器 C MinIO 内网地址
    path-style-access: true
    bucket: xjicloud
    access-key: minioadmin
    secret-key: 强密码
  worker:
    shared-secret: 与 Worker/CCI 环境变量一致的密钥
```



#### 一键部署

目标库为 PostgreSQL 时，必须先完成 [§4.2.1 训练服务商迁移](#421-postgresql-训练服务商迁移)，再运行发布命令。

```bash
chmod +x deploy/deploy-backend.sh
sudo ./deploy/deploy-backend.sh
```

验证（在服务器 B 或 A 上）：

```bash
curl http://10.0.1.20:8080/actuator/health
```

详见 `[deploy/config/README.md](config/README.md)`、`[deploy/deploy-backend.sh](deploy/deploy-backend.sh)`。

---



### 5.3 服务器 A — 前端

仅部署静态资源；`**/api/` 反向代理到服务器 B**（用户浏览器仍访问同源 `/api`，无需改前端 `VITE_API_BASE_URL`）。

```bash
sudo mkdir -p /var/www/xjicloud/admin /var/www/xjicloud/supersplat
sudo cp -r apps/web2/dist/* /var/www/xjicloud/
sudo cp -r apps/admin/dist/* /var/www/xjicloud/admin/
# SuperSplat 和 gs-assets 随 web2 构建进入 dist，必须完整部署。
# sudo cp -r apps/web2/public/supersplat/* /var/www/xjicloud/supersplat/

# 使用「分机版」Nginx 配置
sudo cp deploy/nginx-frontend.conf.example /etc/nginx/conf.d/xjicloud.conf
sudo vim /etc/nginx/conf.d/xjicloud.conf
# 修改：server_name、proxy_pass http://10.0.1.20:8080

sudo nginx -t && sudo systemctl reload nginx
```

HTTPS：

```bash
sudo apt install certbot python3-certbot-nginx
sudo certbot --nginx -d cloud.example.com
```

**访问地址：**

- 用户前端：`https://cloud.example.com/`
- 管理面板：`https://cloud.example.com/admin/`

#### 5.3.1 Native3DGS 查看器资源与本地联调

使用 Node.js 24.14+、pnpm 9 执行 `pnpm install --frozen-lockfile` 和 `pnpm build:web2`。
将整个 `apps/web2/dist/` 部署到对应 Nginx `root`，包括 `gs-assets/` 的 Worker、
基础及 `threaded/` 解码器、manifest 和许可证；不能只上传 JS/CSS。

`deploy/nginx-frontend.conf.example`（分机）、`deploy/nginx.conf.example`（同机）及
`deploy/k8s/frontend/nginx.conf` 已提供 `location ^~ /gs-assets/`：
`.js/.mjs` 返回 `application/javascript`，`.wasm` 返回 `application/wasm`，缺失资源返回
404，避免落入 SPA 的 `index.html`。修改线上配置后先执行 `nginx -t`，成功后再 reload。

浏览器必须通过 HTTPS（或开发用 localhost）访问，并具备 WebGPU 和浏览器本地存储能力。
公网 IP 的普通 HTTP 页面不满足 WebGPU 安全上下文要求。
不要给整个云站点增加 COOP/COEP；云页的 `decoder: auto` 可回退单线程，独立 demo 的隔离头仅用于 demo。

部署后在运维机器检查（替换域名）：

```bash
curl -I https://cloud.example.com/gs-assets/decoder.worker.js
curl -I https://cloud.example.com/gs-assets/decoder.mjs
curl -I https://cloud.example.com/gs-assets/threaded/decoder.mjs
curl -I https://cloud.example.com/gs-assets/decoder.wasm
curl -I https://cloud.example.com/gs-assets/threaded/decoder.wasm
curl -I https://cloud.example.com/gs-assets/not-present.mjs
```

前五项应为 200 且 MIME 正确，最后一项必须为 404。
`nginx -t` 和这些请求仍需在实际服务器执行，本地 Vite 构建不能代替线上验证。
现有 K8s 前端 Dockerfile 仍引用旧 `apps/web` 和 Node 20，不作为本分支已验收的镜像构建入口；
此处配置适用于已正确部署 `apps/web2/dist` 的静态站点。

本地 dev 如需连接远程后端，在 `apps/web2/.env.development.local` 写入：

```dotenv
DEV_API_PROXY_TARGET=http://your-backend-host
```

然后在仓库根目录运行 `pnpm dev`，访问 `http://localhost:5176`。
远程目标可以包含显式端口（例如 `http://your-backend-host:8080`）；浏览器仍请求本地同源 `/api`，
由 Vite 转发。未设置时保持 `http://127.0.0.1:8080`。该 `.local` 文件不提交，修改后需要重启 dev。

---



### 5.4 训练计算

当前不部署服务器 D 常驻 Worker。backend 从 Redis 消费训练任务，调用 ECI Manager 在所选云创建一次性训练资源；旧 `services/gpu-worker/` 仅保留源码，活动 Compose、Kustomize 与部署脚本均不构建或启动它。

---



### 5.5 生产环境 — 阿里云 OSS

生产**不再部署服务器 C（MinIO）**，在后端配置（或管理面板 **OSS 设置**）中改为：

```yaml
xjicloud:
  oss:
    endpoint: https://oss-cn-shanghai.aliyuncs.com   # 与 Bucket 地域一致
    region: cn-shanghai
    bucket: xjicloud
    access-key: RAM 子账号 AccessKey
    secret-key: RAM 子账号 SecretKey
    path-style-access: false
    presign-expiration-minutes: 1440
```

**控制台基础配置：**

1. 创建 Bucket（建议私有读写），地域与 `endpoint` 一致（如华东 2 上海）
2. RAM 用户授予该 Bucket 的读写权限（`AliyunOSSFullAccess` 或自定义最小权限：`oss:ListObjects`、`oss:GetObject`、`oss:PutObject`、`oss:DeleteObject`）
3. 服务器 B 安全组允许 **出站 443** 访问 `*.aliyuncs.com`

取消上传、删除数据集或项目需要后端 RAM 身份具备 `oss:ListObjects` 与 `oss:DeleteObject`；缺少权限时删除失败且数据库记录保留。删除先清理现存对象；在途预签名 PUT 可能随后写入残留。

**验证服务端连通：** 管理面板 → OSS 配置 → **测试连接**（成功表示后端 Java SDK 可访问 OSS）。

> **注意：** 「测试连接」**不能**代替 Bucket 跨域配置。图片数据集上传是 **用户浏览器** 拿 presigned URL 后 **直连** `https://{bucket}.oss-cn-*.aliyuncs.com`，与后端测试走的是两条完全不同的路径。



#### 5.5.1 为什么 OSS 测试成功，但前端上传仍报 CORS / 网络错误？

系统里存在 **两套独立的 CORS**，缺一不可：


| 检测方式           | 谁发起请求           | 目标                         | 是否跨域  | 需要什么                               |
| -------------- | --------------- | -------------------------- | ----- | ---------------------------------- |
| 管理端 **OSS 测试** | 服务器 B（Java SDK） | 阿里云 OSS                    | 否     | RAM 密钥 + endpoint 正确               |
| 前端调 `/api/`    | 用户 PC 浏览器       | 服务器 B                      | 是     | 后端 `xjicloud.cors.allowed-origins` |
| 用户 **图片数据集上传** | 用户 PC 浏览器       | **阿里云 OSS**（presigned PUT） | **是** | **OSS Bucket 跨域规则（CORS）**          |


常见控制台报错（浏览器）：

```text
Access to XMLHttpRequest at 'https://xjicloud.oss-cn-shanghai.aliyuncs.com/...' from origin 'http://192.168.230.132'
has been blocked by CORS policy: No 'Access-Control-Allow-Origin' header is present on the requested resource.
```

这说明 **Bucket** `xjicloud` **未允许前端 Origin** `http://192.168.230.132`，与后端「测试连接」是否成功无关。

图片上传流程简述：浏览器先请求 B 的 `/api/v1/projects/{id}/datasets` 拿到 presigned URL，再 **跨域 PUT** 到 OSS。后者不经过 Nginx/后端，必须在 **OSS 控制台** 单独放行。

#### 5.5.2 步骤 1：在 OSS 控制台配置 Bucket 跨域（CORS）

1. 登录 [阿里云 OSS 控制台](https://oss.console.aliyun.com/)
2. 选择 Bucket（如 `xjicloud`，地域与 endpoint 一致）
3. 进入 **数据安全** → **跨域设置（CORS）** → **创建规则**
4. 填写（示例以内网前端 `http://192.168.230.132` 为例）：


| 字段         | 值                                           |
| ---------- | ------------------------------------------- |
| 来源 Origin  | `http://192.168.230.132`（**必须带协议**；不要只填 IP） |
| 允许 Methods | `PUT`、`GET`、`HEAD`                          |
| 允许 Headers | `*`                                         |
| 暴露 Headers | `ETag`（可选 `x-oss-request-id`）               |
| 缓存时间（秒）    | `3600`                                      |


若有多个访问入口，可 **新增多条规则**（每条一个 Origin），例如：

- `http://114.55.113.49`（公网 IP 访问前端）
- `https://cloud.example.com`（正式域名）

内网联调可临时将 Origin 设为 `*`（**生产环境不建议**）。

也可用 XML + ossutil 批量配置（`cors.xml` 示例）：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<CORSConfiguration>
  <CORSRule>
    <AllowedOrigin>http://192.168.230.132</AllowedOrigin>
    <AllowedMethod>PUT</AllowedMethod>
    <AllowedMethod>GET</AllowedMethod>
    <AllowedMethod>HEAD</AllowedMethod>
    <AllowedHeader>*</AllowedHeader>
    <ExposeHeader>ETag</ExposeHeader>
    <MaxAgeSeconds>3600</MaxAgeSeconds>
  </CORSRule>
</CORSConfiguration>
```

```bash
ossutil cors --method put oss://xjicloud cors.xml
```

保存后等待约 1 分钟生效，再在用户前端重试「开始上传并训练」。

#### 5.5.3 步骤 2：在后端 B 配置 API CORS（与 OSS Bucket CORS 无关）

`/api/v1/projects/.../datasets` 等接口仍走 Spring Boot，需在 `application-prod.yml` 中允许 **前端页面 Origin**（不是 OSS 域名）：

```yaml
xjicloud:
  cors:
    allowed-origins: http://192.168.230.132,http://114.55.113.49,https://cloud.example.com
```

修改后重启后端：`sudo systemctl restart xjicloud-backend`。

部署脚本交互安装时，`CORS 域名` 一项填的是 **用户访问前端的地址**（协议 + 主机 + 非 80/443 端口），逗号分隔。

#### 5.5.4 步骤 3：验证（在「用户 PC」或浏览器所在机器上执行）

**3a. OSS CORS 预检（应返回** `Access-Control-Allow-Origin`**）**

```bash
curl -i -X OPTIONS "https://xjicloud.oss-cn-shanghai.aliyuncs.com/" \
  -H "Origin: http://192.168.230.132" \
  -H "Access-Control-Request-Method: PUT" \
  -H "Access-Control-Request-Headers: content-type"
```

将 `xjicloud`、`oss-cn-shanghai`、Origin 换成你的 Bucket、地域与前端地址。

**3b. 后端 API CORS 预检**

```bash
curl -i -X OPTIONS "http://114.55.113.49/api/v1/projects" \
  -H "Origin: http://192.168.230.132" \
  -H "Access-Control-Request-Method: POST" \
  -H "Access-Control-Request-Headers: content-type,authorization"
```

**结果判读：**


| 现象                                 | 原因                                             | 处理                                                         |
| ---------------------------------- | ---------------------------------------------- | ---------------------------------------------------------- |
| 3a 无 `Access-Control-Allow-Origin` | OSS Bucket CORS 未配置或 Origin 不匹配                | 见 [§5.5.2](#552-步骤-1在-oss-控制台配置-bucket-跨域cors)             |
| 3a 正常但浏览器仍失败                       | Origin 与地址栏不一致（`http` vs `https`、端口、尾斜杠）       | 使 CORS 规则与浏览器地址栏 **完全一致**                                  |
| 3b 失败                              | 后端 `xjicloud.cors.allowed-origins` 未含前端 Origin | 见 [§5.5.3](#553-步骤-2在后端-b-配置-api-cors与-oss-bucket-cors-无关) |
| 管理端测试成功、3a/3b 均成功，上传仍失败            | 少见；查 presigned URL 是否过期、RAM 权限                 | 管理面板重测；查浏览器 Network 中 PUT 状态码                              |




#### 5.5.5 完整验收（图片数据集上传）

1. 管理面板 **OSS 测试连接** 成功
2. 上述 **3a OSS CORS 预检** 成功
3. 用户前端打开项目 → **数据上传** → 选择图片文件夹 → **开始上传并训练**
4. 浏览器 Network 中 presigned **PUT** 返回 `200`（非 CORS / `net::ERR_FAILED`）
5. 任务进入 **排队中**，backend scheduler 派发到 ECI，SSE 显示状态，完成后可下载 `model.ply`

当前真云训练路径仅有 JPG/JPEG 格式验证证据；PNG/WebP 虽被前端筛选器接受，仍是待确认项。

---



### 5.6 生产环境 — 阿里云 CCI 弹性容器实例

用户上传完成后还需选择云服务并显式开始训练，主 backend 才将任务写入 Redis。选阿里云时，`TrainingDispatchScheduler` 消费队列并调用 ECI Manager 创建 CCI one-shot 容器；AutoDL 的配置见 [§4.3](#43-训练云默认配置)。调度责任保留在主 backend。

#### 5.6.1 配置已上传的训练镜像

在 backend 生产配置 `/etc/xjicloud/application-prod.yml` 中填写实际值，引用已经上传且可由 ECI 拉取的 3DGS 镜像。主部署仅使用 YAML，systemd 不再加载旧 backend 环境文件；不要填写 `${...}` 环境变量占位符。下例镜像地址需替换，未启用训练时 `api-key`、`training-image` 可保留空字符串：

```yaml
xjicloud:
  eci-manager:
    base-url: http://127.0.0.1:8081
    api-key: ""
    training-image: registry.example.com/your-project/3dgs:1.0.0
```

将 `base-url` 指向 backend 可访问的 ECI Manager 根地址（不带 `/api/v1`）；`api-key` 必须与 ECI Manager 的 `ECI_API_KEY` 相同，并存放在受保护的生产 YAML 中。未配置 API key 或训练镜像时，任务会保持 `QUEUED` 并等待配置后重试。

旧 backend 环境文件需要手工迁移，向导不会读取其中的值：

1. 在服务器 B 执行 `sudoedit /etc/xjicloud/application-prod.yml`，在现有 `xjicloud` 映射下补充上述 `eci-manager` 块，不要重复创建 `xjicloud` 键。预期看到三个 YAML 字段。
2. 从旧环境文件逐项复制实际值：`XJICLOUD_ECI_MANAGER_BASE_URL` → `xjicloud.eci-manager.base-url`、`XJICLOUD_ECI_MANAGER_API_KEY` → `xjicloud.eci-manager.api-key`、`XJICLOUD_ECI_MANAGER_TRAINING_IMAGE` → `xjicloud.eci-manager.training-image`。按 YAML 字符串语法填写，不复制 `export`、变量名或 `${...}`；预期 API key 与 ECI Manager 一致，镜像为已有可拉取地址。
3. 继续将旧 `backend.env` 中其余所有业务配置（如数据库、Redis、JWT、短信等）迁入同一生产 YAML，确认没有遗漏；主部署不会再读取旧 env。以下命令均在仓库根目录执行；若 `deploy/config/deploy.conf` 设置了非默认 `CONFIG_DIR`，将本节所有 `/etc/xjicloud` 路径同步替换为该目录。
4. 从刚编辑的已安装 YAML 导入并逐项审阅，生成仓库内待发布的 YAML：

   ```bash
   sudo python3 deploy/backend_config.py configure --source /etc/xjicloud/application-prod.yml --output deploy/config/application-prod.yml
   sudo python3 deploy/backend_config.py validate --source deploy/config/application-prod.yml
   ```

   预期已有值被保留、API key 被遮罩，最后显示“生产YAML格式、类型与字段约束校验通过”。生成文件为待发布的仓库 YAML，向导不会替换已安装配置；最初 `sudoedit` 编辑的文件保留原权限。此处不使用 `deploy-backend.sh configure`，因为它不会从已安装配置导入。
5. 确认旧 env 的全部业务值已迁移且上述校验通过后，再将旧文件改名为受保护的备份：

   ```bash
   sudo chmod 600 /etc/xjicloud/backend.env
   sudo mv -n /etc/xjicloud/backend.env /etc/xjicloud/backend.env.pre-yaml.bak
   sudo test ! -e /etc/xjicloud/backend.env
   ```

   预期最后一条命令退出码为 `0`，旧文件已移至备份路径；若备份名已存在，先选择未使用的备份名再改名，不覆盖原备份。主部署会拒绝仍存在的非空 `backend.env`。
6. 在计划发布时，显式安装已校验的仓库 YAML：

   ```bash
   sudo ./deploy/deploy-backend.sh upgrade --non-interactive --update-config
   ```

   预期部署脚本备份旧配置，并通过 `install -m 0640 -o root -g "$SERVICE_USER"` 安装新 YAML，使服务用户可读；发布前不会用向导生成的文件替换已安装配置。

本地开发启动仍按原流程加载 `deploy/config/backend.env.local`，本次生产 YAML 迁移不改变该流程。

ECI Manager 使用 `storage.mode=keys` 为输入 GET 和输出 PUT 签发 OSS URL。真云配置 `ECI_OSS_PRESIGN_EXPIRATION_MINUTES` 必须至少为 `1440` 分钟，以覆盖最长 `21600` 秒运行时间及余量；使用与 OSS 同地域的内网 endpoint。不要将 OSS AK/SK 注入训练容器。

backend 提交的命令为 `/opt/3dgs/docker/entrypoint.sh` + `shell` + base64 bootstrap，资源为 16 CPU、60 GiB、1 GPU、`gn7i-c16g1.4xlarge`、共享内存 `8Gi`、最长运行 `21600` 秒。bootstrap 源文件 `eci-manager/scripts/3dgs-bootstrap.py` 的修改须同步 backend classpath snapshot `services/backend/src/main/resources/3dgs-bootstrap.py`，并保持测试中的字节一致性校验。

现有独立 ECI 标准档任务提交样例见 [`eci-manager/scripts/submit-3dgs-standard.sh`](../eci-manager/scripts/submit-3dgs-standard.sh)；产品训练仍由 backend scheduler 按任务派发。

网络上，backend 访问 ECI Manager；训练容器出站 HTTPS 访问 OSS。活动部署不启动常驻 Worker 或第二个队列消费者。

---



## 6. 配置检查清单（分机 + 生产）


| 检查项           | 位置                           | 预期                                           |
| ------------- | ---------------------------- | -------------------------------------------- |
| 前端 `/api/` 代理 | 服务器 A Nginx                  | `proxy_pass` 指向 B:8080                       |
| CORS          | 服务器 B `application-prod.yml` | 含 `https://cloud.example.com`                |
| OSS CORS      | MinIO / 阿里云 Bucket           | 允许前端域名 PUT/GET                               |
| OSS endpoint  | 服务器 B                        | 预生产：`http://C:9000`；生产：阿里云 OSS HTTPS         |
| ECI 训练镜像 | backend 生产 YAML | `xjicloud.eci-manager.training-image` 指向已上传 3DGS 镜像 |
| ECI OSS presign | ECI Manager | `ECI_OSS_PRESIGN_EXPIRATION_MINUTES >= 1440` |
| SSE           | 服务器 A Nginx                  | `proxy_buffering off`                        |
| 浏览器直传         | 用户 → OSS                     | 开发者工具 Network 中 PUT 指向 C 或 `*.aliyuncs.com`  |


---



## 7. 单机 / 开发环境（可选）

本地或单机演示可使用 Docker Compose（Redis + MinIO + Backend；不启动训练 Worker）：

```bash
cd deploy && docker compose up -d --build
pnpm dev          # 当前用户前端 web2 :5176
pnpm dev:admin    # 管理面板 :5175
```

单机 Nginx（前后端同机）使用 `[deploy/nginx.conf.example](nginx.conf.example)`（`/api/` → `127.0.0.1:8080`）。

---



## 8. 管理控制面板

- 地址：`https://cloud.example.com/admin/`（部署在服务器 A）
- 登录接口：`POST /api/v1/admin/auth/login`（与用户前台 `/api/v1/auth/login` **不是同一套账号**）
- 账号存储在数据库表 `**admin_users`**，与 `users` 表（普通用户）分离



### 8.1 管理员账号与 yml 的关系

`application-prod.yml` 中的配置：

```yaml
xjicloud:
  admin:
    default-username: admin
    default-password: 你的密码
    sync-password-on-startup: false
```


| 行为                                   | 说明                                                    |
| ------------------------------------ | ----------------------------------------------------- |
| **首次启动**                             | 若 `admin_users` 中不存在 `default-username`，用 yml 密码创建管理员 |
| **再次修改 yml 密码**                      | 默认**不会**更新数据库；仍使用首次创建时的 BCrypt 哈希 → 登录 401            |
| `**sync-password-on-startup: true`** | 每次启动将 yml 中的 `default-password` 同步到**同名**管理员，改密后需重启后端 |


**改密后仍 401 的处理（任选其一）：**

```bash
# 方式 A：开启同步并重启（推荐）
# 在 application-prod.yml 设 sync-password-on-startup: true，然后：
sudo systemctl restart xjicloud-backend
# 登录成功后建议改回 false

# 方式 B：删除旧记录后重启（会按 yml 重新创建）
# PostgreSQL:
psql -U xjicloud -d xjicloud -c "DELETE FROM admin_users WHERE username = 'admin';"
sudo systemctl restart xjicloud-backend

# 方式 C：若未改过默认账号，直接试 admin / admin123
```

> **注意：** `spring.datasource.username/password` 是**数据库连接**凭证，不是管理面板登录账号。

- 可在面板中修改 OSS 配置（生产切到阿里云 OSS 时尤其方便），支持连接测试与训练任务监控；首次参数来自安装向导，此后可在本页热更新

---



## 9. 验收清单

- [ ] 用户通过 **服务器 A 域名** 注册/登录
- [ ] 图片文件夹上传：浏览器直传 **MinIO/OSS** 成功（Network 可见 PUT）
- [ ] ECI 训练任务经主 backend scheduler 派发并完成
- [ ] SSE 收到 `QUEUED`、`RUNNING` 和终态粗状态更新
- [ ] 完成后可下载 `model.ply`
- [ ] PLY/SPZ 模型上传与 Spark 查看器正常（文件在 **服务器 B** 本地盘）
- [ ] 生产：OSS 为阿里云，ECI Manager 能按任务创建 CCI 并完成一次完整训练
- [ ] 管理后台 **OSS 对象存储** 可保存配置并测试连接成功
- [ ] **阿里云 OSS：** Bucket 跨域 CORS 已允许前端 Origin；`curl` OSS OPTIONS 预检通过（见 [§5.5.4](#554-步骤-3验证在用户-pc或浏览器所在机器上执行)）
- [ ] 图片数据集可浏览器直传 OSS（PUT 200），任务可入队并完成训练
- [ ] `sudo ./deploy/deploy-backend.sh configure` 可交互生成完整 `application-prod.yml`

---



## 10. 故障排查


| 现象                         | 可能原因                                            | 处理                                                                                             |
| -------------------------- | ----------------------------------------------- | ---------------------------------------------------------------------------------------------- |
| 前端 502 / API 失败            | A 无法访问 B:8080                                   | 检查 Nginx `proxy_pass`、B 安全组                                                                    |
| CORS 错误（调 `/api/` 失败）      | B 未配置前端 Origin                                  | 修改 `xjicloud.cors.allowed-origins`（见 [§5.5.3](#553-步骤-2在后端-b-配置-api-cors与-oss-bucket-cors-无关)） |
| OSS PUT 失败 / 前端「网络错误」      | **预生产 MinIO：** 全局 CORS 填错；防火墙只放了 A/B、未放用户 PC 网段 | 见 [§5.1.5](#515-cors社区版-minio仅全局-cors)                                                         |
| OSS PUT 失败 / 浏览器 CORS（阿里云） | **生产 OSS：** Bucket 未配置跨域；Origin 与地址栏不一致         | 见 [§5.5.1](#551-为什么-oss-测试成功但前端上传仍报-cors--网络错误)～[§5.5.4](#554-步骤-3验证在用户-pc或浏览器所在机器上执行)         |
| ECI 任务未启动 | backend 未配置已有训练镜像，或 ECI Manager 无法创建实例 | 核对生产 YAML 的 `xjicloud.eci-manager.training-image`、ECI Manager 日志与云侧实例状态 |
| CCI 无法下载/上传对象 | presigned URL 网络不可达或过期 | 检查 CCI 到 OSS 的 HTTPS 出站和 ECI 任务日志 |
| SSE 无进度                    | Nginx 缓冲                                        | A 上 `proxy_buffering off`                                                                      |
| 生产 OSS 失败（管理端测试）           | RAM 权限 / endpoint 地域 / 密钥错误                     | 管理面板测试连接；核对 `path-style-access: false`；密钥须完整明文保存                                               |
| 管理面板 401                   | yml 改密未同步到 `admin_users`                        | 见 [§8.1](#81-管理员账号与-yml-的关系)                                                                   |


---



## 11. 相关文件


| 文件                                                                                  | 说明                        |
| ----------------------------------------------------------------------------------- | ------------------------- |
| `[deploy/nginx-frontend.conf.example](nginx-frontend.conf.example)`                 | **分机**：前端 A，API 代理到后端 B   |
| `[deploy/nginx.conf.example](nginx.conf.example)`                                   | **同机**：前后端同一 Nginx        |
| `[deploy/deploy-backend.sh](deploy-backend.sh)`                                     | 后端 B 一键构建 + systemd       |
| `[deploy/config/application-prod.yml.example](config/application-prod.yml.example)` | 含 MinIO / 阿里云 OSS 注释模板    |
| `[deploy/config/README.md](config/README.md)`                                       | 后端配置说明                    |
| `[deploy/docker-compose.yml](docker-compose.yml)`                                   | 单机/开发 Compose             |
| `[deploy/env.example](env.example)`                                                 | Compose 环境变量              |
| `[services/gpu-worker/](../services/gpu-worker/)`                                  | 旧 Worker 源码留存；活动部署不构建或启动 |
| `[AGENT_CONTEXT.md](../AGENT_CONTEXT.md)`                                           | Agent 项目上下文               |
| `[deploy/k8s/README.md](k8s/README.md)`                                             | **K3s/K8s** 本地三节点与 ACK 上云 |


---



## 12. Kubernetes 部署（K3s / ACK）

目标库为 PostgreSQL 时，发布新版 backend 工作负载前先完成 [§4.2.1 训练服务商迁移](#421-postgresql-训练服务商迁移)。

本地 3 VM（192.168.203.133/134/135）可用 K3s 验证完整流水线，清单与脚本见 **[deploy/k8s/README.md](k8s/README.md)**。

```bash
# 133 本机：安装 K3s（推荐 --docker）、构建 backend/frontend 镜像、部署
sudo ./deploy/k8s/scripts/install-k3s-server.sh
sudo ./deploy/k8s/scripts/build-and-import-images.sh
cp deploy/k8s/secrets.example.yaml deploy/k8s/secrets.yaml
sudo ./deploy/k8s/scripts/deploy-local.sh
sudo ./deploy/k8s/scripts/validate-local.sh
```

134/135 加入 Agent 后执行 `label-nodes.sh`；生产 ACK 使用 `deploy/k8s/overlays/aliyun/`，ECI 镜像配置与运行参数见 `overlays/aliyun/CCI.md`。


## 配置备份和恢复

双服务容器入口为两个进程生成临时 XJI_BACKUP_CHANNEL。管理端「备份/恢复」使用管理员自设密码（12～1024 字符），将配置和凭据加密为一个 XJICFG01 文件。密码丢失无法找回。使用 HTTPS。备份不含业务数据、管理员账号库、训练记录、模型和云对象。

先预览，再在 5 分钟内确认。运行项按配置名或凭据名合并，覆盖同名项，缺少的保留，未知版本拒绝。恢复前结束任务并暂停修改。若跨服务回滚未确认，暂停训练并对照原备份重新预览，核对两端当前凭据和 OSS 配置。恢复前请先导出当前状态。

启动配置为只读挂载。安装 Python 3、PyYAML 和 cryptography 后，用 `python3 deploy/restore_config.py 文件.xjicfg 新目录` 交互解密。仅使用可信备份。目录中的两个 YAML 和 effective.json 含明文凭据，仅限运维人员读取。核对目标主机数据库、数据目录、JWT 和环境覆盖，备份原 YAML，替换两个挂载源，再用原 Compose 项目执行 `docker compose up -d --force-recreate`。验证两个健康接口，JWT 发生变化时重新登录。故障时换回原文件并重新创建容器。effective.json 仅供核对，不直接加载。
