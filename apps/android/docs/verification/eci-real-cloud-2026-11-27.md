# Android 阿里云 ECI 真云训练验收记录

验收日期：2026-11-27（Asia/Shanghai）

## 结论

Android 模拟器通过本地 backend（`http://10.0.2.2:8080`）完成了一次真实阿里云 ECI 训练：

- 数据集为 `新文科楼2` 的 5 张 JPG，共 149,712,896 B。
- 训练容器正常退出，`exitCode=0`。
- 非空 PLY 已通过既有 OSS 路径交付并可在 Android 端下载。
- 后端任务最终为 `COMPLETED`，ECI 实例为 `TERMINATED`，`cleanupConfirmed=true`。
- 验收结束时活动 ECI 实例数为 0。

本次未使用 `/home/YLiF4/XJI/新文科楼`，未测试 PNG/WebP 转码，未执行 AutoDL 验收。

## 标识

| 项目 | 值 |
| --- | --- |
| 本地测试用户 | `admin`（密码未记录） |
| Project ID | `5e55b642-ba0b-4013-8045-347d661fe854` |
| Dataset ID | `a7da48d9-1bfe-4355-888d-55239af6010a` |
| Training Job ID | `1ebc6277-788c-43b6-b686-291b3cbb0a1e` |
| ECI Task ID | `7fdcb243-3e36-41c5-8659-7f87d8227ab5` |
| ECI Instance ID | `ea8606a8-1bc5-4834-a9c5-bd20932e15b7` |
| ECI cloudInstanceId | `eci-bp14yptct6tkvkq7hefw` |
| 输出 OSS key | `projects/5e55b642-ba0b-4013-8045-347d661fe854/datasets/a7da48d9-1bfe-4355-888d-55239af6010a/jobs/1ebc6277-788c-43b6-b686-291b3cbb0a1e/model.ply` |

## 时间线

| 时间（Asia/Shanghai） | 事件 |
| --- | --- |
| 2026-11-27 18:01:25 | Dataset 创建，开始上传 |
| 2026-11-27 18:04:01 | 5 张图片上传完成，Dataset `READY` |
| 2026-11-27 18:05:33 | Android 点击 `Start training`，Training Job 创建 |
| 2026-11-27 18:05:48 | ECI Task 创建 |
| 2026-11-27 18:06:14 | ECI 实例进入 `RUNNING` |
| 2026-11-27 18:32:40 | ECI 容器成功结束，实例开始清理 |
| 2026-11-27 18:32:56 | Backend Job 收敛为 `COMPLETED` |
| 2026-11-27 18:36:20 | Android 开始下载训练产物 |
| 2026-11-27 18:50 左右 | Android 产物下载完成 |

## 训练资源

- 镜像：`crpi-urdof1biefqsi8uj-vpc.cn-hangzhou.personal.cr.aliyuncs.com/ylif4/3dgs:1.0.0`
- 规格：`ecs.gn7i-c16g1.4xlarge`，16 CPU、60 GiB 内存、1 GPU、8 GiB shared memory
- 参数：`MAX_STEPS=15000`，完整上限 21600 秒
- 云端记录：`Succeeded`，`exitCode=0`
- 清理：`cleanupConfirmed=true`，实例 `TERMINATED`

## 产物核对

- OSS 对象总大小：174,861,193 B
- 文件头：`ply\nformat binary_little_endian 1.0`
- Android 本地大小：174,861,193 B
- OSS 下载副本 SHA-256：`17368ecf1228ab0339c277b64861093c152f8a3d64aef40f2938b16e218093b3`
- Android 本地 SHA-256：`17368ecf1228ab0339c277b64861093c152f8a3d64aef40f2938b16e218093b3`
- Job、Dataset 与输出 key 的 dataset/job 标识一致

## 证据

- ![训练中](eci-real-cloud-2026-11-27-running.png)
- ![完成并下载](eci-real-cloud-2026-11-27-downloaded.png)
- 完整脱敏状态历史、输入哈希和容器日志保存在本地忽略目录：`.scratch/eci-android-acceptance-20261127/`

容器日志最后记录到 `14897/15000`；随后容器 `exitCode=0`，任务成功且产物已上传。成功任务按服务设计不保留全量容器日志。

## 范围说明

- 本次真云验收只覆盖 JPG 输入。
- 未创建 AutoDL 任务。
- 未修改 backend、ECI Manager 或业务代码。
- 本记录不包含密码、Token、AccessKey、预签名 URL 或私有云凭据。
