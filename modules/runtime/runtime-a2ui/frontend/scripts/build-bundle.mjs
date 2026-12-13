#!/usr/bin/env node
// Bundled at generate-resources: the served page must need no hand-run npm and no network at runtime.
import { build } from 'esbuild'
import { fileURLToPath } from 'node:url'
import { resolve } from 'node:path'

const here = fileURLToPath(new URL('.', import.meta.url))
const frontend = resolve(here, '..')
const entry = resolve(frontend, 'src', 'renderer-entry.js')
const outfile = resolve(frontend, '..', 'src', 'main', 'resources', 'static', 'renderer-bundle.js')

await build({
  entryPoints: [entry],
  bundle: true,
  format: 'iife',
  target: 'chrome120',
  outfile,
  logLevel: 'warning',
})
console.log(`bundled renderer -> ${outfile}`)
