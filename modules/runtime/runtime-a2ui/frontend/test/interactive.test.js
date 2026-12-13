// The interactive leg of the shipped surface: the required-field check fires in the renderer and
// gates the submit button, so an empty form dispatches nothing and no request leaves the page;
// filling the field re-enables the button and dispatches the action carrying the typed value.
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

describe('the form\'s local validation', () => {
  afterEach(() => {
    document.body.innerHTML = ''
    vi.unstubAllGlobals()
  })

  it('disables submission while a required field is empty, with no request leaving the page', async () => {
    const fetchCalls = []
    vi.stubGlobal('fetch', (...args) => {
      fetchCalls.push(args)
      return Promise.reject(new Error('no network in the test'))
    })

    const { el, surface } = await renderForm()
    const actions = []
    const subscription = surface.onAction.subscribe((action) => actions.push(action))

    // The empty required field fails the renderer-side check: the message the emitter carried
    // shows on the field, and the submit button — checkable like the field — disables itself.
    const errors = [...el.renderRoot.querySelectorAll('.a2ui-error-message')].map((e) => e.textContent)
    expect(errors).toContain('Topic is required')
    const button = el.renderRoot.querySelector('a2ui-basic-button button')
    expect(button.disabled).toBe(true)

    // A click on the disabled button dispatches nothing, so the page's action handler — the
    // only thing that would post a run request — never runs.
    button.click()
    await settleTree(el)
    expect(actions).toHaveLength(0)
    expect(fetchCalls).toHaveLength(0)

    subscription.unsubscribe()
  })

  it('enables submission once the required field is filled and dispatches the typed value', async () => {
    const fetchCalls = []
    vi.stubGlobal('fetch', (...args) => {
      fetchCalls.push(args)
      return Promise.reject(new Error('no network in the test'))
    })

    const { el, surface } = await renderForm()
    const actions = []
    const subscription = surface.onAction.subscribe((action) => actions.push(action))

    // Filling the field re-evaluates the checks: the button enables, and its click dispatches
    // the action with the value a new run would take as input. Rendering never fetches.
    const input = el.renderRoot.querySelector('input')
    input.value = 'quantum computing'
    input.dispatchEvent(new Event('input', { bubbles: true }))
    await el.updateComplete
    await settleTree(el)

    const button = el.renderRoot.querySelector('a2ui-basic-button button')
    expect(button.disabled).toBe(false)
    button.click()
    await settleTree(el)
    await new Promise((resolve) => setTimeout(resolve, 10))

    expect(actions).toHaveLength(1)
    expect(actions[0].name).toBe('submit')
    expect(actions[0].context.topic).toBe('quantum computing')
    expect(fetchCalls).toHaveLength(0)

    subscription.unsubscribe()
  })

  // The zero-counts above are only meaningful if the spy can see a request. Control: the same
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
