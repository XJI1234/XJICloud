# 训练任务 ECI 云状态同步独立验证

验证对象：t3 在当前工作区尚未提交的 `apps/android` 实现。本任务（t4）不修改实现代码，只新增本记录。任务日期记为 2026-11-11，实际执行时间为 2026-11-12 00:13–00:24（Asia/Shanghai）。

## 1. 结论

| 验收项 | 结果 |
|---|---|
| 三条门禁命令实际执行并记录 | 通过：`flutter analyze`、`flutter test`、`flutter build apk --debug --target-platform android-arm64` 全部 exit 0，见 §3 |
| t1 §7.1 测试矩阵：已执行项通过；pending 可见性由 t7 补齐（§10）；Phone/Pad 尺寸覆盖仍未完成 | 通过（t4 时点）：新增 5 个测试文件、42 条用例，`flutter test` 共 **264** 条全通过；t7 追加 5 条可见性与唤醒/取消回归后共 **269** 条全通过；见 §4、§10 |
| 既有断言未被削弱/删除 | 通过：唯一删除是 t1 Task 1 明确授权的旧策略断言（FAILED 可取消 + CANCELLED 永久轮询），由 7×2×2 矩阵取代；其余只增不删；见 §6 |
| 改动范围仅 `apps/android`，无 backend/8081/web2/admin 改动 | 通过：18 个修改文件与 7 个新增文件全部在 `apps/android`；范围外只有任务前已存在的根 `.gitignore`（`.agent-teams/` 忽略项，团队运行目录，与业务无关），见 §5 |
| 无新增依赖、无密钥/真实 URL 泄漏 | 通过：`pubspec.yaml`/`pubspec.lock`/`android/` 无 diff；新增测试只用 `api.test`/`oss.test` 假域名，无 AK/SK/token/签名 URL |
| 验证记录含未覆盖项与限制 | 通过：见 §7、§8 |

结论：三条门禁与已执行的矩阵项通过。§7 的 3 项风险/缺口经 t5 审查确认为 R1（High：列表刷新不能唤醒已结束 watcher）、R2（Medium：pending 可见性覆盖缺失）、R3（Low：本汇总口径超出证据）；t7 已修复 R1、补齐 R2、按 R3 修订本记录，实际结果见 §10。仍未完成：Phone/Pad 尺寸覆盖、设备/真云 E2E（§8）。

## 2. 基线

- 仓库：`/home/YLiF4/XJI/XJICloud`，分支 `merge_eci`，HEAD `1c34ce9`（`fix(deploy): 生产配置模板与向导补齐 ECI 项并写明旧配置迁移`）。
- 工作区：验证前后一致；19 个已跟踪文件修改（18 个在 `apps/android`，另 1 个为根 `.gitignore`）+ 7 个未跟踪文件（5 个新测试、t1 计划、t2 环境记录）；无暂存改动。
- 环境：WSL2 Ubuntu 24.04；Flutter 3.47.7 / Dart 3.13.5，Temurin JDK 21.0.13+9，Android SDK 36.0.0（详见 [toolchain-2026-11-11.md](toolchain-2026-11-11.md)）。验证不启动后端/8081，不创建付费 ECI 任务。

## 3. 门禁命令与结果

在 `apps/android` 下执行；时间取自各步骤日志。

| # | 命令 | 时间 | exit code | 关键输出 |
|---|---|---|---|---|
| 1 | `flutter analyze` | 00:14:58–00:15:01 | **0** | `Analyzing android... No issues found! (ran in 1.8s)` |
| 2 | `flutter test` | 00:15:01–00:15:42 | **0** | `+264: All tests passed!` |
| 3 | `flutter build apk --debug --target-platform android-arm64` | 00:15:42–00:15:50 | **0** | `Running Gradle task 'assembleDebug'... 6.2s`；`✓ Built build/app/outputs/flutter-apk/app-debug.apk` |
| 4 | `flutter test test/features/dataset_training test/architecture`（定向回归） | 约 00:19 | **0** | `+100: All tests passed!` |
| 5 | `flutter gen-l10n`（生成物一致性） | 约 00:23 | **0** | 三份 `app_localizations*.dart` 的 SHA-256 运行前后一致（生成物未被手改） |

