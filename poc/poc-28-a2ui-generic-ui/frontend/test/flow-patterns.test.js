// The list and form flows, rendered by the unmodified renderer from the Java-emitted
// fixtures. These tests record how each flow actually looks — not merely that it rendered:
// the list shows one row of values per goal-output entry, the form shows a labelled field
// and a submit button wired to dispatch the field values.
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

describe('the form flow', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('shows a labelled field and a submit button', async () => {
    const el = await renderPack(emittedFixture('emitted-form'))
    const field = el.renderRoot.querySelector('a2ui-basic-textfield')
    expect(field).not.toBeNull()
    expect(field.querySelector('label').textContent).toBe('Topic')
    expect(field.querySelector('input').value).toBe('')
    const button = el.renderRoot.querySelector('a2ui-basic-button')
    expect(button).not.toBeNull()
    expect(button.textContent).toContain('Submit')
  })
})
