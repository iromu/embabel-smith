#!/usr/bin/env node
//
// Bundles the pinned official A2UI renderers (frontend/src/renderer-entry.js) into the static
// resources the web surface serves, so the interactive page needs no hand-run npm and no network at
// runtime. The Maven build runs this at generate-resources; it can also be run by hand.
//
//   node scripts/build-bundle.mjs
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
