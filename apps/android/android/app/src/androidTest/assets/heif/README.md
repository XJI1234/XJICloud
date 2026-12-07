# Test images

Fixtures are synthetic/test assets, not private photographs. The source pixels are the read-only probe at the read-only `.scratch/heif-context-probe/assets/` directory from the sibling Ticket 02 probe worktree; GPS values are synthetic. `gps-exif-identifier.heic` was made from the probe's `gps.heic` by adding the standard `Exif\0\0` identifier to the HEIF Exif item, so Android's `ExifInterface` can read the source GPS. The other HEIF probe files were copied unchanged. The test derives corrupt input at runtime by truncating `no-gps.heic` to 64 bytes.

The previous `metadata.png`/`metadata.webp` files had EXIF IFDs but no GPS IFD, so API 35 returned no location. For Ticket 03, the 250-byte TIFF payload from the readable HEIF GPS EXIF item was placed directly in the PNG `eXIf` chunk and WebP `EXIF` chunk. The PNG CRC and WebP RIFF/chunk sizes were recalculated. Both chunks start with the standard TIFF header `49 49 2a 00`; no private image or runtime dependency is used.

| Fixture | Source / transformation | SHA-256 |
| --- | --- | --- |
| `alpha.heic` | Probe `alpha.heic`, copied unchanged | `dac399d3bf1019baaf5f88eef8b277087d0643e735db947c42355237bb9d0221` |
| `gps-exif-identifier.heic` | Probe `gps.heic`, standard `Exif\0\0` identifier added | `5164a5a567ea3b59f0b2722794ce7fe2011bb720769b42509db5843e5ca99af9` |
| `metadata.png` | Probe synthetic 12×8 PNG pixels; API 35-readable `eXIf` GPS TIFF payload | `e0492d26a99b3bed7679b110df05b99661ac8cd3b87a0b33bf2f766fb1a2ac6e` |
| `metadata.webp` | Probe synthetic 12×8 WebP pixels; API 35-readable `EXIF` GPS TIFF payload | `4f6bfe8cb457a7041c074ea736f3866c19c6e8d537298ab139198d87cf7ebda7` |
| `no-gps.heic` | Probe `no-gps.heic`, copied unchanged | `4b2ce727f093944975f143ba2b39c4c64511b766d94552f8d51a755916e7f983` |
| `sequence.heif` | Probe `sequence.heif`, copied unchanged | `a5abddf977aba0c950b5d512c173482f5df0d1d76c7cfe567114dcafc6ab9f1c` |

`metadata.png`/`metadata.webp` are covered by `HeifSnapshotTest` on the API 35 emulator through the production `ImageSnapshotWriter` conversion path.