APK：147,340,360 字节，SHA-256 `902f727dd03364a0ef64c898cf9a242d8110f8a7c8636cae8cdd624be2224b0a`；ABI 目录只有 `arm64-v8a`（6 个 `.so`）。与 t3 报告一致。

`flutter test` 启动时的 "19 packages have newer versions..." 只是 pub 的升级提示；`pubspec.yaml`/`pubspec.lock` 无 diff，未升级依赖。

## 4. t1 §7.1 测试矩阵核对

| t1 矩阵项 | 对应测试（相对 `test/features/dataset_training/`） | 结果 |
|---|---|---|
| REST 五字段存在/全缺失/显式 null/false 与 true/字符串错用数字或 Map/bool 错用字符串或 0/1/无效 updatedAt/16384 上限 | `job_mapper_cloud_status_test.dart`（7 条） | 通过 |
| SSE 五字段 + updatedAt、分段 UTF-8/CRLF、旧帧缺字段、非法类型/无效时间、坏帧失败 | `job_progress_cloud_status_test.dart`（6 条）+ `sse_parser_test.dart`（新增 4 条） | 通过 |
| progressUpdate 更新状态/云字段、缺失时间保留旧值、保留 downloadUrl/errorMessage/id/name/createdAt | `job_progress_cloud_status_test.dart` | 通过 |
| policy 四条规则 7 状态 × 2 × 2 全组合；云状态别名/小写/未知回退/全未知；COMPLETED 不作为 SUCCEEDED 别名；更旧/相等时间比较 | `job_policy_test.dart`（新增矩阵、FAILED 不可取消、terminal snapshot、分类、时间比较 5 条） | 通过 |
| mutate：pending 中取消/删除被拒且仓储 0 次；活动仅 cleanupPending 仍可取消；clean 终态可删除 | `mutate_job_cleanup_test.dart`（3 条） | 通过 |
| watcher：终态事件必 GET 完整快照；终态 pending 时 15 秒继续；两 false 停止；GET 失败 5 秒重试；已结束 refresh 可重启；更旧事件/快照被拒；CANCELLED 关 SSE 后校正 | `watch_job_cleanup_test.dart`（6 条）+ `job_policy_test.dart` 的 CANCELLED 校正回归 | 通过 |
| panel：zh/en 文案、C-only/L-only/双 true、活动 L=true 可取消且不误报、completed 可删除、cleanup 时禁止删除但保留下载、summary 无 mutation、未知云状态不显示、200% 字体长原因 | `training_job_cloud_status_panel_test.dart`（8 条） | 通过 |
| 分层规则（Domain 无 Flutter/IO、Application 无 infra/presentation、面板无 DTO/HTTP） | `test/architecture` | 通过 |
| SSE 401/取消/异任务 ID 等既有 transport 覆盖 | `transport_test.dart`（未删除，新增 3 条字段映射/旧响应/错类型） | 通过 |
| t1 §7.1 要求修改的 `training_panel_visibility_test.dart`（pending 的主页/面板互切、offstage、后台、返回） | t4 时点**未修改**（§7.2）；t7 补 3 条终态 C-only/L-only 可见性与共享观察用例 | t4：未覆盖；t7：通过（§10） |

## 5. 变更范围、依赖与密钥核对

