# HEIF Fixture 来源

本目录中的 HEIF 测试样本用于格式路由、序列拒绝、透明背景合成与 GPS 语义测试。下列来源于 2026-11-28 通过上游 commit 文件与本地文件逐字节 SHA-256 比对确认。

## `libheif-sequence.heif`

| 项 | 值 |
|---|---|
| 上游仓库 | [strukturag/libheif](https://github.com/strukturag/libheif) |
| 上游路径 | [`fuzzing/data/sequence_corpus/seq_seed.heif`](https://github.com/strukturag/libheif/blob/8c2d6a9a00e04f946c6624f9daa3a218040da518/fuzzing/data/sequence_corpus/seq_seed.heif) |
| 引入 commit | `8c2d6a9a00e04f946c6624f9daa3a218040da518`（`OSS-Fuzz: Add new fuzzer targets sequence processing`） |
| 上游 blob | `e14858da58317543dd4fafacfad94c07be561ffc` |
| 本地 SHA-256 | `a5abddf977aba0c950b5d512c173482f5df0d1d76c7cfe567114dcafc6ab9f1c` |
| 许可证 | 仓库级 [`COPYING`](https://github.com/strukturag/libheif/blob/8c2d6a9a00e04f946c6624f9daa3a218040da518/COPYING)：libheif 为 LGPL，示例应用和 Go/C++ wrapper 为 MIT；上游未为该 fuzzing corpus 文件单列许可证 |

该文件是 libheif 的 `msf1` 图像序列样本，仅用于确认 Web2 拒绝多帧/序列 HEIF，不作为可上传输入。

## `libheif-alpha-512x512.heic`

| 项 | 值 |
|---|---|
| 上游仓库 | [strukturag/libheif](https://github.com/strukturag/libheif) |
| 上游路径 | [`tests/data/with-alpha-512x512.heic`](https://github.com/strukturag/libheif/blob/f1fd74a3a72c324c421005f896d5c87e3b976215/tests/data/with-alpha-512x512.heic) |
| 引入 commit | `f1fd74a3a72c324c421005f896d5c87e3b976215`（`add unit-tests for HEIC/AVIF component population`） |
| 本地 SHA-256 | `dac399d3bf1019baaf5f88eef8b277087d0643e735db947c42355237bb9d0221` |
| 许可证 | 仓库级 `COPYING`；上游未为该测试图片单列许可证 |

该文件为 512×512 透明 HEIF，用于确认透明区域合成到白色背景后输出三通道 JPEG。
