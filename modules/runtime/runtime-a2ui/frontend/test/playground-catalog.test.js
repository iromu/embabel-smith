// The shipped catalog: the v1.0 basic catalog the emitter composes — its id preserved, so the
// emitter's messages resolve — with the two response widgets the format owns and the basic
// catalog lacks, Code and Chart, added on top as custom elements the official renderer draws
// like any basic component. The processing mirrors surface-flows.test.js: one MessageProcessor
// over the shipped catalog, mounted through the official <a2ui-surface> element.
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import '@a2ui/lit'
import { MessageProcessor } from '@a2ui/web_core'
import { rendererCapabilities, surfaceCatalog } from '../src/catalog.js'

// jsdom carries no constructable-stylesheet support; the renderer's elements inject their
// styles through it, so the sheet records nothing and the elements render unstyled.
if (typeof CSSStyleSheet !== 'undefined' && !CSSStyleSheet.prototype.replaceSync) {
  CSSStyleSheet.prototype.replaceSync = function replaceSync() {}
}

// The emitter's golden fixtures, which a2ui-render's own tests assert — read, not copied.
// Vitest transforms import.meta.url through Vite's /@fs/ prefix, so paths resolve from the
// process's working directory — the frontend dir.
const GOLDEN_DIR = resolve(process.cwd(), '../../../a2ui/a2ui-render/src/test/resources/golden')

function golden(name) {
  return JSON.parse(readFileSync(resolve(GOLDEN_DIR, `${name}.json`), 'utf8'))
}

async function renderGolden(name) {
  const operations = golden(name)
  const processor = new MessageProcessor([surfaceCatalog])
  processor.processMessages(operations)
  const surfaceId = operations.find((operation) => operation.createSurface).createSurface.surfaceId
  const el = document.createElement('a2ui-surface')
  el.surface = processor.model.getSurface(surfaceId)
  document.body.appendChild(el)
  await new Promise((done) => setTimeout(done, 150))
  return el
}

afterEach(() => {
  document.body.innerHTML = ''
})

describe('the shipped catalog', () => {
  it('preserves the basic catalog identity and adds the response widgets', () => {
    expect(surfaceCatalog.id).toBe('https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json')
    const names = [...surfaceCatalog.components.keys()]
    expect(names).toHaveLength(20)
    for (const name of [
      'Text',
      'Image',
      'Icon',
      'Video',
      'AudioPlayer',
      'Row',
      'Column',
      'List',
      'Card',
      'Tabs',
      'Modal',
      'Divider',
      'Button',
      'TextField',
      'CheckBox',
      'ChoicePicker',
      'Slider',
      'DateTimeInput',
    ]) {
      expect(names).toContain(name)
    }
    expect(names).toContain('Code')
    expect(names).toContain('Chart')
  })

  it('binds the response widgets as custom elements', () => {
    const code = surfaceCatalog.components.get('Code')
    expect(code.tagName).toBe('a2ui-code')
    expect(typeof code.element).toBe('function')
    const chart = surfaceCatalog.components.get('Chart')
    expect(chart.tagName).toBe('a2ui-chart')
    expect(typeof chart.element).toBe('function')
  })

  it('offers the capabilities the message metadata carries', () => {
    expect(rendererCapabilities()).toEqual({ '1.0': { supportedCatalogIds: [surfaceCatalog.id] } })
  })
})

describe('the response widgets through the official renderer', () => {
  it('draws a structured answer as labelled text, a code block and a chart', async () => {
    const el = await renderGolden('response-detail')
    const text = el.textContent
    // The bound fields carry the answer's content.
    expect(text).toContain('what was the last pnl')
    expect(text).toContain('The most recent profit-and-loss snapshot')
    // The SQL renders in a code block, bound through the data model.
    expect(el.querySelector('a2ui-code')).not.toBeNull()
    expect(el.querySelector('pre code')?.textContent).toContain('SELECT ts, pnl FROM main.pnl')
    // The chart widget renders against its rows.
    expect(el.querySelector('[data-a2ui-chart]')).not.toBeNull()
    // No component the catalog does not carry may slip through.
    expect(text).not.toContain('Unknown component')
  })
})
