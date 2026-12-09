// The surface holds its own state between runs: two runs' renderings through one processor, and
// each surface holds its own state — the form's typed value stays the form's, and the run that
// follows carries only its own content. A finished run's state cannot leak into the run that
// follows it, so nothing is resumed through the surface's state either.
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

describe('the surface holds its own state between runs', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('each run renders its own surface and keeps its own state', async () => {
    const formMessages = emittedFixture('emitted-form')
    const detailMessages = emittedFixture('emitted-detail')
    const processor = new MessageProcessor([basicCatalog])
    processor.processMessages([...formMessages, ...detailMessages])

    // The two runs carry distinct surface identities — read from the emissions, not assumed —
    // so neither surface is dropped for sharing an identity with the other.
    const formId = formMessages[0].createSurface.surfaceId
    const detailId = detailMessages[0].createSurface.surfaceId
    expect(formId).not.toEqual(detailId)

    const formSurface = processor.model.getSurface(formId)
    const detailSurface = processor.model.getSurface(detailId)
    expect(formSurface).toBeDefined()
    expect(detailSurface).toBeDefined()

    // The form surface is mounted and typed into: its state is the form's own.
    const formEl = document.createElement('a2ui-surface')
    document.body.appendChild(formEl)
    formEl.surface = formSurface
    await formEl.updateComplete
    await settleTree(formEl)

    const input = formEl.renderRoot.querySelector('input')
    input.value = 'quantum computing'
    input.dispatchEvent(new Event('input', { bubbles: true }))
    await formEl.updateComplete
    await settleTree(formEl)
    expect(formEl.renderRoot.querySelector('input').value).toBe('quantum computing')

    // The run that follows renders its own surface holding its own state: its own run's
    // content, and none of the finished run's.
    const detailEl = document.createElement('a2ui-surface')
    document.body.appendChild(detailEl)
    detailEl.surface = detailSurface
    await detailEl.updateComplete
    await settleTree(detailEl)

    const text = detailEl.renderRoot.textContent
    expect(text).toContain('explainerComplete')
    expect(text).not.toContain('quantum computing')
  })
})
