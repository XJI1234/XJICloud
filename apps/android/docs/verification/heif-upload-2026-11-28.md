# Android HEIF Upload 验证记录

日期：2026-11-28（Asia/Shanghai）。范围是 Ticket 02 的 Android 静态 HEIF 转换、GPS、方向、透明背景、序列/损坏拒绝和归档行为。

## 结论

- API35 x86_64 设备仪器测试通过：HEIF GPS、无 GPS 静态图、透明图、序列/截断拒绝共 4 项。
- Kotlin 单测 10 项、Flutter 测试 281 项、`flutter analyze`、x64 debug APK/测试 APK 构建和 arm64 debug APK 构建通过。
- 真实 Android Upload 到 Dataset `READY` 及最终 OSS 对象读取本轮未执行；用户明确决定本轮不测 E2E。
- PNG/WebP 的 GPS 保留仍属 Ticket 03。当前 API35 `ExifInterface.getLatLong()` 读不到两个现成 fixture 的 GPS，未将该项算作 HEIF 通过证据。
- 未新增运行时依赖，未启动 ECI/GPU，未创建 TrainingJob。

## 被测代码

- Integration base：`4d805873c3e50d267ca99abc3a3ed8ddc1ef2024`
- Ticket implementation：`f9256ce034396c696f65dca276efb15d22732770`
- 仪器测试修复：`4b750edfa20850fb9a9c997f3c1d25d053370783`
- GPS 白名单补齐：`6ec54bd`

## API35 仪器测试

设备：`XJICloud_API35`，Android 15/API 35，x86_64，4096-byte 页。

```text
adb shell am instrument -w -r \
  com.xjicloud.mobile.test/com.xjicloud.xjicloud_mobile.HeifSnapshotTest

gps-heif: PASS
static: PASS
transparent: PASS
invalid: PASS
INSTRUMENTATION_CODE: -1
```

覆盖内容：

- 标准 GPS 字段从 HEIF 写入 JPEG，输出 Orientation 为 `1`。
- 无 GPS HEIF 输出 JPEG，尺寸为 451×461，不新增 GPS。
- 透明 HEIF 输出 512×512 不透明白底 JPEG。
- 序列 HEIF 和截断 HEIF 均被拒绝。

初次运行失败是测试直接把 `image/heic` 传给只接受规范化类型的 `ImageSnapshotWriter`，而生产路径会先经 `ImageMetadata.contentType()` 归一化为 `image/heif`。修复让测试走同一路径，并保留失败堆栈诊断；这不是设备解码缺陷。

## 自动化与构建

```text
flutter analyze
→ No issues found

flutter test
→ 281 tests passed

gradle -p apps/android/android :app:testDebugUnitTest \
  -Ptarget-platform=android-x64 --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs='-Xmx2g -XX:MaxMetaspaceSize=1g'
→ BUILD SUCCESSFUL, 10 tests, 0 failures

flutter build apk --debug --target-platform android-x64
gradle ... :app:assembleDebug :app:assembleDebugAndroidTest
→ passed

flutter build apk --debug --target-platform android-arm64
→ passed, APK ABI arm64-v8a
```

`connectedDebugAndroidTest` 会把本 Ticket 的自定义 `Instrumentation` 报成 “0 tests / Instrumentation did not complete”；因此设备证据使用直接 `am instrument`，不把 Gradle 汇总结果当作测试通过。

## 未覆盖

- 真实 SAF 选择、Android Upload、Dataset `READY` 和最终 OSS JPEG 读取未执行。
- 因此未在本轮独立确认最终对象 GPS、Orientation、图片尺寸、透明背景和清理结果；snapshot 边界已由设备仪器测试覆盖。
- 未测试其他 Android 版本、OEM 设备或缺少平台 HEIF 解码器的设备。
- PNG/WebP GPS 行为留给 Ticket 03，不纳入本次结论。

## 独立 Code Review

GPT Sol high 审查范围 `4d80587..codex/heif-ticket-02-fix`，未发现 High/Critical 问题；发现 Medium：GPS 白名单未包含 `GPSProcessingMethod` 和 `GPSAreaInformation`。用户确认后已补齐，commit `6ec54bd`。

精确白名单单测通过，现有读取、写回和逐字段校验循环会自动覆盖这两个标签。现有追踪 fixture 不含这两个字段，因此本条不为它们声称设备级逐字段回环证据。
