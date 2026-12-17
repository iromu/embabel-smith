// The headless renderer test: the catalog the page ships presents the emitter's live output —
// the fixtures the Java tests write to target/a2ui/ — for each rendered flow and for the
// fallback. The fixtures are fed as emitted, with no dialect rewrite, because the catalog the
// page ships is the v1.0 basic catalog the emitter names. It asserts real renderer components
// carry the run's content, not merely that a message array parsed. The processing mirrors what
// the shipped surface renderer does: the operations go through one MessageProcessor over the
// shipped catalog, and the surface mounts through the same child walk the renderer performs —
// each child inherits its parent's basePath unless it names its own.
import { existsSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import { ComponentContext, MessageProcessor } from '@a2ui/web_core/v1_0'
import { createApp, h, nextTick } from 'vue'
import { surfaceCatalog } from '../src/catalog.js'

function emittedFixture(name) {
  // Vitest transforms import.meta.url through Vite's /@fs/ prefix, so the fixture path is
  // resolved from the process's working directory — the frontend dir the Maven build runs in.
  const path = resolve(process.cwd(), `../target/a2ui/${name}.json`)
  if (!existsSync(path)) {
    throw new Error(
      `missing ${path} — the Java tests write the emitter output there; run the Maven build, not npm test alone`,
    )
  }
  // The shipped renderer deep-copies each operation and drops the redundant top-level surfaceId.
  return JSON.parse(JSON.stringify(JSON.parse(readFileSync(path, 'utf8')))).map((operation) => {
    const message = { ...operation }
    delete message.surfaceId
    return message
  })
}

// The shipped A2UIDeferredChild walk, headless: look each component up in the surface's model,
// render it through the catalog's Vue implementation, and hand that implementation a
// ComponentContext plus a buildChild that inherits this child's basePath.
function SurfaceView(surface) {
  return {
    setup() {
      const makeBuildChild = (basePath) => (id, childBasePath) => {
        const effective = childBasePath ?? basePath
        const component = surface.componentsModel.get(id)
        if (!component) {
          return h('div', '…')
        }
        const implementation = surface.catalog.components.get(component.type)
        if (!implementation?.render) {
          return h('div', { style: { color: 'red' } }, `Unknown component: ${component.type}`)
        }
        return h(implementation.render, {
          context: new ComponentContext(surface, id, effective),
          buildChild: makeBuildChild(effective),
        })
      }
      return () => makeBuildChild('/')('root', '/')
    },
  }
}

let app = null

async function renderPack(name) {
  const operations = emittedFixture(name)
  const processor = new MessageProcessor([surfaceCatalog])
  processor.processMessages(operations)
  const surfaceId = operations.find((operation) => operation.createSurface).createSurface.surfaceId
  const surface = processor.model.getSurface(surfaceId)
  const container = document.createElement('div')
  document.body.appendChild(container)
  app = createApp(SurfaceView(surface))
  app.mount(container)
  await nextTick()
  await nextTick()
  return container
}

afterEach(() => {
  app?.unmount()
  app = null
  document.body.innerHTML = ''
})

describe('the fallback presentation', () => {
  it('presents the goal, the executed steps and the output as real components', async () => {
    const el = await renderPack('emitted-fallback')
    const text = el.textContent
    expect(text).toContain('explainerComplete')
    expect(text).toContain('writeExplainer')
    expect(text).toContain('excerpt')
  })
})

describe('the detail flow', () => {
  it('presents the goal, the executed steps and the output as real components', async () => {
    const el = await renderPack('emitted-detail')
    const text = el.textContent
    expect(text).toContain('explainerComplete')
    expect(text).toContain('writeExplainer')
    expect(text).toContain('excerpt')
  })
})

describe('the list flow', () => {
  it('shows one row of values per goal-output entry', async () => {
    const el = await renderPack('emitted-list')
    const text = el.textContent
    expect(text).toContain('First')
    expect(text).toContain('Second')
    expect(text).toContain('First body')
    expect(text).toContain('Second body')
  })
})

describe('the compare flow', () => {
  it('shows one cell per binding per goal-output entry', async () => {
    const el = await renderPack('emitted-compare')
    const text = el.textContent
    expect(text).toContain('First')
    expect(text).toContain('Second')
    expect(text).toContain('First body')
    expect(text).toContain('Second body')
    expect(text).toContain('Title')
    expect(text).toContain('Body')
  })
})

describe('the timeline flow', () => {
  it('presents each step as a card carrying the step output', async () => {
    const el = await renderPack('emitted-timeline')
    const text = el.textContent
    expect(text).toContain('explainerComplete')
    expect(text).toContain('writeExplainer')
    expect(text).toContain('wrote')
  })
})

describe('the form flow', () => {
  it('shows a labelled field and a submit button', async () => {
    const el = await renderPack('emitted-form')
    const text = el.textContent
    expect(text).toContain('Topic')
    expect(text).toContain('Submit')
  })
})

describe('the response widgets', () => {
  it('presents a structured output as labelled text, a code block and a chart', async () => {
    const el = await renderPack('emitted-response')
    const text = el.textContent
    // The field labels and the text widgets carry the answer's content.
    expect(text).toContain('Question')
    expect(text).toContain('Answer')
    expect(text).toContain('what was the last pnl')
    expect(text).toContain('The most recent profit-and-loss snapshot')
    // The SQL renders in a code block, bound through the data model.
    expect(text).toContain('SELECT ts, pnl FROM main.pnl')
    expect(el.querySelector('pre code')).not.toBeNull()
    // The graph widget renders a chart carrying the rows.
    expect(el.querySelector('[data-a2ui-chart]')).not.toBeNull()
  })
})