- `git diff --name-only` 中 `apps/android` 之外只有 `.gitignore`：新增一行 `.agent-teams/`，是团队运行目录的忽略项，不属于 t3 报告的功能改动，也不在 backend/ECI Manager/web2/admin；其余 18 个修改文件与 7 个未跟踪文件全部位于 `apps/android`。
- `git diff --stat -- apps/android/pubspec.yaml apps/android/pubspec.lock apps/android/android apps/android/ios` 为空：无新增依赖，无 Gradle/权限/配置结构改动。
- 变更统计：`apps/android` 18 files changed, +764 / −76（含 README、API_REUSE、ARCHITECTURE 三份文档与 l10n 生成物）。
- 新增代码/测试中的 URL 仅为 `https://api.test`、`https://oss.test/output` 假域名；未发现 AK/SK、Bearer token、真实 bucket、签名 URL 或密钥。

## 6. 测试强度检查

- 唯一删除：`job_policy_test.dart` 旧用例 `actual cancel and terminal delete policy`（旧契约断言 FAILED 可取消、所有 CANCELLED 永久轮询），被新的 7×2×2 矩阵用例取代，属于 t1 Task 1 明确允许的契约更新。
- `CANCELLED closes SSE but reconciles ...` 用例改为带服务端 updatedAt 的 `TimedJobs`，保留"校正到更晚 RUNNING 后重连 SSE、再到 COMPLETED"的覆盖，并新增严格更旧时间才拒绝的断言。
- 其余既有测试只增不删；全仓测试中无 `skip:`/`@Skip`/`testOn` 跳过；新增 42 条用例（5 个新文件 30 条 + 既有 3 个文件新增 12 条），删除 1 条，净增 41 条，与 t3 报告和 264 总数一致。
- l10n 生成物未被手改：`flutter gen-l10n` 重新生成后三份文件哈希不变。

## 7. 发现与风险（非阻断，供 t5 审查判断）

### 7.1 列表刷新不会重建已结束的 watcher lease（t7 已修复，见 §10.1）

- 事实：`_reconcileWatches` 遍历列表并调用 `_watchJob`，而 `_watchJob` 使用 `_leases.putIfAbsent`（`upload_controller.dart:433`）。watcher 在终态且两个 pending 都为 false 后置 `_finished=true`，但 lease 仍保留；若之后一次列表刷新（`:463 refresh` → `:490 _reconcileWatches`）返回 `cleanupPending=true`，不会释放/重建 lease，也不会调用 `watchers.refresh`。只有取消响应路径（`:642-644`）会 refresh。
- 契约：t1 §4.3 / Task 3 要求"新列表/取消响应出现 pending 时能够重建 lease"。
- 影响：终态确认清理完成后，服务端再置 pending 的罕见场景，面板会显示清理提示但不再自动轮询，直到离页重进（release/re-retain）或重新取消（不适用）。不阻塞本次门禁。
- 建议：`_reconcileWatches` 在 `shouldWatchJob(job)` 为 true 但当前 lease 对应的 watcher 已结束时 release 后重新 retain；或对已存在 lease 的 shouldWatch 任务调用 `watchers.refresh`，并补一条 controller 级回归用例。

### 7.2 t1 §7.1 的可见性测试行未落地（t7 已补齐，见 §10.2）

- `training_panel_visibility_test.dart` 无 diff；新增 panel 测试也没有覆盖主页/工程面板互切、offstage、后台、返回时的 pending 观察。现有可见性测试（未改）覆盖"离页停观察、返回校正一次"，但不含云字段。
- 属于测试覆盖缺口，不影响 §4 已列矩阵项通过；建议 t5 判断是否要求补测。

### 7.3 其他边界

- Phone/Pad 尺寸下的新增云状态行未单独做 widget 测试（只覆盖默认尺寸与 200% 字体）。
- 旧 SSE 帧的 bool 默认 false 可能临时清空 pending 提示（t1 §8 已声明），终态由完整 GET 决定；测试覆盖了该决策路径。
- 根 `.gitignore` 的 `.agent-teams/` 修改在 `apps/android` 范围外，工作区无法追溯归属；内容与本功能无关。

## 8. 未覆盖与限制

