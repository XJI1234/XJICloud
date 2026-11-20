# WSL2 Flutter / Android 构建环境记录

日期：2026-11-11（Asia/Shanghai）。本记录只补充 WSL2 Ubuntu 24.04 下的用户级 Flutter/Android 构建环境，不改 `apps/android` 工程代码与 Gradle 配置，也不改写 Windows 侧的 [ENVIRONMENT.md](../ENVIRONMENT.md)。安装全部在 `$HOME`（`/home/YLiF4`）下完成，未使用 sudo/apt，未修改系统配置。

## 1. 结论

| 检查 | 结果 |
|---|---|
| Flutter | stable **3.47.7**，Dart **3.13.5**（满足 `pubspec.yaml` 的 `sdk: ^3.13.5`），revision `abaf9c5237` |
| JDK | Temurin **21.0.13+9**，位于 `/home/YLiF4/.local/jdk21` |
| Android SDK | platform-tools 37.0.1、platforms;android-36（revision 2）、build-tools;36.0.0；构建实际要求时自动补装 platforms;android-35、NDK 28.2.13676358、CMake 3.22.1 |
| `flutter doctor -v` | Flutter 与 Android toolchain 通过，`All Android licenses accepted`；Chrome、Linux desktop、网络探测为预期缺项，不影响 Android |
| `flutter pub get` | 通过（19 个包有可升级版本但受约束限制，未升级） |
| `flutter build apk --debug --target-platform android-arm64` | 通过；APK 仅含 arm64-v8a，SHA-256 `8ff3572d6148eec879b35b16c706ce43c5faceade6aad8155b666408774ff15c` |
| 仓库跟踪文件 | 未修改；`git status` 与任务开始时一致（仅任务前已存在的 `.gitignore` 修改与未跟踪的 `plans/2026-11-11-training-cloud-status.md`） |

Flutter 版本核对：官方 `releases_linux.json` 中 3.47.6 起满足 Dart ^3.13.5；3.47.7（Dart 3.13.5）存在并按要求选用，与 Windows 侧既有基线一致。未用非官方镜像。

## 2. 安装位置与版本

| 组件 | 版本 | 路径 | 来源与校验 |
|---|---|---|---|
| Flutter SDK | 3.47.7（Dart 3.13.5，DevTools 2.60.0） | `/home/YLiF4/flutter` | `https://storage.googleapis.com/flutter_infra_release/releases/stable/linux/flutter_linux_3.47.7-stable.tar.xz`，1,578,092,224 字节，SHA-256 `af7455f540df951184c7953fbe3cf884766e7541dacf8571f9f582db03dd6230` |
| JDK | Temurin 21.0.13+9（LTS） | `/home/YLiF4/.local/jdk21` | `https://api.adoptium.net/v3/binary/latest/21/ga/linux/x64/jdk/hotspot/normal/eclipse`（跳转 GitHub `jdk-21.0.13+9`），207,858,352 字节，SHA-256 `d7f5d5cf865a2902b70ff549b97586a7d3f234e016f041ab447ea740c7d66d1c` |
| Command-line tools | 23.0（Android CLI 1.1.16717390） | `/home/YLiF4/Android/Sdk/cmdline-tools/latest` | `https://dl.google.com/android/repository/commandlinetools-linux-16111833_latest.zip`，181,052,239 字节，SHA-256 `0877a1d048fe4a24efe2eff536ca4223f7adeb58648bb81909d33c446918cfa8` |
| Android SDK 包 | platform-tools 37.0.1、platforms;android-36（rev 2）、platforms;android-35（rev 2）、build-tools;36.0.0、NDK 28.2.13676358、CMake 3.22.1 | `/home/YLiF4/Android/Sdk` | sdkmanager / Flutter Gradle 插件自动安装；licenses 见 `/home/YLiF4/Android/Sdk/licenses/android-sdk-license` |
| Gradle 分发 | 9.3.1（工程既有版本，未改） | `/home/YLiF4/.gradle/wrapper/dists/gradle-9.3.1-bin/23ovyewtku6u96viwx3xl3oks` | `https://services.gradle.org/distributions/gradle-9.3.1-bin.zip`，137,037,885 字节 |

