# Web2 HEIF Upload 浏览器验收

2026-11-28（Asia/Shanghai）。被测代码为 ticket 分支 `codex/heif-ticket-01-web` 的 `d6247f8e6a3e42a3df29ae16a840aae4aee8092b`。本记录区分浏览器实测、最终 OSS 对象检查、自动测试与未覆盖项，不记录 Dataset ID、JWT、presigned URL、云访问密钥或 GPS 坐标。

## 环境与样本

| 项 | 实测 |
|---|---|
| 本地服务 | 使用 `.tools/local-deployment/start.sh` 启动；backend、ECI Manager、web2、admin 健康 |
| 浏览器 | Microsoft Edge `154.0.4258.53`（Chromium `154.0.4258.53`） |
| 页面 origin | `http://localhost:5176` |
| 云算力 | 未创建 ECI/GPU 任务；仅保留本地 ECI Manager 服务健康检查 |
| GPS 样本 | 真实 HEIF 容器 `gps.heic`，由 `libheif-rainbow-synthetic-gps.heic` 临时改名；7391 bytes；SHA-256 `9d050dd49e642ea68ea8e15324497e29556877796ea8fc7fc2ad4defae7b16e2` |
| 透明样本 | 真实 HEIF 容器 `transparent.heic`；8284 bytes；SHA-256 `dac399d3bf1019baaf5f88eef8b277087d0643e735db947c42355237bb9d0221` |

样本来源与上游 commit 见 `apps/web2/src/features/dataset-training/infrastructure/adapters/fixtures/README.md`。文件通过真实 Chromium 页面的 file input 注入，页面内的文件夹检查、规则选择、生产 Worker/WASM 转换、上传与状态刷新均走现有用户路径；未人工点击 Windows 系统文件选择器。

## 用户路径

1. 登录后在临时工程打开「数据上传」。
2. 选择含 `gps.heic`、`transparent.heic` 的文件夹；页面识别 `非 JPG 图片：2`。
3. 选择「自动处理」和「转换非 JPG 图片为 JPG」，处理结果为 `转换成功 2 张`，归档名为 `0001.jpg`、`0002.jpg`。
4. 点击「开始上传」；两次图片 PUT、manifest PUT 和 complete 均返回 200。
5. Dataset 到达 `READY`，`imageCount = 2`，`job = null`；页面显示「就绪 · 未训练」，没有创建 TrainingJob。
6. 页面观测到 `/heif/manifest.json` 与 `/heif/worker.js`。Worker 内部 wasm 请求不进入主页面 performance entries；实际两张 HEIF 转换成功，生产构建同时产出 `worker-sz-*.js` 与 `codec-*.wasm`。

## 最终 OSS 对象

上传完成后独立列出目标 Dataset 前缀，共 3 个对象：2 张 JPEG 和 1 个 manifest。对象读取未保存或打印 presigned URL。

| 对象 | 源文件 | S3 Content-Type | Magic | 尺寸 / 通道 | Orientation | GPS |
|---|---|---|---|---|---|---|
| `0001.jpg` | `gps.heic` | `image/jpeg` | `FF D8` … `FF D9` | 451×461 / 3 通道 / 4:4:4 | 1 | 存在；与 GPS fixture 语义字段逐项一致 |
| `0002.jpg` | `transparent.heic` | `image/jpeg` | `FF D8` … `FF D9` | 512×512 / 3 通道 / 4:4:4 | 1 | 不存在 |
| `manifest.json` | 不适用 | `application/json` | 不适用 | `imageCount = 2` | 不适用 | 不适用 |

GPS 只检查语义字段名与值的一致性，不输出坐标。manifest 保留原始文件名 `gps.heic` / `transparent.heic`，归档名与 Content-Type 分别写入 `0001.jpg` / `0002.jpg` 和 `image/jpeg`。

透明 JPEG 的四角关键像素均落在白色背景 RGB `255 ± 8` 容差内。最终对象 SHA-256：

- `0001.jpg`: `828d669dfa43223c2b049c4fce11d0ad57ef68ce4cdf7e7722c1e622c18efcf6`
- `0002.jpg`: `274e50f91afb8076a01134f3bb9e75325d9485f9ffaba46c854e81a886107e5d`

## 清理

- Dataset 通过「删除数据集」页面路径删除，随后查询工程 Dataset 列表已无该记录。
- 临时 Project 通过工程列表「删除」页面路径删除，DELETE 请求返回 200。
- 删除完成后再独立列出原 Dataset 前缀，`OBJECT_COUNT=0`。

## 自动验证

```text
VITEST_MAX_THREADS=1 pnpm --filter @xjicloud/web2 exec vitest run --config vitest.config.ts --testTimeout=60000
→ Test Files 61 passed (61)
→ Tests 337 passed (337)
→ Duration 16.18s

pnpm --filter @xjicloud/web2 build
→ vue-tsc + vite build passed
→ 1967 modules transformed
→ built in 1.19s
```

## 未覆盖与风险

- 只实测 Windows Edge 154 的 Chromium 页面，未覆盖其他 Chromium 版本、Chrome、Firefox 或 Safari。
- 浏览器选择通过 CDP 注入真实文件输入，未人工操作系统文件选择器；页面内业务路径真实执行。
- 按 ticket 范围未创建 ECI/GPU 或 TrainingJob，因此不验证训练启动、SSE 或训练产物。
- 文件选择器注入后，`input.files` 会被页面按现有逻辑清空；文件夹状态与转换结果来自页面实际处理摘要和最终上传对象。
