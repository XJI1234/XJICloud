# @xjicloud/web2

XJICloud **当前用户前端**：Vue 3 + Vite，端口 **5176**。在旧版 `apps/web` 的产品能力上，用前端 DDD 重构（Domain / Application / Infrastructure / Presentation）。页面只消费已经安全的结果，不直连 DTO。

根目录 **`pnpm dev` / `pnpm build` 指向本包**。`apps/web` 已弃用。

UI 主题：**浅色产品壳 + 暗色 3D 画布**（纸白 `--surface #f5f6f8`，强调色 `--accent #3d6b8a`），不是旧版 Twilight Amber 暗色壳。

| 文档 | 给谁 |
|------|------|
| 本 README | 人：怎么跑、目录、路由、设计约定 |
| [docs/WEB2_FRONTEND.md](../../docs/WEB2_FRONTEND.md) | 人 + AI：完整 DDD 架构、限界上下文、数据流 |
| [AGENTS.md](./AGENTS.md) | AI：改 web2 时必须遵守的规则与检查清单 |

仓库总览见根目录 [README.md](../../README.md)。Agent 全仓上下文见 [docs/AGENT_CONTEXT.md](../../docs/AGENT_CONTEXT.md)。全仓工程规则见 [docs/TEAM_ENGINEERING.md](../../docs/TEAM_ENGINEERING.md)。

---

## 为什么是 DDD

旧版 `apps/web` 把 fetch、DTO、校验、UI 状态混在 view / store 里。本包按前端 Clean Architecture 拆开：

- **Domain** 稳定：实体、不变量、仓库接口。零 Vue、零 `fetch`。
- **Application** 编排用例：登录、提交数据集、打开编辑器。
- **Infrastructure** 适配后端与浏览器：HTTP、mapper（防腐层）、SSE、XHR 直传 OSS、iframe postMessage。
- **Presentation** 薄：composable 注入容器，页面不写 API 路径、不 `map` DTO。

同一套 `/api/v1` 与本地盘 PLY/SPZ 策略，**不要**擅自把模型迁到 OSS。

---

## 快速开始

使用 **Node.js 24.14+、pnpm 9**（SDK 的运行时要求；不需要重新编译 WASM）。

```bash
# 仓库根
pnpm install
pnpm dev               # http://localhost:5176  /api → :8080
pnpm test:web2
pnpm build
```

后端需 `services/backend` 在 **8080**。验证码、登录、项目、模型都走代理。没有后端时页面能开，业务请求会 `ECONNREFUSED`。

`predev` / `prebuild` 只把 `vendors/supersplat` 复制到本包，不写旧 `apps/web`；同时校验固定 SDK 资产并生成 `public/gs-assets`。

### 独立 Vue 查看 demo

```bash
# 仓库根，无需后端或登录
pnpm --filter @xjicloud/web2 dev:viewer-demo    # http://localhost:5186
pnpm --filter @xjicloud/web2 build:viewer-demo
# 可选：在系统临时目录生成真实二进制 PLY/SPZ 小样本
node apps/web2/scripts/create-viewer-test-models.mjs
```

入口 `demo/native3dgs` 与云平台复用同一 `Native3DGSViewer`。只提供打开/拖放、取消/关闭、固定/自由浏览、适配/重置/Y 翻转、缩放和本机 PNG 截图，不带模板的诊断面板。

查看器使用 `@native3dgs/web@0.2.2-preview.4`；来源和校验信息见 [vendor/README.md](vendor/README.md)。支持二进制 Graphdeco PLY、SPZ v1–v4（v4 使用 SDK 的有界 Zstd/OPFS 分批解码），不支持 ASCII PLY。云文件仍走带 Bearer 的仓储下载与 OPFS 缓存，不使用 SDK 的裸 URL 加载，不迁移存储。旧 viewer-config 未记录坐标系，新引擎不直接套用其相机，而自动取景并提示；不覆盖旧配置。

部署需要 HTTPS（localhost 为开发例外）和可用 WebGPU。保留整个 `gs-assets/`，mjs/Worker 返回 JavaScript MIME、WASM 返回 `application/wasm`，缺文件应返回 404 而不是 SPA HTML。**不要给全站强加 COOP/COEP**：云页 auto 解码可回退单线程，避免影响地图和高级编辑。独立 demo 单独提供隔离头，不代表云页也使用多线程。资源不足/不支持能力会明确提示，不静默降质量。


---

## 路由

| 路径 | 限界上下文 | 页面 |
|------|------------|------|
| `/login` | Identity | 登录 / 注册 |
| `/app/home` | Project | 主页：最近工程、新建/打开 |
| `/app/projects` | Project + ModelAsset | 工程列表、上传模型 |
| `/app/upload` | Dataset-training | 图片目录预处理、归档直传；训练需用户单独启动 |
| `/app/layer` | Viewer + ModelAsset | Native3DGS WebGPU 只读查看，本机/工程模型、浏览与截图 |
| `/app/supersplat` | Editor | SuperSplat iframe；无云端模型也可进，可打开本地 PLY/SPZ |
| `/app/help` | Presentation | 帮助 |

