# Test images

Fixtures are synthetic/test assets, not private photographs. The byte-for-byte source is the read-only probe at the read-only `.scratch/heif-context-probe/assets/` directory from the sibling Ticket 02 probe worktree; GPS values are synthetic. `gps-exif-identifier.heic` was made from the probe's `gps.heic` by adding the standard `Exif\0\0` identifier to the HEIF Exif item, so Android's `ExifInterface` can read the source GPS. The other probe files were copied unchanged. The test derives corrupt input at runtime by truncating `no-gps.heic` to 64 bytes.

| Fixture | Source / transformation | SHA-256 |
| --- | --- | --- |
| `alpha.heic` | Probe `alpha.heic`, copied unchanged | `dac399d3bf1019baaf5f88eef8b277087d0643e735db947c42355237bb9d0221` |
| `gps-exif-identifier.heic` | Probe `gps.heic`, standard `Exif\0\0` identifier added | `5164a5a567ea3b59f0b2722794ce7fe2011bb720769b42509db5843e5ca99af9` |
| `metadata.png` | Probe synthetic 12×8 PNG with EXIF GPS, copied unchanged | `e222c3ebea7e7bcf1dce78857991bddd62ecfa1a3c18a8ce4bd6bb62119e3fdb` |
| `metadata.webp` | Probe synthetic 12×8 WebP with EXIF GPS, copied unchanged | `ee7db73729280f9bf7b5e33f12eb2cae4b2dc9938f3b27b4a63de0e254697c1f` |
| `no-gps.heic` | Probe `no-gps.heic`, copied unchanged | `4b2ce727f093944975f143ba2b39c4c64511b766d94552f8d51a755916e7f983` |
| `sequence.heif` | Probe `sequence.heif`, copied unchanged | `a5abddf977aba0c950b5d512c173482f5df0d1d76c7cfe567114dcafc6ab9f1c` |

`metadata.png`/`metadata.webp` contain EXIF chunks, but API 35 `ExifInterface.getLatLong()` reads no GPS from either fixture. They are retained for Ticket 03 and are not treated as passing GPS coverage here.
