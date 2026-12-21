// The shipped catalog: the v1.0 basic catalog the emitter composes — its id preserved, so
// the emitter's messages resolve — with the two response widgets the format owns and the
// basic catalog lacks, Code and Chart, added on top as custom elements the official renderer
// draws like any basic component. The processing mirrors the sibling runtime-a2ui frontend's
// catalog test: one MessageProcessor over the shipped catalog, mounted through the official
// <a2ui-surface> element.
import { afterEach, describe, expect, it } from 'vitest'
import '@a2ui/lit'
import { MessageProcessor } from '@a2ui/web_core'
import { rendererCapabilities, surfaceCatalog } from '../src/catalog'

// jsdom carries no constructable-stylesheet support; the renderer's elements inject their
// styles through it, so the sheet records nothing and the elements render unstyled.
if (typeof CSSStyleSheet !== 'undefined' && !CSSStyleSheet.prototype.replaceSync) {
  CSSStyleSheet.prototype.replaceSync = function replaceSync() {}
}

const BASIC_CATALOG_ID = 'https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json'

// A run's answer as the emitter writes it: one surface carrying the two response widgets
// beside a plain Text.
const OPERATIONS = [
  { version: '1.0', createSurface: { surfaceId: 'ui-1', catalogId: BASIC_CATALOG_ID } },
  {
    version: '1.0',
    updateComponents: {
      surfaceId: 'ui-1',
      components: [
        { id: 'root', component: 'Column', children: ['heading', 'code', 'chart'] },
        { id: 'heading', component: 'Text', text: 'Quarterly P&L' },
        { id: 'code', component: 'Code', text: 'SELECT ts, pnl FROM main.pnl', collapsible: true },
        {
          id: 'chart',
          component: 'Chart',
          chartType: 'bar',
          title: 'P&L by quarter',
          data: [
            { quarter: 'Q1', pnl: 120 },
            { quarter: 'Q2', pnl: -40 },
          ],
          xKey: 'quarter',
          series: ['pnl'],
        },
      ],
    },
  },
]

async function renderOperations() {
  const processor = new MessageProcessor([surfaceCatalog])
  processor.processMessages(OPERATIONS)
  const el = document.createElement('a2ui-surface') as HTMLElement & { surface?: unknown }
  el.surface = processor.model.getSurface('ui-1')
  document.body.appendChild(el)
  // lit renders the surface's nodes on its own schedule.
  await new Promise((done) => setTimeout(done, 150))
  return el
}

afterEach(() => {
  document.body.innerHTML = ''
})

describe('the shipped catalog', () => {
  it('preserves the basic catalog identity and adds the response widgets', () => {
    expect(surfaceCatalog.id).toBe(BASIC_CATALOG_ID)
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
  it('draws a structured answer as text, a code block and a chart', async () => {
    const el = await renderOperations()
    // The bound fields carry the answer's content.
    expect(el.textContent).toContain('Quarterly P&L')
    // The SQL renders in a code block.
    expect(el.querySelector('a2ui-code')).not.toBeNull()
    expect(el.querySelector('pre code')?.textContent).toContain('SELECT ts, pnl FROM main.pnl')
    // The chart widget renders against its rows — jsdom carries no canvas, so there it
    // degrades to its data as a table; the figure and its title draw either way.
    const chart = el.querySelector('[data-a2ui-chart]')
    expect(chart).not.toBeNull()
    expect(chart?.textContent).toContain('P&L by quarter')
  })
})