磁盘占用参考：Flutter 2.3 GB、Android SDK 2.9 GB、`~/.gradle` 2.9 GB、`~/.pub-cache` 650 MB；下载归档在 `~/.cache/t2-downloads`（1.8 GB，可删除）。Flutter 配置写在 `~/.config/flutter/settings`：

```json
{
  "android-sdk": "/home/YLiF4/Android/Sdk",
  "jdk-dir": "/home/YLiF4/.local/jdk21"
}
```

## 3. 安装步骤（实际执行）

1. **Flutter**：下载官方 stable 归档，校验 SHA-256 后解压到 `$HOME`。
2. **JDK 21**：从 Adoptium API 下载 Temurin 21 tar.gz，校验 SHA-256 后解压到 `$HOME/.local/jdk21`。
3. **Android command-line tools**：从 dl.google.com 下载 zip。系统没有 `unzip`，用 Python 标准库解压（zipfile 不保留执行位），再 `chmod +x`；放成 `<sdk>/cmdline-tools/latest` 的标准布局。
4. **Flutter 配置**：`flutter config --android-sdk /home/YLiF4/Android/Sdk --jdk-dir /home/YLiF4/.local/jdk21`。
5. **SDK 包**：`android sdk install platform-tools platforms/android-36 build-tools/36.0.0`（cmdline-tools 23.0 的 `sdkmanager` 已是 `android` CLI 的兼容入口，首次运行会自举下载 CLI；`--licenses` 已变为空操作，许可由安装流程自动接受）。
6. **引擎预缓存**：`flutter precache --android`，engine artifacts 覆盖 android-arm/arm64/x64 等目录。
7. **依赖解析**：在 `apps/android` 执行 `flutter pub get`。
8. **构建验证**：`flutter build apk --debug --target-platform android-arm64`。Flutter Gradle 插件在构建中经 sdkmanager 自动补装 NDK 28.2.13676358、CMake 3.22.1 和 platforms;android-35（均接受官方许可），符合“仅在构建实际要求时安装 NDK”。

关键命令（省略 Flutter 归档/NDK 的具体下载 URL，见上表）：

```bash
curl -fL -C - -o ~/.cache/t2-downloads/flutter_linux_3.47.7-stable.tar.xz \
  https://storage.googleapis.com/flutter_infra_release/releases/stable/linux/flutter_linux_3.47.7-stable.tar.xz
sha256sum -c <<< "af7455f540df951184c7953fbe3cf884766e7541dacf8571f9f582db03dd6230  $HOME/.cache/t2-downloads/flutter_linux_3.47.7-stable.tar.xz"
tar -xJf ~/.cache/t2-downloads/flutter_linux_3.47.7-stable.tar.xz -C "$HOME"

mkdir -p "$HOME/.local/jdk21"
tar -xzf ~/.cache/t2-downloads/OpenJDK21U-jdk_x64_linux_hotspot_21.0.13_9.tar.gz \
  -C "$HOME/.local/jdk21" --strip-components=1

python3 -c "import zipfile; zipfile.ZipFile('/tmp/commandlinetools-linux-16111833_latest.zip').extractall('/tmp/cmdline-tools-extract')"
mkdir -p "$HOME/Android/Sdk/cmdline-tools"
mv /tmp/cmdline-tools-extract/cmdline-tools "$HOME/Android/Sdk/cmdline-tools/latest"
chmod +x "$HOME/Android/Sdk"/cmdline-tools/latest/bin/*

export JAVA_HOME="$HOME/.local/jdk21"
export PATH="$HOME/flutter/bin:$JAVA_HOME/bin:$HOME/Android/Sdk/cmdline-tools/latest/bin:$PATH"
flutter config --android-sdk "$HOME/Android/Sdk" --jdk-dir "$JAVA_HOME"
android sdk install platform-tools platforms/android-36 build-tools/36.0.0
flutter precache --android
cd apps/android && flutter pub get
flutter build apk --debug --target-platform android-arm64
```

## 4. 验证证据

### 4.1 版本

