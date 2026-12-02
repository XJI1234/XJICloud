# 2026-12-02 Android 手机认证集成与 OCR 审查

## 本次集成

工作区为 WSL Ubuntu-22.04 的 /home/li/XJICloud，分支 li-chengtao。以原 HEAD 05837e8 为审查基线，将 origin/ceshi 的两笔配套更新合入当前分支，保留学长原提交及作者：

- 50777106：后端融合手机号认证，复用 PNVS RAM 凭据。
- 2f8fdf19：Android 手机号注册、资料完善、融合认证桥、隐私政策与玄境云品牌。

2026-12-02 fetch 核实 origin/main 仍为 2c4e7c31，origin/ceshi 为 2f8fdf19。两分支的认证差异在本工作分支中完成集成，不修改 main，不自动部署线上。原有本机说明与未跟踪文件保留。

解决的问题：旧 APK 向 /api/v1/auth/register 提交 username/displayName/图形码，后端已要求 phone/password/smsChallengeId/smsCode。集成后手动注册使用后端现有短信凭据契约，注册响应自动激活会话，再完成昵称、邮箱和单位。密码登录保留。

## OCR 流程与审查范围

使用仓库 .agents/skills/open-code-review-delegate/SKILL.md 的 delegation 模式。OCR 只解析文件与规则，实际审查由当前 Agent 按解析出的规则执行，不声称外部 LLM 或独立审查者已经审过。

实际执行：

~~~bash
ocr delegate preview --exclude ".cursor/rules/li-chengtao-context.mdc,docs/MISSION_OPS_HANDOFF.md,testdata/**"
ocr delegate rule <preview返回的全部65个可审文件>
git diff HEAD -- <本次文件>
git diff --check HEAD
~~~

最初集成差异为 87 个文件。OCR 解析出 65 个可审文件；默认跳过的 Markdown、ARB、ProGuard、部分测试和二进制另行人工检查，固定 AAR 通过 SHA-256 校验并检查 APK 实际 JNI。未将本地交接说明、个人规则、testdata 或构建产物混入提交。

重点核对：注册字段、短信发送/重发和手机号变化竞态、密码校验、未完善资料时的路由及业务访问门槛、会话持久化/退出竞争、隐私同意前不初始化 SDK、原生取消/超时/销毁释放、后端只信任供应商 PASS 号码、防重放/限流、错误脱敏、DDD 边界和既有密码登录回归。

## 审查发现与修复

1. Medium，错误提示：融合认证接口尚未部署时，HTTP 404 映射到共享 not_found，最终在登录页显示模型不存在，误导用户。修正 AuthController._fallback，仅在融合认证回退处将 not_found 转成 fusion_unavailable，其他网络/服务端错误保持原语义。新增 init/login 两个 404 回归场景，确认修改前均失败、修复后通过；同时检查未激活会话、回退图形码+短信注册以及原生会话释放。

~~~json
{"path": "apps/android/lib/features/identity/presentation/auth_controller.dart", "start_line": 293, "category": "bug", "severity": "medium", "content": "已修复：融合 init/login 返回404时，不再显示模型不存在；回退手机号注册并提示一键认证不可用。"}
~~~

2. Medium，部署说明：原说明将另一台电脑的 debug 签名表述为当前测试包签名，可能导致李成涛构建的 APK 无法通过运营商方案校验。使用 apksigner 核实本机构建指纹，将两份说明区分为历史原维护者指纹与本机指纹，配置示例改为必须替换的占位值。未修改阿里云方案、线上配置或提交签名私钥。

~~~json
{"path": "docs/ANDROID_FUSION_AUTH.md", "category": "documentation", "severity": "medium", "content": "已修复：登记实际安装APK的证书MD5，明确不同电脑debug签名差异，避免照抄其他维护者指纹。"}
~~~

结论：以上 2 项 Medium 已处理；本次审查未发现未解决的 High/Critical。真实短信与运营商 E2E 仍是验收缺口，不用自动化替身结果代替。

## 本次实际验证

- flutter analyze --no-pub：通过，无问题。
- flutter test --no-pub --reporter expanded：266 项通过，包含新增两项回归；修改前这两项均失败，预期 fusion_unavailable、实际 not_found。
- flutter build apk --debug --no-pub --target-platform android-arm64 --dart-define=API_BASE_URL=https://cloud.xji.org.cn：通过。保留现有依赖版本，不升级 Flutter/业务依赖。
- ./gradlew :app:testDebugUnitTest :native3dgs_flutter:testDebugUnitTest --console=plain：通过。XML 核实宿主 20 项、插件 28 项，共 48 项，失败/错误/跳过均为 0。
- mvn -B package：通过。SMS_TEST_REDIS_PORT 指向临时独立 Redis（本次端口 45951，测试后关闭），H2 隔离数据；79 项测试，无失败、错误或跳过。供应商 SDK 测试只访问 loopback，短信 sender 使用测试替身，没有发送真实短信。
- apksigner verify --print-certs：通过。applicationId 为 com.xjicloud.mobile，实际证书 MD5 为 769ad008b9a150375a7fd823bc7c70c7；仅作为本机 debug 包指纹。
- 固定融合 AAR SHA-256 为 286efa126634c92da7fa0b6c22808ed8e27b7a485418ebdc2c4d64534ad33fc4，与 Gradle 校验值一致。APK 仅 arm64-v8a，已确认 Flutter、Native3DGS decoder 和两个原始 libpns JNI 入包。
- git diff --check HEAD：通过。未改 apps/web、packages/spark、rust；未纳入 start-*.sh、exe、APK、构建缓存或密钥。

构建仍有已知 Kotlin 插件未来兼容性及 SDK XML 提示，实际构建成功；本次不为这些提示扩大依赖升级范围。

## 调试包与后续验收

APK：apps/android/build/app/outputs/flutter-apk/app-debug.apk（忽略，不入 Git）。

- 字节数：147433307
- SHA-256：1f8faec3e8546e6c65e00d86e8db8af4e3d4f0aacc15ab7ee9fb0b99657f231d

另提供同内容的 Windows 本机 outputs/玄境云-手机认证适配-20261202-debug.apk，供安装；不是 Play 发布包。

本轮开始时 ADB 可识别 OPPO PHZ110（Android 16 / arm64 / 4KB 页）。打包完成后设备已断开，安装尝试返回 no devices found，因此不声称新包已安装或已完成手机 UI/E2E。此前旧包的启动成功不能作为本次新版本验收。

待真机连接后优先验收：密码登录、手机号注册入口与图形码、发送短信后图形码收起且不强制重填、短信错码/过期/重发、注册成功后的资料门槛、已有用户复用、SIM 运营商成功/取消/失败回退、重启恢复及横竖屏/大字体。

一键认证还需维护者部署配套后端、开启并配置 fusion-auth，并在阿里云方案和后端登记实际 APK 签名；推送代码不会自动完成这些部署。保持短信注册作为独立可用路径。不索要密码、验证码或 AccessKey；不测试上传图片构建模型，也不自动创建/删除生产业务数据。
