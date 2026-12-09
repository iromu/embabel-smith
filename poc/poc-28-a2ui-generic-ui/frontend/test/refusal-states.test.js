// The refusal states, rendered by the unmodified renderer: a tier block and a lifecycle
// block each render their reason rather than an empty surface. The fixtures are the
// emitter's output for the trace shape a real blocked run leaves behind — no steps, no
// output, the reason in error under the stable prefix.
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

describe('the refusal states', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('a tier block renders its reason, not an empty surface', async () => {
    const el = await renderPack(emittedFixture('emitted-tier-block'))
    const text = el.renderRoot.textContent
    expect(text).toContain('Run blocked by trust tier')
    expect(text).toContain("pack 'shell-runner' declares tool group(s) [shell]")
    expect(text).toContain('(granted: standard)')
  })

  it('a lifecycle block renders its reason, not an empty surface', async () => {
    const el = await renderPack(emittedFixture('emitted-lifecycle-block'))
    const text = el.renderRoot.textContent
    expect(text).toContain('Run blocked by lifecycle state')
    expect(text).toContain("retired pack 'explain'")
    expect(text).toContain('explicit rebuild')
  })

  // Each block must render its own reason: the same emitter, two different refusals, two
  // different surfaces.
  it('the two blocks render different reasons', async () => {
    const tierEl = await renderPack(emittedFixture('emitted-tier-block'))
    const tierText = tierEl.renderRoot.textContent
    document.body.innerHTML = ''
    const lifecycleEl = await renderPack(emittedFixture('emitted-lifecycle-block'))
    const lifecycleText = lifecycleEl.renderRoot.textContent
    expect(tierText).not.toEqual(lifecycleText)
  })
})
