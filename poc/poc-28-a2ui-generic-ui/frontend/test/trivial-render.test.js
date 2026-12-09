// The claim's first link: the pinned official renderers, unmodified, present a hand-written
// v1.0 message array. The array is written by hand here on purpose — the emitter that produces
// one from a TraceRecord is the next task, and this test must not depend on it.
import { afterEach, describe, expect, it } from 'vitest'
import { MessageProcessor } from '@a2ui/web_core'
import { basicCatalog } from '@a2ui/web_core/catalogs/basic/v1'
import { settleTree } from './dom-setup.js'
import '@a2ui/lit'

async function mountSurface(processor, surfaceId) {
  const surface = processor.model.getSurface(surfaceId)
  const el = document.createElement('a2ui-surface')
  document.body.appendChild(el)
  el.surface = surface
  await el.updateComplete
  await settleTree(el)
  return el
}

describe('the trivial render', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders a hand-written message array with real renderer components', async () => {
    const processor = new MessageProcessor([basicCatalog])
    processor.processMessages([
      {
        version: '1.0',
        createSurface: {
          surfaceId: 'trivial',
          catalogId: basicCatalog.id,
        },
      },
      {
        version: '1.0',
        updateComponents: {
          surfaceId: 'trivial',
          components: [
            { id: 'root', component: 'Column', children: ['heading', 'body'] },
            { id: 'heading', component: 'Text', text: 'Heading from the wire' },
            { id: 'body', component: 'Text', text: { '@path': '/body' } },
          ],
        },
      },
      {
        version: '1.0',
        updateDataModel: {
          surfaceId: 'trivial',
          value: { body: 'Body bound through the data model' },
        },
      },
    ])

    const el = await mountSurface(processor, 'trivial')

    const texts = el.renderRoot.querySelectorAll('a2ui-basic-text')
    expect(texts).toHaveLength(2)
    expect(texts[0].textContent).toContain('Heading from the wire')
    expect(texts[1].textContent).toContain('Body bound through the data model')
  })
})
