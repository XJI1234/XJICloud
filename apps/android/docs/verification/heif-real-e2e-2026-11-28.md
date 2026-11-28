# Android HEIF/PNG/WebP 真实 Upload E2E 验证

日期：2026-11-28（Asia/Shanghai）。范围是真实 Android SAF → 本地转换 → API/OSS Upload → Dataset `READY` → 最终对象解析 → 产品删除与对象清理。

## 结论

- PASS：API35 x86_64 模拟器从系统 SAF 选择静态 HEIF、PNG、WebP，经真实 backend 与现有阿里云 OSS 上传到 Dataset `READY`。
- PASS：4 个有效 fixture 最终全部为 `.jpg` / `image/jpeg`，manifest 保留原始文件名，图片数量、大小和最终对象一致。
- PASS：HEIF/PNG/WebP 最终 OSS JPEG 的 8 项标准 GPS 字段与源一致，Orientation 均为 `1`，尺寸正确。
- PASS：透明 HEIF 转为 512×512 不透明 JPEG，黑底，解码后无 alpha。
- PASS：透明 PNG/WebP 通过真实 SAF 选择后被拒绝；Dataset 数保持 1，项目 OSS 对象数保持 5。
- PASS：Dataset 为 `READY` 且 `job = null`；未创建 TrainingJob，未启动 ECI/GPU。
- PASS：上传完成后没有 checkpoint、`.part` 或快照残留。
- PASS：通过产品 UI 删除 Dataset 和 Project；Dataset 前缀与 Project 前缀对象数均为 0。

## 环境

- Branch / HEAD：`codex/heif-image-conversion` / `e0089de9f7cf19f6c72a182ac5b136c72d4583cf`
- Device：`XJICloud_API35`，Android 15 / API 35，x86_64，4096-byte 页
- App：x64 debug APK，使用本地 backend 地址。
- APK SHA-256：`925c9a3eef6fdf099027a7578b39de02f3cfea1badfb4d3cd041f97609fa2bd0`
- Services：本地 backend + Redis，现有阿里云 OSS；ECI Manager 未启动
- Project / Dataset：使用临时验收记录，标识已脱敏。

## 用户路径

1. 使用既有测试账号登录。
2. 在产品内创建唯一临时 Project，进入 Project 的 Upload images。
3. 通过系统 SAF 多选 `alpha.heic`、`gps-exif-identifier.heic`、`metadata.png`、`metadata.webp`。
4. 页面归档预览显示 4 张图片，总上传字节为 `93433 B`，归档名为 `0001.jpg` 到 `0004.jpg`。
5. 提交后 Dataset 到达 `READY`，页面显示 `Ready · Not trained`。
6. Dataset API 返回 `status=READY`、`imageCount=4`、`sizeBytes=92974`、`job=null`。
7. 分别通过真实 SAF 选择 `transparent.png` 和 `transparent.webp`；两者均被产品拒绝，未创建 Dataset 或 OSS 对象。
8. 通过产品确认框删除 Dataset，再删除 Project；独立查询 OSS 前缀确认均为 0。

## 最终 OSS 对象

| 对象 | 来源 | MIME | 大小 | SHA-256 | 尺寸 | 验证 |
| --- | --- | --- | ---: | --- | --- | --- |
| `images/0001.jpg` | `alpha.heic` | `image/jpeg` | 39640 | `b2258259f21c9393f4fc6622f8d9799c06263d3dbba9963fa6b61ee87707066f` | 512×512 | 黑底、不透明、Orientation=1 |
| `images/0002.jpg` | `gps-exif-identifier.heic` | `image/jpeg` | 50766 | `40ef5d262d6f4c1ee36b30b9cb3b531f7105b39f085e68f275c2e7b98f8557b3` | 451×461 | 8 项 GPS 一致、Orientation=1 |
| `images/0003.jpg` | `metadata.png` | `image/jpeg` | 1284 | `0392775f37f1644706e567d07ab483ba466b630e241cf07ab4867a903e30b547` | 12×8 | 8 项 GPS 一致、Orientation=1 |
| `images/0004.jpg` | `metadata.webp` | `image/jpeg` | 1284 | `0392775f37f1644706e567d07ab483ba466b630e241cf07ab4867a903e30b547` | 12×8 | 8 项 GPS 一致、Orientation=1 |
| `manifest.json` | 客户端归档 | `application/json` | 459 | `eb4fbf30617620527dbd22e91b9ea2cceea7359269b3514dea0f9e423466dea7` | - | 4 条记录，名称/类型/大小一致 |

manifest 中 4 条记录均为 `image/jpeg`、`.jpg` 归档名，并保留 `alpha.heic`、`gps-exif-identifier.heic`、`metadata.png`、`metadata.webp` 原始文件名。最终对象大小与 manifest `sizeBytes` 逐项一致。

## GPS 与方向

最终 OSS JPEG 下载后，在 API35 上通过 Android `ExifInterface` 与对应源 fixture 逐字段比对。以下字段一致：

- 纬度及引用。
- 经度及引用。
- 海拔及引用。
- GPS 时间与日期。

三个带 GPS 的源文件各比对 8 项字段，未输出或记录坐标值。现有 fixture 不含 `GPSProcessingMethod` / `GPSAreaInformation`，本记录不为这两个标签声称真实对象逐字段回环。

## 透明输入

- `alpha.heic`：最终 JPEG 512×512，角落像素为 `#000000`，解码结果 `alpha=false`。
- `transparent.png`（2×2 RGBA）：真实 SAF 选择后拒绝；项目 Dataset 数仍为 1。
- `transparent.webp`（含 `ALPH` chunk）：真实 SAF 选择后拒绝；项目 Dataset 数仍为 1。
- 两次拒绝后，Project 前缀对象数保持 5，没有新的可上传对象。

## 残留与清理

- 上传后应用私有目录未发现 `.part`、checkpoint `.state.json` / `.sources.json` 或快照残留。
- 产品删除 Dataset 后，Dataset API 返回 0 条记录，Dataset 前缀对象数为 0。
- 产品删除 Project 后，Project 不再出现在 API 列表，Project 前缀对象数为 0。
- 未创建 TrainingJob，未启动 ECI/GPU。

## 证据

- [设备断言](evidence/2026-11-28/heif-real-e2e/device-probe.txt)：GPS、尺寸、Orientation 和透明通道。
- [最终 OSS 对象元数据](evidence/2026-11-28/heif-real-e2e/final-oss-metadata.json)：MIME、大小和 SHA-256。
- [Dataset READY 状态](evidence/2026-11-28/heif-real-e2e/dataset-ready.json)：数量、大小和 `trainingJob=null`。
- [残留与清理](evidence/2026-11-28/heif-real-e2e/cleanup.txt)：透明输入拒绝、Dataset/Project 删除及对象计数。

证据已脱敏。

## 未覆盖

- 仅覆盖 API35 x86_64 模拟器，不覆盖 OEM、物理设备、其他 Android 版本或缺少系统 HEIF 解码能力的设备。
- 不覆盖 HDR、10-bit、广色域、复杂多帧/附属内容或非 GPS EXIF 保真。
- 不覆盖训练、ECI/GPU、Worker 产物或生产部署。