- 未做设备/模拟器 UI 路径：未安装 emulator/系统镜像，未连接真机；面板证据全部是 widget fixture。
- 未做真实 ECI 云生命周期（启动/取消/清理）验证，也未验证后端清理算法/8081 实际删除；不新建付费任务。
- 未启动后端与 web2，不比较真实服务端响应；web2 行为矩阵只按 t1 的只读契约核对。
- 未做完整训练/产物下载 E2E；无 iOS、浏览器 E2E（本轮仅 Android）。
- Dart `DateTime` 为微秒精度，web2 纳秒级比较的边界未覆盖（t1 §8 已声明，不新增时间库）。
- t1 计划中的证据文件名是 `training-cloud-status.md`；本任务按 t4 指令使用 `training-cloud-status-2026-11-11.md`。

## 9. 复现命令

```bash
export JAVA_HOME="$HOME/.local/jdk21"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$HOME/flutter/bin:$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
cd apps/android
flutter analyze
flutter test
flutter build apk --debug --target-platform android-arm64
sha256sum build/app/outputs/flutter-apk/app-debug.apk
flutter test test/features/dataset_training test/architecture
flutter gen-l10n   # 生成物应与仓库现有文件一致
```

构建产物 `build/app/outputs/flutter-apk/app-debug.apk` 为生成物，保持忽略，不提交。

## 10. t7 修复补充（2026-11-12 00:36–01:10，Asia/Shanghai）

本节回应 t5 的 R1/R2/R3，只记录本轮实际执行结果；§1–§9 保留 t4 时点原文（已在上文标注 t7 变更处）。

### 10.1 R1（High）列表刷新唤醒已结束的 watcher

- 实现（只改 `upload_controller.dart`，`watch_job.dart` 保持 t5 审查时字节一致，SHA-256 `0f895e88…`）：`_reconcileWatches` 接收上一次列表的快照映射，仅当“同一 lease 已存在 + 上一轮 `shouldWatchJob` 为 false + 新对象需要继续观察”时调用 `watchers.refresh(jobId, generation)` 唤醒已结束的 watcher（`refresh()` 清 `_finished` 并立即 GET，终态不重连 SSE、活动状态才恢复 SSE）。健康观察不会命中该分支：不重建订阅、不调用 refresh、15 秒节奏不重置；lease 缺失时仍由 `_watchJob` 正常 `retain`。取消响应走 `_resumeWatch`（无 lease 则建立，有 lease 且仍需观察则立即校正一次）。
- 回归：`training_panel_visibility_test.dart` 新增 `list refresh wakes a finished watcher for C-only, L-only and active states`：活动任务 → 完整终态两 false 停止（15 秒校正后不再有 Timer/SSE）→ 同终态重复列表刷新不新增 GET/SSE → C-only 列表**立即 GET**（不新增 SSE 订阅）、15 秒继续、归零后停止 → L-only 同样 → 活动状态唤醒后立即 GET 并恢复一次 SSE → 健康观察的两次列表刷新不新增 GET/SSE；最后把刷新安排在 15 秒节奏中间（先推进 10 秒再刷新），断言仍按原时点 GET，证明没有重置健康轮询。
- 取消回归：同一文件新增 `cancel response immediately reconciles the shared watcher and keeps pending`——取消返回 C-only 完整对象后，观察立即校正一次（GET+1）并保留 15 秒节奏，收敛为无 pending 后停止、释放后 30 秒无 GET。
- 反向验证（证明用例有效）：临时移除 `_reconcileWatches` 中的 `watchers.refresh` 唤醒调用后重跑该用例，`expect(repo.gets, 3)` 实际为 `2` 并失败（日志 `Expected: <3> Actual: <2>`）；随后已按备份还原实现，还原后控制器 SHA-256 与门禁通过版本一致。

### 10.2 R2（Medium）终态 pending 可见性用例

保留原 5 条健康/降级用例不变，新增 3 条：

- `indexed shell stops terminal cancellation only polling and resumes on return`（C-only）
- `indexed shell stops terminal cleanup only polling and resumes on return`（L-only）
- `visible home and project panels share terminal pending observation`（共享观察与后台）

