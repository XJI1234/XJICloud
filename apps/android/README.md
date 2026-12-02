# 玄境云 Android 客户端

2026-12-02 李成涛分支集成：已合入配套手机认证更新，并修复融合接口未部署时误报模型不存在的提示。注册契约、OCR 审查、266 项 Flutter / 48 项原生 / 79 项后端测试、调试包和真机待验收项见 [本次集成记录](docs/verification/li-chengtao-auth-2026-12-02.md)。

2026-10-27 补充：已修正无 SIM 路径、验证码同排与重建闪烁、已注册手机号提示；应用名称/图标更新，隐私权政策在应用内离线阅读。验收记录见 [认证界面验证](docs/verification/auth-ui-2026-10-27.md)。

2026-10-26 认证更新：手机号注册已与 web2 一致，注册成功自动登录并完善昵称/邮箱/单位；Android 增加阿里云融合认证一键登录/注册与不可用时的图形码+短信路径。后端共用手机号 userId 和现有短信 RAM 配置。配置、当前测试签名、API、验收限制见 [融合认证接入说明](../../docs/ANDROID_FUSION_AUTH.md)。本次未做真实 SIM 运营商 E2E，不把构建或供应商替身测试当作云端认证成功。

状态：2026-10-20，登录会话、工程管理、模型分片/缓存、图片前台上传/任务管理及正式原生 Viewer 已落地，客户端 Phone/Pad 收口及最终代码审查完成。211 项 Flutter 测试通过，真实 SDK 生命周期及隔离本机双账号用户链各在真机通过 1 项。分阶段证据见 [真机矩阵](docs/verification/android-device-matrix.md)、[用户路径](docs/verification/mobile-journey.md) 与 [最终审查](docs/verification/android-final-review.md)。部署 Worker 尚未完成测试任务，完整训练/产物下载 E2E 未通过；其他设备与发行门槛仍按计划保留未验收。

目录名沿用需求 `apps/android`，iOS 平台尚未创建。普通入口提供主页、工程管理、模型查看、我的四个底栏入口与中央上传；图片训练与模型分片是独立流程。正式 Viewer 可打开本机 PLY/SPZ 或工程模型，训练产物保持独立身份，不伪装为工程模型。

工程已从独立工作区迁回当前仓库，后续直接在本目录维护。无需进入 `.codex/worktrees`。

李成涛本机的 WSL 环境、日常命令和 main/ceshi 认证版本差异见 [2026-11-04 本机上手记录](docs/verification/li-chengtao-2026-11-04.md)。该记录不替代真机验收。

## 启动产品入口与 P0 探针

本机使用 Flutter 3.47.7 / Dart 3.13.5 / JDK 21。进入本目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/fetch-native3dgs.ps1
flutter pub get
flutter analyze
flutter test
flutter build apk --debug --target-platform android-arm64 --dart-define=API_BASE_URL=https://cloud.xji.org.cn
flutter run -d <device-id> --dart-define=API_BASE_URL=https://cloud.xji.org.cn

# 独立原生模型探针，不需要登录或网络配置
flutter run -d <device-id> -t lib/main_probe.dart
flutter build apk --debug --target-platform android-arm64 -t lib/main_probe.dart
```

固定 SDK AAR、原文档与许可证已在 vendor 中；下载脚本可重建依赖并校验 ZIP、51 个 manifest 文件和 AAR。原生插件位于 `packages/native3dgs_flutter`，消费 AAR 的打包声明位于 Android app，避免在 Flutter library AAR 中重复嵌套本地 AAR。

`API_BASE_URL` 必须是 HTTPS origin，不含 `/api/v1`；缺失或不合法会显示配置错误。用户最初提供的 HTTPS 8080 端口实测不支持 TLS，已使用同域名可用的 443 HTTPS 认证入口。debug 另允许 loopback HTTP：`--dart-define=API_BASE_URL=http://127.0.0.1:8080` 配合 `adb reverse tcp:8080 tcp:8080`；release 不允许明文。测试账号从外部文件传入 integration test，禁止把该测试 APK 当交付包，普通构建只传 API 地址。

`main_probe.dart` 为“Native3DGS · P0 开发验证”：本机 SAF 文件选择、打开/取消/关闭、相机操作与会话状态。支持性检查在创建引擎前执行；x86_64 模拟器与当前 SDK 不兼容的 16KB 页环境会显示明确原因，不加载引擎。此页不调用云端接口，也不注册产品导航。探针与产品沿用相同 applicationId，安装会替换当前入口。

## 阅读顺序

1. [本地环境及验证记录](docs/ENVIRONMENT.md)
2. [产品范围与 DDD 架构](docs/ARCHITECTURE.md)
3. [Phone / Pad 页面与交互规格](docs/MOBILE_UI.md)
4. [后端复用与协议限制](docs/API_REUSE.md)
5. [Native3DGS 接入规格](docs/NATIVE3DGS.md)
6. [分阶段实施计划](plans/2026-10-19-flutter-mobile.md)

工程规则继续遵循 [TEAM_ENGINEERING](../../docs/TEAM_ENGINEERING.md)。Web2 是功能与视觉参考，禁止改动已弃用的 `apps/web`；融合认证扩展后端仅限 Identity/auth，管理端、Spark 和 Rust 不变。

## 首版范围

- 登录、注册、验证码、会话到期处理。
- 主页、工程增删改查、按账号保存最近 5 个工程。
- 图片多选/目录导入、逻辑归档、OSS 前台上传、服务端训练状态。
- 工程模型管理、PLY/SPZ 分片上传、鉴权下载与账号隔离缓存。
- 本机/云端普通模型查看：Android Native3DGS SDK 0.2.2。
- 我的：账号展示、语言、缓存管理、帮助、退出。

不迁移航线规划、SuperSplat 高级编辑、搜索索引、双屏、其他占位入口；不新增云端搜索、账户编辑、找回密码、推送或计费。

**已确认：** 首版前台上传，切后台暂停，返回核对状态后重试；服务端训练继续。数据集没有补签/续传 API，过期时需要重新提交，详见协议说明。

## 实施门槛

先验证原生渲染桥，再扩展业务界面。开发期 x86_64 模拟器只承担 Flutter UI 与 API 测试；SDK 渲染必须用 Android 10+、arm64、Vulkan 1.1 真机验收。未来 iOS 需 macOS/Xcode 和独立的 iOS 渲染实现；本包 Android AAR 不能直接用于 iOS。

固定 SDK decoder 仅支持 4KB 内存页；16KB 页环境明确拒绝，不宣称 Play 发行就绪。SDK 0.2.2 没有公开背景色设置，真机原生画布实际为白色，Flutter 工具浮层为暗色；这是相对于暗画布设计的已记录偏差，不能通过给不透明 Surface 背后着色修正。截图、持续后台上传、真实训练算法与生产签名发行仍属后续专项。
