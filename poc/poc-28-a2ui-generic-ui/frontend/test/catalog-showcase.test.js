// The catalog showcase, rendered by the unmodified official renderer. The surface hides most of
// its components behind tabs, so this test clicks through each tab and confirms every Basic
// Catalog component actually mounts — then types into the topic field, submits, and checks the
// action the page would hand to a host. Nothing here is asserted about the wire alone.
import { existsSync, readFileSync } from 'node:fs'
import { afterEach, describe, expect, it } from 'vitest'
import { MessageProcessor } from '@a2ui/web_core'
import { basicCatalog, setMarkdownRenderer } from '@a2ui/web_core/catalogs/basic/v1'
import { renderMarkdown } from '@a2ui/markdown-it'
import { settleTree } from './dom-setup.js'
import '@a2ui/lit'

setMarkdownRenderer(renderMarkdown)

// The custom element each Basic Catalog component renders as.
const TAGS = {
  Text: 'a2ui-basic-text',
  Image: 'a2ui-image',
  Icon: 'a2ui-icon',
  Video: 'a2ui-video',
  AudioPlayer: 'a2ui-audioplayer',
  Row: 'a2ui-basic-row',
  Column: 'a2ui-basic-column',
  List: 'a2ui-list',
  Card: 'a2ui-card',
  Tabs: 'a2ui-tabs',
  Modal: 'a2ui-modal',
  Divider: 'a2ui-divider',
  Button: 'a2ui-basic-button',
  TextField: 'a2ui-basic-textfield',
  CheckBox: 'a2ui-checkbox',
  ChoicePicker: 'a2ui-choicepicker',
  Slider: 'a2ui-slider',
  DateTimeInput: 'a2ui-datetimeinput',
}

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

// Clicks the tab bar button whose title matches, then lets the newly active tab render.
async function clickTab(el, title) {
  const button = [...el.renderRoot.querySelectorAll('button[role="tab"]')]
    .find((b) => b.textContent.trim() === title)
  expect(button, `tab "${title}"`).toBeDefined()
  button.click()
  await el.updateComplete
  await settleTree(el)
}

function tagsPresent(el) {
  const present = new Set()
  for (const [name, tag] of Object.entries(TAGS)) {
    if (el.renderRoot.querySelector(tag)) {
      present.add(name)
    }
  }
  return present
}

describe('the catalog showcase surface', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders every Basic Catalog component across its tabs', async () => {
    const { el } = await mount(fixture('showcase'))
    const seen = tagsPresent(el)
    for (const title of ['Media', 'Overlay', 'Inputs']) {
      await clickTab(el, title)
      for (const tag of tagsPresent(el)) {
        seen.add(tag)
      }
    }
    // Back to Layout so the always-visible parts are asserted against a known state.
    await clickTab(el, 'Layout')
    expect(seen, 'components never rendered').toEqual(new Set(Object.keys(TAGS)))
  })

  it('types a topic, submits, and dispatches the follow-up action', async () => {
    const { el } = await mount(fixture('showcase'))
    const actions = []
    el.surface.onAction.subscribe((action) => actions.push(action))

    // The required check fires before any input, naming the field.
    expect(el.renderRoot.querySelector('.a2ui-error-message').textContent).toBe('Topic is required')

    const topicField = [...el.renderRoot.querySelectorAll('a2ui-basic-textfield')]
      .find((tf) => tf.querySelector('label')?.textContent === 'Topic')
    const input = topicField.querySelector('input')
    input.value = 'quantum computing'
    input.dispatchEvent(new Event('input', { bubbles: true }))
    await el.updateComplete
    await settleTree(el)

    const submitHost = [...el.renderRoot.querySelectorAll('a2ui-basic-button')]
      .find((b) => b.textContent.includes('Submit'))
    // The click handler lives on the native <button> inside the custom element, not on it.
    submitHost.querySelector('button').click()
    await settleTree(el)
    await new Promise((resolve) => setTimeout(resolve, 10))

    expect(actions).toHaveLength(1)
    expect(actions[0].name).toBe('submit')
    expect(actions[0].context.topic).toBe('quantum computing')
  })
})