覆盖与断言：终态 pending 可见时按 15 秒继续 GET；切到其他 Tab（最后消费者隐藏）后推进 30 秒 **GET 与 list 均不增加、无新 SSE 订阅**；返回后**立即 GET**、`jobsFor` 仍保留 cancellationPending/cleanupPending、再 15 秒继续；主页摘要与工程面板同时可见时隐藏其中一个，另一个继续共享观察（仅 1 个订阅）；`background()` 后 30 秒无 GET、`foreground()` 立即 GET 并继续 15 秒；隐藏最后一个消费者后 30 秒无 GET、订阅数不变且无活跃订阅（flutter_test 同时校验无遗留 Timer）。

### 10.3 R3（Low）汇总口径

§1 第 2 行与结论已改为“已执行项通过 + pending 可见性由 t7 补齐 + Phone/Pad 覆盖仍未完成”，§4 最后一行同步更新，并指向本节。仍保留未覆盖项：Phone/Pad 尺寸下的云状态行未单独单测；未做设备/模拟器 UI 路径与真实 ECI 云生命周期；未启动后端/web2 做真实响应对比；Dart `DateTime` 微秒精度限制。

### 10.4 本轮三条门禁与产物

| # | 命令 | 时间（CST） | exit code | 关键输出 |
|---|---|---|---|---|
| 1 | `flutter analyze` | 01:08:31–01:08:33 | **0** | `Analyzing android... No issues found! (ran in 1.4s)` |
| 2 | `flutter test` | 01:08:33–01:08:57 | **0** | `+269: All tests passed!`（t4 时点 264 + 本轮 5） |
| 3 | `flutter build apk --debug --target-platform android-arm64` | 01:08:57–01:09:10 | **0** | `Running Gradle task 'assembleDebug'... 10.5s`；`✓ Built build/app/outputs/flutter-apk/app-debug.apk` |

APK（t7 重建）：147,340,331 字节，SHA-256 `c21d143af1c3b028e245d3d2d4654b866f903e75dde469072d9347d46e1a41e5`。§3 的 `902f727d…` 为 t4 时点产物；本轮改动 `lib` 代码，哈希变化属预期。

本轮改动文件：`lib/features/dataset_training/presentation/upload_controller.dart`、`test/features/dataset_training/training_panel_visibility_test.dart`、本文。`watch_job.dart` 与 t5 审查快照字节一致（SHA-256 `0f895e88b5e6901bc002f209c854e655b5ed0834d97587647106571db53fbc7b`）。未改 backend/8081/web2/admin，未新增依赖，未创建付费 ECI 任务。

## 11. 收口与已知非阻断项（t6，2026-11-12）

- 复审结论：t8 独立复审 verdict=pass，原 R1（High）/R2（Medium）/R3（Low）均已解决，无未修复 High/Critical。
- 已知非阻断 R4（Medium）：`upload_controller.dart` 的 `_resumeWatch` 对 `shouldWatchJob=false` 的取消响应直接返回，已有 lease 的旧活动 watcher 不会立即校正，最迟在下一次 15 秒校正 GET 时收敛并关闭。属有界延迟：不额外发请求、不影响 pending 提示与按钮策略；按“集成阶段只动文档”处理为已知后续项，本轮未改实现。
- 最终数字：`flutter test` **269** 项通过；APK 147,340,331 B，SHA-256 `c21d143af1c3b028e245d3d2d4654b866f903e75dde469072d9347d46e1a41e5`（t7 复验，见 §10.4）；t4 时点为 264 项 / APK `902f727d…`（见 §3）。
- 文档一致性与链接：README 与本文互相链接；[计划文档](../../plans/2026-11-11-training-cloud-status.md) 已标注实施状态并链接本文；ARCHITECTURE §4/§5 与 API_REUSE §3 与实现一致，并补充 R4 的有界延迟说明；ENVIRONMENT.md 顶部加历史说明指针。本节只收口文档，未改实现代码、未创建 commit。
