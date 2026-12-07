# Android 图片转码上传验收记录

验收日期：2026-11-27（Asia/Shanghai）

## 结论

Android 模拟器通过本地 backend 和阿里云 OSS 完成了一次 JPG、PNG、WebP 混合 Upload：

- JPG 原字节保持不变。
- PNG 和 WebP 在 Android 私有快照中转换为真实 JPEG。
- Dataset 与 manifest 使用 `XXXX.jpg` 和 `image/jpeg`。
- Dataset 进入 `READY`，没有创建 TrainingJob。
- 验收后已通过现有删除路径清理测试 Dataset 和 OSS 前缀。
- 未启动新的 ECI/GPU 训练，未测试 HEIF。

## 输入

| 源文件 | 源大小 | 类型 | 结果大小 | 结果 SHA-256 |
| --- | ---: | --- | ---: | --- |
| `logo.jpg` | 26,165 B | JPG | 26,165 B | `b312dbf20a574c6f9e8faf76101899597612486c6c698d2648d9d36e62659f47` |
| `opaque.webp` | 930 B | WebP | 940 B | `31342ca56c4855a5dd05fde899b3a2aeed4e6b8fecb8592a1b633cfe438dcaf1` |
| `p1-pad-login.png` | 90,437 B | PNG | 120,548 B | `30ef8236af0d3c0677926b9eb3472144a56f7755acff1ac21719188aa701758f` |

JPG 输出哈希与源文件哈希一致。PNG 和 WebP 输出均以 JPEG 标记 `ff d8 ff` 开头。

`header.webp` 候选被客户端拒绝，没有进入 Upload；成功 WebP 路径使用仓库中的不透明 `metadata.webp` fixture。

另外使用 16 B 的截断 PNG 验证了解码失败路径：客户端返回 Dataset 校验错误，私有图片目录没有残留快照。

## Dataset 与 manifest

测试 Dataset：

- ID：`eeaacc4e-3dfc-42e8-a6cd-4a0b3bac8ad1`
- 名称：`Android-Transcode2117`
- 状态：`READY`
- 图片数量：3
- 图片总大小：147,653 B
- TrainingJob：无

云端 manifest：

```json
{"version":1,"imageCount":3,"files":[{"archivedName":"0001.jpg","originalName":"logo.jpg","contentType":"image/jpeg","sizeBytes":26165},{"archivedName":"0002.jpg","originalName":"opaque.webp","contentType":"image/jpeg","sizeBytes":940},{"archivedName":"0003.jpg","originalName":"p1-pad-login.png","contentType":"image/jpeg","sizeBytes":120548}]}
```

云端对象：

| 对象 | Content-Type | 大小 | JPEG 标记 | 与本地快照哈希一致 |
| --- | --- | ---: | --- | --- |
| `0001.jpg` | `image/jpeg` | 26,165 B | `ff d8 ff` | 是 |
| `0002.jpg` | `image/jpeg` | 940 B | `ff d8 ff` | 是 |
| `0003.jpg` | `image/jpeg` | 120,548 B | `ff d8 ff` | 是 |
| `manifest.json` | `application/json` | 345 B | JSON | 是 |

## 清理

- 删除后 Dataset 列表不再包含测试 ID。
- 测试 Dataset 的 OSS 前缀对象数为 0。
- 本地私有图片快照和 Upload checkpoint 已清空。

## 自动化验证

- `flutter analyze`：通过。
- `flutter test`：279 项通过。
- `flutter build apk --debug --target-platform android-x64 --dart-define=API_BASE_URL=http://10.0.2.2:8080`：通过。
- `ImageMetadataTest`：3 项通过（使用 Kotlin 编译器对已构建 debug class 单独编译并由 JUnit 运行；Gradle `testDebugUnitTest` 在 `compileDebugKotlin` 阶段超时）。
- `VITEST_MAX_THREADS=1 pnpm test:web2`：60 个测试文件、327 项通过。
- 默认并行 `pnpm test:web2` 在无关的 Editor/Model Asset 测试上出现 5 秒超时；同一用例单独运行通过。串行完整套件通过。

完整截图、UI dump、快照哈希、OSS 下载副本和清理检查保存在本地忽略目录：`.scratch/android-image-transcoding/evidence/`。

## 范围说明

- 未测试 HEIF。
- 未启动新的 ECI/GPU 训练。
- 未修改 Web2、backend、ECI Manager 或部署配置。
- Android SDK 渲染不在本记录范围内。
