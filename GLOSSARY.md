# XJICloud

面向用户的 3DGS 训练产品：项目承载数据与模型，数据上传到云端后由训练任务生成 3D 模型。

## Language

**Project（项目）**:
用户拥有的一组数据集、模型和训练任务，是所有权与配额的单位。
_Avoid_: 工程, workspace

**Dataset（数据集）**:
某个项目下的一份已上传的训练输入数据，有自己的固定云端位置，可被反复用于训练。
_Avoid_: 训练任务, 数据目录, 样本集, 训练进度里的那一行

**TrainingJob（训练任务）**:
对某个 Dataset 的一次容器运行，产出独立的 3D 模型，有自己的状态与失败原因。
_Avoid_: 数据集, 任务

**Upload（上传）**:
把本地文件夹的图片传进某个 Dataset 的过程，不产生训练任务。
_Avoid_: 提交任务, 发起训练

**Image Conversion（图片转换）**:
Upload 前把受支持的本地图片规范化为 JPEG 的步骤，不创建 Dataset 或 TrainingJob。
_Avoid_: 图片压缩, 训练预处理

**GPS Metadata（GPS 元数据）**:
图片中与位置相关的标准 EXIF 字段，是 Upload 数据的一部分；它不表示 Dataset 或 TrainingJob 的归属位置。
_Avoid_: 坐标参数, 训练位置
**Cloud Service（云服务）**:
执行 Dataset 训练的外部算力服务；当前包括阿里云 ECI 和 AutoDL 私有云弹性部署。
_Avoid_: 云厂商配置, 训练资源

**Cloud Connection（云服务连接）**:
某个 Cloud Service 当前用于调用其 API 的地址、当前访问凭据和连通状态。
_Avoid_: 任务默认配置, TrainingJob 配置快照

**Access Credential（访问凭据）**:
归属于一个具体云服务入口的凭据条目；OSS 与 ECI 使用 AccessKey 对，AutoDL 使用 Token。
_Avoid_: 通用 Key, 万能凭据, 云钥

**OSS Configuration（OSS 配置）**:
平台上传与训练云访问共用的对象存储目标，共享 Bucket、Region 和 OSS Access Credential，但不同访问方使用各自可达的 Endpoint。
_Avoid_: ECI OSS, AutoDL OSS

**Task Defaults（任务默认配置）**:
服务端为下一次训练使用的镜像与资源参数，不代表某个已有 TrainingJob 的配置快照。
_Avoid_: 当前实际配置, 历史任务配置
