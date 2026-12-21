// The shell's conversation and writes pane, mounted with the A2A leg mocked: the landing
// reads the layout document and the agent card's skills, a sent prompt crosses the mocked
// stream, and a surface answer gains its chip, its floor, and the pane. The mocks stand in
// for the wire — the client itself is proved in surface-flows.test.js; this suite proves the
// shell's own behavior.
import { afterEach, describe, expect, it, vi } from 'vitest'
import '@a2ui/lit'
import { createApp, h, nextTick } from 'vue'

// The stream is the only wire the shell touches; draftTextOf stays real — it is a pure read.
vi.mock('../src/a2a-client.js', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, streamRun: vi.fn() }
})

const { streamRun } = await import('../src/a2a-client.js')
const { default: ShellLayout } = await import('../src/layouts/ShellLayout.vue')

// jsdom carries no matchMedia; the shell reads it to decide pane versus sheet.
globalThis.matchMedia = vi.fn(() => ({ matches: false, addEventListener: () => {}, removeEventListener: () => {} }))

// Vitest's jsdom carries no localStorage; an in-memory stand-in keeps the shell's stored
// pane choice exercised rather than caught by its storage guards.
function memoryStorage() {
  const store = new Map()
  return {
    getItem: (key) => (store.has(key) ? store.get(key) : null),
    setItem: (key, value) => store.set(key, String(value)),
    removeItem: (key) => store.delete(key),
    clear: () => store.clear(),
  }
}
globalThis.localStorage = memoryStorage()

// jsdom carries no constructable-stylesheet support; the surface element injects its styles
// through it, so the sheet records nothing and the surface renders unstyled.
if (typeof CSSStyleSheet !== 'undefined' && !CSSStyleSheet.prototype.replaceSync) {
  CSSStyleSheet.prototype.replaceSync = function replaceSync() {}
}

const BASIC_CATALOG_ID = 'https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json'

// A run's answer as the stream delivers it: the emitter's messages, one surface among them.
const OPERATIONS = [
  { version: '1.0', createSurface: { surfaceId: 'ui-1', catalogId: BASIC_CATALOG_ID } },
  {
    version: '1.0',
    updateComponents: {
      surfaceId: 'ui-1',
      components: [{ id: 'root', component: 'Text', text: 'Hi' }],
    },
  },
]

// The draft as the stream types it: the smith-draft surface with its one Text component.
const DRAFT_MESSAGES = [
  { version: '1.0', createSurface: { surfaceId: 'smith-draft', catalogId: BASIC_CATALOG_ID } },
  {
    version: '1.0',
    updateComponents: {
      surfaceId: 'smith-draft',
      components: [{ id: 'draftText', component: 'Text', text: 'Quantum widgets are tiny energy sips' }],
    },
  },
]

// The page's two reads: the layout document and the agent card whose skills are the goals.
function pageFetch({ skills = [] } = {}) {
  return vi.fn(async (url) => {
    if (url === '/api/layout') {
      return {
        ok: true,
        json: async () => ({
          greeting: 'Ready when you are',
          surface: [
            {
              updateComponents: {
                components: [
                  { id: 'starters', component: 'Column', children: ['s1'] },
                  { id: 's1', component: 'Text', text: 'Write a brief on the history of computing' },
                ],
              },
            },
          ],
        }),
      }
    }
    if (url === '/a2a/.well-known/agent-card.json') {
      return { ok: true, json: async () => ({ name: 'smith', skills: skills.map((name) => ({ name, id: name })) }) }
    }
    return { ok: false, status: 404, json: async () => ({}) }
  })
}

let app = null

async function mountShell() {
  const container = document.createElement('div')
  document.body.appendChild(container)
  app = createApp(h(ShellLayout))
  app.mount(container)
  // The shell's mounted hook fetches the layout and the card; let those promises settle.
  await new Promise((resolve) => setTimeout(resolve, 0))
  await nextTick()
  return container
}

async function sendPrompt(el, text) {
  const textarea = el.querySelector('.composer textarea')
  textarea.value = text
  textarea.dispatchEvent(new Event('input'))
  await nextTick()
  el.querySelector('.composer button').click()
  await nextTick()
}

afterEach(() => {
  app?.unmount()
  app = null
  streamRun.mockReset()
  localStorage.clear()
  document.body.innerHTML = ''
})

