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
