// Two real packs from agent-specs/, rendered through the one code path and presented by the
// unmodified renderer. The Java test pins that the component graph is a function of the flow
// and not of the pack; this test proves both renderings actually present their own content.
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

function textsOf(el) {
  return [...el.renderRoot.querySelectorAll('a2ui-basic-text')].map(t => t.textContent.trim())
}

describe('the generic path over two real packs', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('presents the explainer pack with its own goal and steps', async () => {
    const el = await renderPack(emittedFixture('emitted-explainer'))
    const texts = textsOf(el)
    expect(texts).toContain('explainerComplete')
    expect(texts).toContain('extractTopic')
    expect(texts).toContain('writeExplainer')
    expect(texts).toContain('The output of explainerComplete')
  })

  it('presents the arithmetic pack with its own goal and steps', async () => {
    const el = await renderPack(emittedFixture('emitted-arithmetic'))
    const texts = textsOf(el)
    expect(texts).toContain('arithmeticAnswered')
    expect(texts).toContain('compute')
    expect(texts).toContain('The output of arithmeticAnswered')
  })
})
