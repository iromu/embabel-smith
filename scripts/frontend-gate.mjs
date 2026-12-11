#!/usr/bin/env node
// Runs the raw frontend build only when the tree's inputs changed since the last
// successful build or its output file is gone, so a bare mvn run pays for npm only
// when the artifact could change. The hash and stamp stay in scripts/frontend-skip.sh
// — one definition, one stamp. npm invokes this from package.json's build script with
// the raw script's name and the module-relative output file that proves a build
// happened: the output directory alone proves nothing, because the a2ui trees keep
// committed app code beside the bundle, and mvn clean wipes only the studio's.
import { spawnSync } from 'node:child_process'
import { existsSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const skipScript = resolve(fileURLToPath(new URL('.', import.meta.url)), '..', 'scripts', 'frontend-skip.sh')
const frontendDir = process.cwd()
const moduleDir = resolve(frontendDir, '..')
const [rawScript, outFile] = process.argv.slice(2)

const verdict = spawnSync('sh', [skipScript, 'check', moduleDir], { encoding: 'utf8' }).stdout.trim()
const hasOutput = existsSync(resolve(frontendDir, outFile))

if (verdict === 'skip' && hasOutput) {
  console.log(`frontend unchanged - skipping ${rawScript}`)
  process.exit(0)
}

const run = spawnSync('npm', ['run', rawScript], { cwd: frontendDir, stdio: 'inherit' })
if (run.status !== 0) {
  process.exit(run.status ?? 1)
}
spawnSync('sh', [skipScript, 'record', moduleDir])
