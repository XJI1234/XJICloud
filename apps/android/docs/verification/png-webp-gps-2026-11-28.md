# Android PNG/WebP GPS 与透明度验证记录

日期：2026-11-28（Asia/Shanghai）。范围是 Ticket 03 的 PNG/WebP 转 JPEG GPS 保留、无 GPS 不新增、透明 PNG/WebP 拒绝，以及现有 HEIF 行为回归。

## 结论

- API35 x86_64 设备上的真实 `ImageSnapshotWriter.write(...)` 转换通过：PNG/WebP 的经纬度及引用、海拔及引用、GPS 时间/日期逐字段与源一致，输出 Orientation 为 `1`。
- 源无 GPS 的 PNG/WebP 转 JPEG 后仍未新增 GPS。
- 透明 PNG/WebP 继续被拒绝；透明 HEIF 仍转为不透明白底 JPEG。
- 设备测试发现并修复了基线回归：Ticket 02 引入的 `flatten()` 同时作用于 PNG/WebP，会错误接受透明 PNG/WebP。修复仅让 HEIF 走 flatten，PNG/WebP 恢复逐像素不透明校验。
- GPS 生产路径未改动，现有 PNG/WebP 白名单读取、写回和逐字段校验直接通过。
- 同日后续真实 Android SAF → API/OSS → Dataset `READY` E2E 已通过，PNG/WebP 最终对象 GPS、透明输入拒绝和清理结果见 [真实 Upload E2E](heif-real-e2e-2026-11-28.md)。
- 原始 snapshot 轮次未启动 Docker/backend/ECI/GPU；后续 E2E 启动了本地 Docker/backend，未启动 ECI/GPU，未创建 TrainingJob。

## API35 可读 fixture 格式

原 `metadata.png`/`metadata.webp` 的 EXIF 只有普通 EXIF IFD，没有 GPS IFD，因此 API35 `ExifInterface.getLatLong()` 返回 false。新的专用 fixture 使用从已知合成 `gps-exif-identifier.heic` 的 `Exif\0\0` 项中提取的 250-byte TIFF 载荷，直接写入 PNG `eXIf` 和 WebP `EXIF` chunk；载荷以 `49 49 2a 00` 开头，包含 GPS IFD。PNG CRC、WebP RIFF 长度和 chunk padding 已重算。

像素来自原有 12×8 合成测试素材，不是私人图片。provenance 和所有 fixture 哈希也记录在 `android/app/src/androidTest/assets/heif/README.md`。

| Fixture | SHA-256 |
| --- | --- |
| `metadata.png` | `e0492d26a99b3bed7679b110df05b99661ac8cd3b87a0b33bf2f766fb1a2ac6e` |
| `metadata.webp` | `4f6bfe8cb457a7041c074ea736f3866c19c6e8d537298ab139198d87cf7ebda7` |

## API35 仪器测试

设备：`XJICloud_API35`，Android 15/API 35，x86_64，4096-byte 页。直接执行：

```text
adb -s emulator-5554 shell am instrument -w -r \
  com.xjicloud.mobile.test/com.xjicloud.xjicloud_mobile.HeifSnapshotTest

gps-heif: PASS
gps-png: PASS
gps-webp: PASS
static: PASS
static-png-webp: PASS
transparent: PASS
transparent-png-webp: PASS
invalid: PASS
INSTRUMENTATION_CODE: -1
```

PNG/WebP 用例通过生产 snapshot 边界调用 `ImageMetadata.contentType(...)` 和 `ImageSnapshotWriter.write(...)`，并从输出 JPEG 重新读取断言：

- `TAG_GPS_LATITUDE` / `TAG_GPS_LATITUDE_REF` 与源一致。
- `TAG_GPS_LONGITUDE` / `TAG_GPS_LONGITUDE_REF` 与源一致。
- `TAG_GPS_ALTITUDE` / `TAG_GPS_ALTITUDE_REF` 与源一致。
- `TAG_GPS_TIMESTAMP` / `TAG_GPS_DATESTAMP` 与源一致。
- `TAG_ORIENTATION` 为 `1`。

无 GPS 用例从已知合成 `no-gps.heic` 用平台 `Bitmap.compress()` 生成 PNG/WebP，转换后 `getLatLong()` 为 false，JPEG 尺寸保持 451×461。透明用例用平台内存合成的 2×2 ARGB 位图生成 PNG/WebP，`ImageSnapshotWriter.write(...)` 均抛 `IllegalArgumentException`。

## 自动化与构建

所有 Gradle 命令使用 JDK 21、`--no-daemon --max-workers=2 -Xmx2g`，严格串行执行。

```text
./gradlew :app:testDebugUnitTest -Ptarget-platform=android-x64 \
  --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs='-Xmx2g -XX:MaxMetaspaceSize=1g'
→ BUILD SUCCESSFUL, 10 tests, 0 failures

flutter analyze
→ No issues found

flutter test
→ 281 tests passed

./gradlew :app:assembleDebug :app:assembleDebugAndroidTest \
  -Ptarget-platform=android-x64 --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs='-Xmx2g -XX:MaxMetaspaceSize=1g'
→ BUILD SUCCESSFUL

flutter build apk --debug --target-platform android-arm64
→ BUILD SUCCESSFUL
```

- x64 debug APK SHA-256：`a5dae6453de2a34f7d18563e053013a1515bedca7538029f8e672353b8847dee`；ABI 仅 `x86_64`。
- x64 test APK SHA-256：`e55ded1f05e2dbfc235f686ce227f54e1ce4b1b2a9bbc6d27a5ef41a5077389f`。
- arm64 debug APK SHA-256：`0736aa934eba69325c4f7778a46f01c5a73ac276b06128a3715f90440716c6e4`；ABI 仅 `arm64-v8a`。
- Flutter 全量套件包含归档、manifest、checkpoint 和任务流程回归；真实 Upload E2E 由同日后续设备验收单独执行。

## 被测提交

- Integration base：`fc60153a56977195dd198e247de5e20aa7546fe0`
- Ticket implementation：`876b4cb`

## 未覆盖

- 本记录的 snapshot 轮次不重复展开真实 SAF/Upload；后续设备 E2E 见 [真实 Upload E2E](heif-real-e2e-2026-11-28.md)。
- 未测试其他 API 版本、OEM 设备或缺少平台 HEIF 解码器的设备。
- 不承诺 HDR、10-bit、广色域、复杂多帧/附属内容或非 GPS EXIF 保真；HEIF 透明只承诺不保留 alpha。
- 后续 E2E 未启动 ECI/GPU，未创建 TrainingJob。
