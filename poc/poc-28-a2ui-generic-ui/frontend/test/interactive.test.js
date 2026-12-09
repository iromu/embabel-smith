// The interactive case: a form whose required field validates in the renderer — no request
// leaves the page — and whose submission is dispatched as an action carrying the resolved
// value, the input a new run would start with.
import { existsSync, readFileSync } from 'node:fs'
import { afterEach, describe, expect, it, vi } from 'vitest'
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

async function renderForm() {
  const messages = emittedFixture('emitted-form')
  const processor = new MessageProcessor([basicCatalog])
  processor.processMessages(messages)
  const surface = processor.model.getSurface(messages[0].createSurface.surfaceId)
  const el = document.createElement('a2ui-surface')
  document.body.appendChild(el)
  el.surface = surface
  await el.updateComplete
  await settleTree(el)
  return { el, surface }
}

describe('the interactive case', () => {
  afterEach(() => {
    document.body.innerHTML = ''
    vi.unstubAllGlobals()
  })

  it('validates the required field in the renderer with no request leaving the page', async () => {
    const fetchCalls = []
    vi.stubGlobal('fetch', (...args) => {
      fetchCalls.push(args)
      return Promise.reject(new Error('no network in the POC'))
    })

    const { el } = await renderForm()

    // The required field is empty, so the renderer-side check marks it invalid and shows the
    // message the declaration carried — all without a request leaving the page.
    const errors = [...el.renderRoot.querySelectorAll('.a2ui-error-message')].map((e) => e.textContent)
    expect(errors).toContain('Topic is required')
    expect(fetchCalls).toHaveLength(0)
  })

  it('dispatches the submission as an action carrying the value a new run would take as input', async () => {
    const fetchCalls = []
    vi.stubGlobal('fetch', (...args) => {
      fetchCalls.push(args)
      return Promise.reject(new Error('no network in the POC'))
    })

    const { el, surface } = await renderForm()
    const actions = []
    const subscription = surface.onAction.subscribe((action) => actions.push(action))

    // Filling the field re-evaluates the renderer-side check; the value lands in the data
    // model the submission's context reads from.
    const input = el.renderRoot.querySelector('input')
    input.value = 'quantum computing'
    input.dispatchEvent(new Event('input', { bubbles: true }))
    await el.updateComplete
    await settleTree(el)

    el.renderRoot.querySelector('button').click()
    await settleTree(el)
    await new Promise((resolve) => setTimeout(resolve, 10))

    expect(actions).toHaveLength(1)
    expect(actions[0].name).toBe('submit')
    expect(actions[0].context.topic).toBe('quantum computing')
    expect(fetchCalls).toHaveLength(0)

    subscription.unsubscribe()
  })

  // The zero-count above is only meaningful if the spy can see a request. Control: the same
  // spy, one deliberate call, must count it.
  it('the network spy counts a request when one is made', async () => {
    const fetchCalls = []
    vi.stubGlobal('fetch', (...args) => {
      fetchCalls.push(args)
      return Promise.resolve()
    })
    await fetch('https://example.invalid/control')
    expect(fetchCalls).toHaveLength(1)
  })
})