未登录访问 `/app/**` 会按 `resolveAuthNavigation` 跳到 `/login`。

---

## 源码地图

```text
apps/web2/src/
├── main.ts                      # 组合根：建容器、provide、挂路由
├── app/
│   ├── create-container.ts      # 唯一组装 HTTP / 仓库 / 适配器的地方
│   ├── container.types.ts       # Web2Container（只引用 port）
│   ├── runtime.ts               # getContainer（路由守卫用）
│   ├── router.ts
│   └── i18n/
├── shared/                      # Result、DomainError、HTTP 客户端、架构测试
├── features/{bc}/
│   ├── domain/                  # 实体、领域服务、repository 接口
│   ├── application/             # 用例
│   ├── infrastructure/          # mapper、HTTP 仓库、适配器
│   └── presentation/            # composable + Vue 页面
└── presentation/                # 跨 BC 壳：布局、AppButton、样式、错误文案
```

限界上下文：`identity` · `project` · `dataset-training` · `model-asset` · `viewer` · `editor`。

跨 BC 只通过 Application / 组合根，禁止 `features/a` 直接 import `features/b/infrastructure`。

---

## 设计（产品壳，不是落地页）

- 纸白壳：`--surface #f5f6f8`，`--elevated #ffffff`，单一强调色 `--accent #3d6b8a`
- 控件圆角 10px，面板 16px；主按钮 / 幽灵 / 危险；`:active` `scale(0.97)`
- 字体 `system-ui` + 系统中文；图标 `@phosphor-icons/vue`，组件名必须是 `PhHouse` 这种前缀
- 查看器画布可以是暗的；Chrome 保持浅色
- UI 文案不用 em dash（`—`）
- 动效：`motion`，默认临界阻尼（`bounce: 0`）

---

## 测试与 CI

- `src/shared/architecture.spec.ts`：用 TS AST / Vue SFC script 检查 domain、application、presentation 的依赖与组合根边界，覆盖动态 import / re-export / import type；合法和违规 fixtures 验证门禁有效
- `src/shared/parity.spec.ts`：六个用户能力用例模块的文件存在烟测，不代替行为测试
- 领域与用例单测与实现同目录 `*.spec.ts`
- GitHub Actions 跑 `pnpm --filter @xjicloud/web2 test` 与 `build`

Vitest 使用独立的 `vitest.config.ts`（不要并进 `vite.config.ts`，插件类型会冲突）。

## 异步操作与本机缓存

- Editor 覆盖身份只来自成功导入的场景；下载候选失败不切换覆盖目标，iframe 替换失败则禁止保存。替换/离开先取得 dirty 许可；语言切换保留场景，下次主动打开时应用新语言。
- 上传属于当前页面、项目及工作区。切 Tab、离页或工作区重置会取消传输并忽略迟到回调；显式取消按钮可中断等待。取消不能撤销服务器已经完成的 complete，重新进入以服务器列表为准。
- SSE 关闭/错误经 port 上报，任务 hub 有限退避重连并先回补快照，耗尽后可手动重试；clear/stop 后旧结果不能恢复订阅。
- OPFS 使用 `xjicloud-model-cache-v2/<encoded user>`，匿名关闭，下载捕获账号 owner。每个 namespace 通过 Web Locks 跨 Tab 串行；无锁能力时绕过缓存。旧 shared cache 隐藏保留，不猜测归属迁移或删除。
- 缓存读取失败走网络，缓存失效失败不歪曲已成功的云端操作；mutation 后阻止回读旧修订。显式缓存管理错误仍返回 Result。

本轮 17 项修复、验证层次与未完成外部验收见 [交付报告](tasks/2026-10-25-web2-fixes.md)。

---

## 和已弃用的 apps/web

| | `apps/web`（弃用） | `apps/web2`（当前） |
|--|------------|-------------|
| 包名 | `@xjicloud/web` | `@xjicloud/web2` |
| 端口 | 5174 | 5176 |
| 命令 | `pnpm dev:web-legacy` | `pnpm dev` |
| 状态 | Pinia + `api/` | 容器 + 用例 + composable |
| 主题 | Twilight Amber 暗色壳 | 浅色壳 + 暗画布 |
| 查看器 | 厚 Spark 编辑视口 | `Native3DGSViewer`（WebGPU，只读查看） |
| 高级编辑 | 无云端模型则拦截 | 空白 SuperSplat + 本地打开 |

新功能只改 web2，**不要**顺手改 `apps/web`。