```text
$ flutter --version
Flutter 3.47.7 • channel stable • https://github.com/flutter/flutter.git
Framework • revision abaf9c5237 (5 weeks ago) • 2026-10-08 09:51:21 -0700
Engine • hash d8a2d6c768c334d53e16277f837970ffa1e2de81 (revision deb287481e) (1 months ago) • 2026-10-07 17:09:12.000Z
Tools • Dart 3.13.5 • DevTools 2.60.0
```

### 4.2 `flutter doctor -v`（未设置代理环境变量的本机常态）

```text
[✓] Flutter (Channel stable, 3.47.7, on Ubuntu 24.04.4 LTS 6.18.33.2-microsoft-standard-WSL2, locale C.UTF-8) [138ms]
    • Flutter version 3.47.7 on channel stable at /home/YLiF4/flutter
    • Upstream repository https://github.com/flutter/flutter.git
    • Framework revision abaf9c5237 (5 weeks ago), 2026-10-08 09:51:21 -0700
    • Engine revision deb287481e
    • Dart version 3.13.5
    • DevTools version 2.60.0
    • Feature flags: enable-web, enable-linux-desktop, enable-macos-desktop, enable-windows-desktop, enable-android, enable-ios, cli-animations, enable-native-assets, enable-record-use, enable-swift-package-manager, omit-legacy-version-file, enable-lldb-debugging, enable-uiscene-migration

[✓] Android toolchain - develop for Android devices (Android SDK version 36.0.0) [361ms]
    • Android SDK at /home/YLiF4/Android/Sdk
    • Emulator version unknown
    • Platform android-36, build-tools 36.0.0
    • ANDROID_HOME = /home/YLiF4/Android/Sdk
    • ANDROID_SDK_ROOT = /home/YLiF4/Android/Sdk
    • Java binary at: /home/YLiF4/.local/jdk21/bin/java
      This JDK is specified in your Flutter configuration.
      To change the current JDK, run: `flutter config --jdk-dir="path/to/jdk"`.
    • Java version OpenJDK Runtime Environment Temurin-21.0.13+9 (build 21.0.13+9-LTS)
    • All Android licenses accepted.

[✗] Chrome - develop for the web (Cannot find Chrome executable at google-chrome) [186ms]
    ! Cannot find Chrome. Try setting CHROME_EXECUTABLE to a Chrome executable.

[✗] Linux toolchain - develop for Linux desktop [266ms]
    ✗ clang++ is required for Linux development.
      It is likely available from your distribution (e.g.: apt install clang), or can be downloaded from https://releases.llvm.org/
    ✗ CMake is required for Linux development.
      It is likely available from your distribution (e.g.: apt install cmake), or can be downloaded from https://cmake.org/download/
    ✗ ninja is required for Linux development.
      It is likely available from your distribution (e.g.: apt install ninja-build), or can be downloaded from https://github.com/ninja-build/ninja/releases
    ✗ pkg-config is required for Linux development.
      It is likely available from your distribution (e.g.: apt install pkg-config), or can be downloaded from https://www.freedesktop.org/wiki/Software/pkg-config/

[✓] Connected device (1 available) [279ms]
    • Linux (desktop) • linux • linux-x64 • Ubuntu 24.04.4 LTS 6.18.33.2-microsoft-standard-WSL2

[!] Network resources [135.0s]
    ✗ A network error occurred while checking "https://maven.google.com/": Connection failed

! Doctor found issues in 3 categories.
```

Chrome 与 Linux desktop 与 Android 目标无关；网络探测失败是本机 WSL 出网限制（见 §5），不代表 Android 依赖不可达：实际 pub 与 Gradle 依赖在验证构建中均成功获取。设置代理环境变量后 doctor 的网络项为✓，且会多出一条 `Proxy Configuration` 提示（`NO_PROXY` 不含 `::1`），属代理配置提示。

### 4.3 `flutter pub get`

在 `apps/android` 执行成功，输出 `Got dependencies!`；19 个包有更新但被依赖约束限制，未改动 `pubspec.yaml`/`pubspec.lock`。

### 4.4 `flutter build apk --debug --target-platform android-arm64`

