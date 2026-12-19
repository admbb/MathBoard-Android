import { readdir, readFile, mkdir, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

const base = dirname(fileURLToPath(import.meta.url))
const target = join(base, '../native-app/app/src/main/assets/collab')
const check = process.argv.includes('--check')
const files = [['public/viewer.html', 'viewer.html']]
for (const group of ['ciphers', 'hashes']) {
  const dir = join(base, 'node_modules/@noble', group)
  files.push([`node_modules/@noble/${group}/LICENSE`, `${group}/LICENSE`])
  for (const name of await readdir(join(dir, 'esm'))) {
    if (name.endsWith('.js')) files.push([`node_modules/@noble/${group}/esm/${name}`, `${group}/${name}`])
  }
}
for (const [source, destination] of files) {
  const data = await readFile(join(base, source))
  const path = join(target, destination)
  if (check) {
    if (!data.equals(await readFile(path))) throw Error(`Android asset differs: ${destination}`)
  } else {
    await mkdir(dirname(path), { recursive: true })
    await writeFile(path, data)
  }
}
console.log(`${check ? 'Verified' : 'Synced'} ${files.length} Android collaboration assets`)
