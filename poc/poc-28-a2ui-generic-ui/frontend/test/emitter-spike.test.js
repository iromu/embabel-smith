// The claim's headless half: the message array the Java emitter produced on this run (handed
// over through target/a2ui/, so this test always consumes the live emitter output) is presented
// by the unmodified official renderer with real components. The negative control proves the
// harness fails on a malformed array instead of quietly rendering nothing.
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

async function mountSurface(processor, surfaceId) {
  const surface = processor.model.getSurface(surfaceId)
  const el = document.createElement('a2ui-surface')
  document.body.appendChild(el)
  el.surface = surface
  await el.updateComplete
  await settleTree(el)
  return el
}

describe('the emitter spike', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('presents the emitted array with real renderer components', async () => {
    const processor = new MessageProcessor([basicCatalog])
    processor.processMessages(emittedFixture('emitted-detail'))

    const el = await mountSurface(processor, 'run-detail-1')

    const texts = [...el.renderRoot.querySelectorAll('a2ui-basic-text')].map(t => t.textContent.trim())
    expect(texts).toContain('Goal')
    expect(texts).toContain('explainerComplete')
    expect(texts).toContain('Steps')
    expect(texts).toContain('userInput')
    expect(texts).toContain('backgroundMessage')
    expect(texts).toContain('completed')
    expect(texts).toContain('Output')
    expect(texts).toContain('The explainer output excerpt')
    expect(texts.filter(t => t === 'completed')).toHaveLength(2)
  })

  it('refuses a malformed array instead of rendering nothing', () => {
    const processor = new MessageProcessor([basicCatalog])
    expect(() =>
      processor.processMessages([
        { version: '1.0', createSurface: { surfaceId: 'bad', catalogId: basicCatalog.id } },
        {
          version: '1.0',
          updateComponents: {
            surfaceId: 'bad',
            components: [{ id: 'root', component: 'Card' }],
          },
        },
      ]),
    ).toThrow()
  })
})
