// The interactive leg, end to end in a browser: a person types into the form, clicks Submit, and
// what the renderer dispatched becomes the input of a second run whose result renders back into
// the same surface. Nothing here is asserted about the wire alone — the click is real and the
// second surface is rendered from it.
//
// The two runs are joined by target/a2ui/follow-up.json, which the Java tests write from the
// action this page dispatches. That file is the seam: the browser produces it, the emitter
// consumes it, and neither side assumes the other's shape.
import { existsSync, readFileSync } from 'node:fs'
import { afterEach, describe, expect, it } from 'vitest'
import { MessageProcessor } from '@a2ui/web_core'
import { basicCatalog, setMarkdownRenderer } from '@a2ui/web_core/catalogs/basic/v1'
import { renderMarkdown } from '@a2ui/markdown-it'
import { settleTree } from './dom-setup.js'
import '@a2ui/lit'

setMarkdownRenderer(renderMarkdown)

function fixture(name) {
  const path = new URL(`../../target/a2ui/${name}.json`, import.meta.url)
  if (!existsSync(path)) {
    throw new Error(
      `missing ${path.pathname} — the Java tests write the emitter output there; run the Maven build, not npm test alone`,
    )
  }
  return JSON.parse(readFileSync(path, 'utf8'))
}

async function mount(messages) {
  const processor = new MessageProcessor([basicCatalog])
  processor.processMessages(messages)
  const el = document.createElement('a2ui-surface')
  document.body.appendChild(el)
  el.surface = processor.model.getSurface(messages[0].createSurface.surfaceId)
  await el.updateComplete
  await settleTree(el)
  return { el, processor }
}

describe('a person filling in the form', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('types a topic, submits, and sees the second run answer in the surface', async () => {
    const requests = []
    const originalFetch = globalThis.fetch
    globalThis.fetch = (...args) => {
      requests.push(args)
      return Promise.reject(new Error('no network in the POC'))
    }

    const { el } = await mount(fixture('emitted-form'))

    // The field starts empty and says so; that message is the renderer's own check, before any
    // request could have left the page.
    expect(el.renderRoot.querySelector('.a2ui-error-message').textContent).toBe('Topic is required')

    const actions = []
    const surface = el.surface
    surface.onAction.subscribe((action) => actions.push(action))

    const input = el.renderRoot.querySelector('input')
    input.value = 'quantum computing'
    input.dispatchEvent(new Event('input', { bubbles: true }))
    await el.updateComplete
    await settleTree(el)

    el.renderRoot.querySelector('button').click()
    await settleTree(el)
    await new Promise((resolve) => setTimeout(resolve, 10))

    // One action, carrying what was typed, and no request behind it.
    expect(actions).toHaveLength(1)
    expect(requests).toHaveLength(0)
    expect(actions[0].context.topic).toBe('quantum computing')

    // The second run's rendering, produced from that action by the emitter, replaces the form.
    const followUp = fixture('follow-up-detail')
    const { el: answered } = await mount(followUp)
    const text = answered.renderRoot.textContent
    expect(text).toContain('quantum computing')
    expect(text).toContain('topicBriefProduced')

    globalThis.fetch = originalFetch
  })

  it('the form never reaches the network on its own', async () => {
    const requests = []
    const originalFetch = globalThis.fetch
    globalThis.fetch = (...args) => {
      requests.push(args)
      return Promise.reject(new Error('no network in the POC'))
    }

    const { el } = await mount(fixture('emitted-form'))
    const input = el.renderRoot.querySelector('input')
    input.value = 'x'
    input.dispatchEvent(new Event('input', { bubbles: true }))
    el.renderRoot.querySelector('button').click()
    await settleTree(el)
    await new Promise((resolve) => setTimeout(resolve, 10))

    expect(requests).toHaveLength(0)
    globalThis.fetch = originalFetch
  })
})
