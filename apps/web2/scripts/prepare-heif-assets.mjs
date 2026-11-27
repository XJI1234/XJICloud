import { copyFile, mkdir, stat } from 'node:fs/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const appDirectory = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const outputDirectory = path.join(appDirectory, 'public', 'heif')
const packageAssets = [
  ['worker.js', '@heif-convert/core/worker'],
  ['codec.wasm', '@heif-convert/core/codec.wasm'],
  ['manifest.json', '@heif-convert/core/manifest.json'],
]

async function resolvePackageAssets() {
  const assets = []

  for (const [fileName, packageExport] of packageAssets) {
    let sourceUrl
    try {
      sourceUrl = import.meta.resolve(packageExport)
    } catch (cause) {
      throw new Error(
        `Cannot resolve ${packageExport}. Install workspace dependencies with pnpm install before preparing HEIF assets.`,
        { cause },
      )
    }

    if (!sourceUrl.startsWith('file:')) {
      throw new Error(`Expected ${packageExport} to resolve to a local package file.`)
    }

    const sourcePath = fileURLToPath(sourceUrl)
    try {
      if (!(await stat(sourcePath)).isFile()) throw new Error('not a file')
    } catch (cause) {
      throw new Error(`HEIF runtime asset is missing from the installed package: ${packageExport}`, { cause })
    }

    assets.push({ fileName, sourcePath })
  }

  return assets
}

try {
  const assets = await resolvePackageAssets()
  await mkdir(outputDirectory, { recursive: true })
  for (const { fileName, sourcePath } of assets) {
    await copyFile(sourcePath, path.join(outputDirectory, fileName))
  }
  console.log('Prepared HEIF runtime assets from the installed @heif-convert/core package.')
} catch (error) {
  console.error(error instanceof Error ? error.message : String(error))
  process.exitCode = 1
}
