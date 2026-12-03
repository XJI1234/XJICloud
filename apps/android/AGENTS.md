# 移动客户端维护规则

先读根目录 AGENTS、`docs/TEAM_ENGINEERING.md`、`docs/AGENT_CONTEXT.md`，再读本目录 README 与设计文档。Identity、Project、Model-asset、Dataset-training、Viewer 五个 BC 已落地；普通入口提供四 Tab 与中央上传，独立探针仍为 `lib/main_probe.dart`。真机与阶段审查证据见 `docs/verification/`；部署 Worker 完成/产物 E2E、跨 GPU 和 16KB 页不属于已通过项，不能把计划勾选当作完整验收。

用户已要求将 P0 工程迁回当前仓库，后续直接在本 checkout 的 `apps/android` 继续维护；不要默认另建独立工作区。

- 只改 `apps/android`；变更已落地的跨端架构时再同步根知识库。不为移动端重构 web2，不修改 `apps/web`、`packages/spark`、`rust/`。
- Flutter 的业务 Domain 为纯 Dart：禁止 Flutter、Dio、平台通道、文件系统、DTO。Application 只依赖 Domain 和 port；Infrastructure 实现 port 并映射外部错误。
- Presentation 仅调 controller/use case，不直接访问 HTTP、DTO、mapper 或平台通道。仓库装配仅在 `lib/app/create_container.dart`。
- API DTO 只在 Infrastructure；返回 sealed `Result<T>`，错误不能变成成功空数据，也不能作为原始异常穿入 UI。
- 原生 SDK 不属于 Domain；Kotlin Surface/引擎生命周期位于本地 Flutter 插件，Dart bridge 位于 Viewer Infrastructure，原生视图 Widget 位于插件视图边界。
- 图片数据集走 OSS；工程 PLY/SPZ 走后端本地盘。用户 Bearer 不能发送给 OSS 或写入查看器 URL、日志。
- 不臆造 refresh token、图片 URL 补签、用户训练重试、云端全局模型列表等接口。
- 浅色壳、强调色 `#3d6b8a`、暗工具浮层；设计要求暗 3D 画布，但固定 SDK 0.2.2 没有背景配置，实际白画布为明确偏差，禁止声称暗画布通过或修改 vendor 掩盖。Phone/Pad 都保留四底栏入口和中央上传，禁止新增占位按钮。
- Android 渲染发布仅 arm64；模拟器测试必须明确标注渲染未覆盖，禁止用 mock 冒充 SDK 测试。
- 每阶段实际运行 `bash scripts/run-android.sh flutter analyze`、`bash scripts/run-android.sh flutter test`、`bash scripts/run-android.sh flutter build apk --debug --target-platform android-arm64`；本地插件用同一入口运行 `bash scripts/run-android.sh gradle :app:testDebugUnitTest -Ptarget-platform=android-x64`。该入口使用 JDK 21、2 GiB Gradle heap 和 2 个 worker，结束后停止 daemon；不要 source 根 `.tools/env.sh` 跑 Android 构建。UI 必须走用户操作路径或明确记录未做设备 E2E。
- Flutter 工程创建时提交 `pubspec.lock`；忽略 `.dart_tool/`、`build/`、`local.properties`、签名文件。不得把机器绝对路径写入工程配置。
- 完成前 review 本次 diff 的正确性、鉴权、恢复/取消竞争、资源释放、DDD 与测试。回复必须带 `## 验证`、`## Code Review`，High/Critical 先修。