describe('ShellLayout', () => {
  it('shows the landing while the thread is empty, with the card goals in the composer', async () => {
    globalThis.fetch = pageFetch({ skills: ['write-explainer', 'draft-brief'] })
    const el = await mountShell()
    expect(el.querySelector('.landing-title')?.textContent).toBe('Ready when you are')
    expect(el.querySelectorAll('.starter').length).toBe(1)
    const options = [...el.querySelectorAll('.composer select option')].map((option) => option.value)
    expect(options).toEqual(['', 'write-explainer', 'draft-brief'])
    // No panel or rail before the first prompt: the landing takes the whole width.
    expect(el.querySelector('.writes-pane')).toBeNull()
    expect(el.querySelector('.rail')).toBeNull()
  })

  it('renders a surface turn with its chip, and the pane shows its operations', async () => {
    globalThis.fetch = pageFetch()
    streamRun.mockResolvedValue({ taskId: 'run-1', state: 'completed', error: null, text: null, a2uiMessages: OPERATIONS })
    const el = await mountShell()
    await sendPrompt(el, 'How many employees does Acme Corp have?')
    // The run crossed the wire once, with the page's text.
    expect(streamRun).toHaveBeenCalledOnce()
    expect(streamRun.mock.calls[0][0].text).toBe('How many employees does Acme Corp have?')
    // The user turn is a bubble; the surface turn gains the chip over its floor.
    expect(el.querySelector('.turn-user .bubble')?.textContent).toContain('Acme Corp')
    const chip = el.querySelector('.surface-chip')
    expect(chip?.textContent).toContain('2 operations')
    expect(el.querySelector('.surface-floor')).not.toBeNull()
    // The pane opened by itself for the newest surface and shows its operations as JSON.
    const pane = el.querySelector('.writes-pane')
    expect(pane?.textContent).toContain('The runtime wrote')
    expect(pane?.textContent).toContain('A2UI JSON · 2 operations')
    expect(pane?.querySelector('pre')?.textContent).toContain('createSurface')
    // Collapsing leaves the rail behind.
    pane.querySelector('.pane-collapse').click()
    await nextTick()
    expect(el.querySelector('.writes-pane')).toBeNull()
    expect(el.querySelector('.rail')?.textContent).toContain('2 operations')
  })

  it('types the reply draft while the run is in flight, and hides it once the run ends', async () => {
    globalThis.fetch = pageFetch()
    // The run settles only when the test says so: in flight it keeps the draft on screen,
    // and its end takes the draft away.
    let resolveRun = null
    let onEvent = null
    streamRun.mockImplementation((options) => {
      onEvent = options.onEvent
      return new Promise((resolve) => {
        resolveRun = resolve
      })
    })
    const el = await mountShell()
    await sendPrompt(el, 'Explain quantum widgets')
    // The stream carries the run's lines and types the draft into the smith-draft surface.
    onEvent({ kind: 'progress', text: 'Planning the run\nRetrieving sources' })
    onEvent({ kind: 'draft', messages: DRAFT_MESSAGES })
    await nextTick()
    const lines = [...el.querySelectorAll('.progress-line')].map((line) => line.textContent)
    expect(lines).toEqual(['Planning the run', 'Retrieving sources'])
    const bubble = el.querySelector('.bubble--draft')
    expect(bubble?.textContent).toContain('Quantum widgets are tiny energy sips')
    expect(bubble?.querySelector('.caret')).not.toBeNull()
    // The run answers: the draft gives its place to the answer and leaves the thread.
    resolveRun({ taskId: 'run-2', state: 'completed', error: null, text: 'Quantum widgets explained.', a2uiMessages: null })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await nextTick()
    expect(el.querySelector('.bubble--draft')).toBeNull()
    expect(el.querySelector('.turn-assistant .bubble')?.textContent).toBe('Quantum widgets explained.')
    expect(el.querySelector('.progress')).toBeNull()
  })

  it('carries a failed run on the error line', async () => {
    globalThis.fetch = pageFetch()
    streamRun.mockRejectedValue(new Error('the endpoint answered 503'))
    const el = await mountShell()
    await sendPrompt(el, 'Try again')
    expect(el.querySelector('.shell-error')?.textContent).toBe('the endpoint answered 503')
    // The composer is free again: a failed run leaves nothing in flight.
    expect(el.querySelector('.composer')?.classList.contains('composer--running')).toBe(false)
  })
})
