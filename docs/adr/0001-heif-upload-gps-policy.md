# HEIF 上传转换必须保留 GPS

Status: accepted

用户上传的 HEIC/HEIF/HIF 需要在本地转换为 JPEG，且图片中的标准 GPS 元数据是重要数据，不能因格式规范化而丢失。Web 继续使用现有 HEIF 库的兼容元数据保留路径；Android 在没有新增运行时依赖的前提下使用系统 HEIF 解码和平台 `ExifInterface`，同时把 PNG/WebP 转 JPEG 的 GPS 行为补齐。透明 HEIF 不保留 alpha；Web 固定合成白色背景，Android 允许平台输出白色或黑色不透明背景。多帧序列拒绝，GPS 读取或写回失败时拒绝转换。

选择这条路径是为了在保持依赖最少的同时，避免 Android 设备能力差异造成“转换成功但 GPS 静默丢失”。代价是 Android HEIF 支持依赖设备可选的系统解码器；如果目标设备不具备该能力，转换会失败，而不是静默换成未经批准的新解码库。Android 的 EXIF 保留范围只承诺标准 GPS 与正确方向，不包含 MakerNote、XMP 等非 GPS 元数据；Web 的兼容元数据策略保持不变。
