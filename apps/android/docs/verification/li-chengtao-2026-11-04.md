# 李成涛 Android 首次检查与本机使用

日期：2026-11-04（Asia/Shanghai）。只记录李成涛本机结果，不沿用其他维护者的真机证据。

## 代码基线与 Git

唯一 checkout：WSL Ubuntu-22.04 的 /home/li/XJICloud；日常分支 li-chengtao。

按用户确认采用最新 origin/main 2c4e7c310efbd2da963e6216e8b4583a904c2780。旧任务 3684e015d53751863e858c66b639793ff611b180 保存在本地 backup/li-chengtao-before-android-20261104。b0dfa65 合并提交保留旧历史，文件树与 main 一致；origin/li-chengtao 仍是当前分支的祖先，以后不需要为本次基线整理强推。本轮没有 push。

原有未跟踪文件保留。start-*.sh、安装包和本机临时文件用 .git/info/exclude 本地排除，不提交。

## 登录版本差异

截至本次 fetch，main 尚未包含学长描述的两条手机认证路径：

- Android 仍使用 username/password 登录，注册请求发送 username/password/displayName/captchaKey/captchaCode。
- main 后端注册已经要求 phone/password/smsChallengeId/smsCode，注册契约不一致。Flutter fake/Widget 测试通过不能证明生产注册可用。
- origin/ceshi 比 main 多 50777106（后端融合认证）和 2f8fdf19（Android 手机认证、隐私政策和品牌更新）。后者已有融合 SDK 桥和短信注册。
- 本次按用户选择不纳入 ceshi，也不重写学长已有功能。先由维护者合入 main，再同步验证认证链路。

可向学长转述：

> 我已按要求以最新 main 开始，目前是 2c4e7c31。一键登录和短信注册仍在 ceshi 的 50777106、2f8fdf19，尚未合入 main。请先将这两笔认证更新合入 main，我再基于 main 调试，避免重复实现和测试旧版本。

## 本机工具

- WSL Flutter 3.47.9 / Dart 3.13.7：/home/li/develop/flutter。
- WSL Temurin JDK 21.0.13：/home/li/develop/jdk-21.0.13+9；Flutter 固定使用它，系统 Java 17 保留。
- WSL Android SDK：/home/li/Android/Sdk；platform 36/35、build-tools 36.0.0、NDK 28.2.13676358、CMake 3.22.1、platform-tools。
- Windows Android Studio 2026.2.2.8：从校验通过的官方发行包解压至用户目录，桌面有快捷方式；尚未验收 IDE 到 WSL 工程的调试链路。
- Windows ADB 37.0.1：用户 LocalAppData 的 Android/Sdk/platform-tools；新终端已加入 PATH。
- Flutter/JDK 使用官方 SHA-256、Android 工具/NDK 使用官方仓库校验信息。不将 SDK、安装包和密钥提交到仓库。

本机助手 /home/li/.config/xjicloud/android-env.sh 不在 Git 中，仅显式 source 时改变当前终端 JAVA_HOME。WSL bash PATH 已添加 Flutter/ADB，没有全局替换 Java。

## 平时如何验证

在 Windows PowerShell 中进入 WSL：

~~~powershell
wsl.exe -d Ubuntu-22.04 --cd /home/li/XJICloud/apps/android
~~~

接着在 Linux 终端执行：

~~~bash
source /home/li/.config/xjicloud/android-env.sh
flutter pub get --enforce-lockfile
flutter analyze --no-pub
flutter test --no-pub
flutter build apk --debug --target-platform android-arm64 --dart-define=API_BASE_URL=https://cloud.xji.org.cn
~~~

直接使用云端后端，不需要先运行原来网站的三个 start-*.sh。API 地址通过构建参数传入，账号/密钥不能写入 dart-define。

成功构建的 APK 位于 apps/android/build/app/outputs/flutter-apk/app-debug.apk；build 被忽略，不提交 APK。此包用于调试，不代表可上架。

## 有手机以后

原生查看器需要 Android 10+、arm64、4KB 页、Vulkan 1.1。固定模型 SDK 不支持 x86_64 渲染或 16KB 页；模拟器 UI 结果不能代替模型引擎验收。

使用可传输数据的 USB 线，打开手机开发者选项、USB 调试，解锁后允许电脑。在新的 Windows PowerShell 执行：

~~~powershell
adb devices -l
~~~

状态为 device 才表示已授权；unauthorized 需要在手机上确认。仅连接一台设备时安装同一 WSL checkout 的 APK：

~~~powershell
adb install -r '\\wsl.localhost\Ubuntu-22.04\home\li\XJICloud\apps\android\build\app\outputs\flutter-apk\app-debug.apk'
~~~

多设备使用 adb -s 设备序列号 install -r。若与已安装 App 签名冲突，不要自动卸载清空用户资料，应先确认数据处理方式。

目前没有真机或已启动的 Android 模拟器。Windows Studio 的 Flutter 插件、模拟器启动、WSL 到设备的热重载链路均未验收，不能称为完整 IDE 调试就绪。

## 实际验证

- flutter pub get --enforce-lockfile：通过，保留原锁文件和业务依赖。
- flutter analyze --no-pub：通过，无问题。
- flutter test --no-pub --reporter expanded：223 项通过，包含已有 Phone/Pad、横屏、大字号、键盘和导航测试。
- flutter build apk --debug --no-pub --target-platform android-arm64 --dart-define=API_BASE_URL=https://cloud.xji.org.cn：成功。APK 为 114987747 字节，包名 com.xjicloud.mobile，minSdk 29、targetSdk 36；只包含 arm64-v8a，并确认 Flutter 与原生模型 decoder 入包。SHA-256：aa2e402f6c52433ff7506529c6905536c53d7f4e4cb04e3ee05f99b71473b655。
- 构建沿用现有 Kotlin 插件兼容设置；Flutter 提示未来版本需要迁移 Built-in Kotlin，另有 SDK XML 版本提示，本次实际构建成功，不顺手升级工程。
- ./gradlew :app:testDebugUnitTest :native3dgs_flutter:testDebugUnitTest --console=plain：通过；宿主 6 项、原生插件 28 项，XML 确认 failures/errors/skipped 均为 0。未做仪器测试或设备 E2E。
- flutter doctor -v：首次网络超时后复查完成，Flutter、Android toolchain（许可已接受）、Network resources 通过；Chrome 和 Linux 桌面工具链缺失，与 Android 构建目标无关，不宣称 doctor 全绿。
- Windows adb version、adb devices -l：可运行，设备列表为空。
- 线上首页和 need-captcha 只读探测均 HTTP 200，后者 success=true；未做生产登录联调。
- 没有发送短信、创建/删除生产数据、实际上传图片构建模型或做真机渲染 E2E。
- 本阶段完成环境与基线检查，尚未修改产品界面。

## Code Review

范围是基线整理与本机验证说明。核实 main 文件树、旧远端祖先关系、备份和本地文件保留；新增说明不含密钥，不把 fake/Widget 测试当生产或设备验收。登录版本差异、IDE、真机、发行检查保持明确未通过状态。
