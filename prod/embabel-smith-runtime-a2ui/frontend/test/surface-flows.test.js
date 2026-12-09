// The headless renderer test: the unmodified official renderers present the emitter's live
// output — the fixtures the Java tests write to target/a2ui/ — for each rendered flow and for
// the fallback. It asserts real renderer components carry the run's content, not merely that a
// message array parsed.
import { existsSync, readFileSync } from 'node:fs'
import { afterEach, describe, expect, it } from 'vitest'
import { MessageProcessor } from '@a2ui/web_core'
import { basicCatalog } from '@a2ui/web_core/catalogs/basic/v1'
import { settleTree } from './dom-setup.js'
import '@a2ui/lit'

function emittedFixture(name) {
  const path = new URL(`../../target/a2ui/${name}.json`, import.meta.url)
  if (!existsSync(path)) {
    throw new Error(
      `missing ${path.pathname} — the Java tests write the emitter output there; run the Maven build, not npm test alone`,
    )
  }
  return JSON.parse(readFileSync(path, 'utf8'))
}

async function renderPack(messages) {
  const processor = new MessageProcessor([basicCatalog])
  processor.processMessages(messages)
  const surfaceId = messages[0].createSurface.surfaceId
  const el = document.createElement('a2ui-surface')
  document.body.appendChild(el)
  el.surface = processor.model.getSurface(surfaceId)
  await el.updateComplete
  await settleTree(el)
  return el
}

describe('the fallback presentation', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('presents the goal, the executed steps and the output as real components', async () => {
    const el = await renderPack(emittedFixture('emitted-fallback'))
    const text = el.renderRoot.textContent
    expect(text).toContain('explainerComplete')
    expect(text).toContain('writeExplainer')
    expect(text).toContain('excerpt')
    expect(el.renderRoot.querySelectorAll('a2ui-basic-text').length).toBeGreaterThan(0)
  })
})

describe('the detail flow', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('presents the goal, the executed steps and the output as real components', async () => {
    const el = await renderPack(emittedFixture('emitted-detail'))
    const text = el.renderRoot.textContent
    expect(text).toContain('explainerComplete')
    expect(text).toContain('writeExplainer')
    expect(text).toContain('excerpt')
    expect(el.renderRoot.querySelectorAll('a2ui-basic-text').length).toBeGreaterThan(0)
  })
})

describe('the list flow', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('shows one row of values per goal-output entry', async () => {
    const el = await renderPack(emittedFixture('emitted-list'))
    const text = el.renderRoot.textContent
    expect(text).toContain('First')
    expect(text).toContain('Second')
    expect(text).toContain('First body')
    expect(text).toContain('Second body')
    expect(el.renderRoot.querySelectorAll('[role="listitem"]')).toHaveLength(2)
  })
})

describe('the compare flow', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('shows one cell per binding per goal-output entry', async () => {
    const el = await renderPack(emittedFixture('emitted-compare'))
    const text = el.renderRoot.textContent
    expect(text).toContain('First')
    expect(text).toContain('Second')
    expect(text).toContain('First body')
    expect(text).toContain('Second body')
    expect(text).toContain('Title')
    expect(text).toContain('Body')
  })
})

describe('the timeline flow', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('presents each step as a card carrying the step output', async () => {
    const el = await renderPack(emittedFixture('emitted-timeline'))
    const text = el.renderRoot.textContent
    expect(text).toContain('explainerComplete')
    expect(text).toContain('writeExplainer')
    expect(text).toContain('wrote')
    // Card registers as the universal a2ui-card tag, not a catalog-specific a2ui-basic-* one.
    expect(el.renderRoot.querySelectorAll('a2ui-card').length).toBeGreaterThan(0)
  })
})

describe('the form flow', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('shows a labelled field and a submit button', async () => {
    const el = await renderPack(emittedFixture('emitted-form'))
    const field = el.renderRoot.querySelector('a2ui-basic-textfield')
    expect(field).not.toBeNull()
    expect(field.querySelector('label').textContent).toBe('Topic')
    const button = el.renderRoot.querySelector('a2ui-basic-button')
    expect(button).not.toBeNull()
    expect(button.textContent).toContain('Submit')
  })
})