- 首次构建 `874.7s`（包含 Gradle 分发、AGP/Kotlin/Flutter 依赖、NDK、CMake、platform 35 的下载），输出 `✓ Built build/app/outputs/flutter-apk/app-debug.apk`。
- APK：114,950,695 字节，SHA-256 `8ff3572d6148eec879b35b16c706ce43c5faceade6aad8155b666408774ff15c`。
- APK 内 ABI 目录只有 `arm64-v8a`，包含 `libflutter.so`、`libc++_shared.so`、`libgs_android_decoder.so`、`libdartjni.so`、`libdatastore_shared_counter.so`、`libVkLayer_khronos_validation.so`。
- 复制性验证：删除临时用户级 Gradle 代理配置、`gradlew --stop` 清掉 daemon、不设置任何代理环境变量后再构建，`46.9s` 通过且 APK SHA-256 相同。说明缓存已热，后续 `flutter build apk` 不依赖本次临时网络绕过。
- 构建告警（工程既有，不在本任务修复范围）：`native3dgs_flutter` 仍应用 KGP，Flutter 提示未来版本会失败（与 [P0 记录](p0.md) 一致）；cmdline-tools 23.0 产生 SDK XML 版本 4 的提示（`This version only understands SDK XML versions up to 3`），仅为告警。
- Flutter 生成 `apps/android/android/local.properties`（`flutter.sdk`/`sdk.dir`），已被 `android/.gitignore` 忽略；`apps/android/build/` 同样被忽略，未提交任何生成物。

## 5. 网络限制与绕过

- WSL 直连官方下载源实测很慢：`storage.googleapis.com` 约 20–410 KB/s，GitHub release 资产约 27 KB/s；Flutter 归档 1.58 GB，直连不可行。
- Windows 主机配置了 `127.0.0.1:7897` HTTP 代理（WSL 启动提示“检测到 localhost 代理配置，但未镜像到 WSL”）。WSL NAT 模式不能直接访问该 localhost 代理。
- 本次绕过（仅下载用，不是镜像、不破解许可）：在 Windows 用自带 Node.js 起临时 HTTP CONNECT 中继（监听 `0.0.0.0:18089`，转发到 `127.0.0.1:7897`），WSL 侧设置 `http_proxy=http://<Windows宿主IP>:18089`。宿主 IP 用 `ip route show default` 取得，本次为 `172.23.208.1`（重启后可能变化）。实测下载 2.5–3.5 MB/s。
- Gradle：用同一中继把 `gradle-9.3.1-bin.zip` 预放到位；首次验证构建临时写了 `~/.gradle/gradle.properties` 的 `systemProp.http(s).proxyHost/Port` 以拉取依赖，**构建完成后已删除**。第二次无代理构建证明依赖已缓存，正常构建不需要代理。
- 后续如需新增 pub/Gradle 依赖，可临时复用中继并再次设置代理；中继脚本是约 20 行 Node，未写入仓库，不随环境持久化。
- 系统无 `unzip`；cmdline-tools 用 `python3` 的 `zipfile` 解压后补执行位。
- cmdline-tools 23.0 的 `sdkmanager --version` 首次运行会自举下载 Android CLI，无代理时会长时间无输出；有代理后成功，`android --version` 为 `1.1.16717390`。

## 6. 使用方式

```bash
export JAVA_HOME="$HOME/.local/jdk21"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$HOME/flutter/bin:$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
cd apps/android
flutter analyze
flutter test
flutter build apk --debug --target-platform android-arm64
```

本机没有把 SDK/JDK 绝对路径写进 Gradle 或工程配置；Flutter 的 SDK/JDK 选择在用户级 `~/.config/flutter/settings`，机器相关的 `local.properties` 保持被忽略。

资源注意：WSL 分配约 7.6 GB 内存，工程 `android/gradle.properties` 固定 `-Xmx8G`、`MaxMetaspaceSize=4G`；本次构建 Gradle daemon RSS 约 1.4 GB，未 OOM，但并行构建时需要留意。

## 7. 未做与边界

- 未安装 Android Studio、emulator 或 system image，未连接真机；本记录不含设备/E2E 证据。
- 本任务只验证环境：未运行 `flutter analyze`、`flutter test`（留给后续任务）。
- 未修改后端、8081、web2 或任何工程跟踪文件；未记录任何密钥。
