// The a2ui-surface activity renderer: the run's ACTIVITY_SNAPSHOT content arrives as props,
// the renderer processes the operations through its v1.0 MessageProcessor and draws the
// surface, and a surface action crosses the wire as a new run. The copilotkit instance is
// the only wire the renderer touches, so the suite mocks it — the processor, the catalog and
// the <a2ui-surface> element stay real.
import { afterEach, describe, expect, it, vi } from 'vitest'
import '@a2ui/lit'
import { createApp, h, nextTick, ref } from 'vue'
import type { App } from 'vue'

const { runAgent } = vi.hoisted(() => ({ runAgent: vi.fn(async () => undefined) }))

vi.mock('@copilotkit/vue/v2', () => ({
  useCopilotKit: () => ({ copilotkit: { value: { runAgent } } }),
}))

const { A2uiSurfaceRenderer, a2uiSurfaceRenderer } = await import('../src/A2uiSurfaceRenderer')

// jsdom carries no constructable-stylesheet support; the surface element injects its styles
// through it, so the sheet records nothing and the surface renders unstyled.
if (typeof CSSStyleSheet !== 'undefined' && !CSSStyleSheet.prototype.replaceSync) {
  CSSStyleSheet.prototype.replaceSync = function replaceSync() {}
}

const BASIC_CATALOG_ID = 'https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json'

// A run's answer as the activity delivers it: one surface with its one Text component.
const OPERATIONS = [
  { version: '1.0', createSurface: { surfaceId: 'ui-1', catalogId: BASIC_CATALOG_ID } },
  {
    version: '1.0',
    updateComponents: {
      surfaceId: 'ui-1',
      components: [{ id: 'root', component: 'Text', text: 'The runtime answered' }],
    },
  },
]

// A repeated stream for the same surface: the createSurface comes again, so the renderer
// must drop it, and the root's text is updated — the surface draws the update.
const EXTENDED_OPERATIONS = [
  { version: '1.0', createSurface: { surfaceId: 'ui-1', catalogId: BASIC_CATALOG_ID } },
  {
    version: '1.0',
    updateComponents: {
      surfaceId: 'ui-1',
      components: [
        { id: 'root', component: 'Text', text: 'The runtime answered and added a note' },
      ],
    },
  },
]

// The agent the provider hands the renderer; the renderer reads only isRunning.
function fakeAgent(isRunning = false) {
  return { id: 'smith', isRunning }
}

async function settle() {
  // lit renders the surface's nodes on its own schedule.
  await new Promise((done) => setTimeout(done, 150))
  await nextTick()
}

let app: App | null = null

function mount(container: HTMLElement, content: unknown, agent: unknown = fakeAgent()) {
  app = createApp(h(A2uiSurfaceRenderer, {
    activityType: 'a2ui-surface',
    content,
    message: { id: 'msg-1' },
    agent,
  }))
  app.mount(container)
}

afterEach(() => {
  app?.unmount()
  app = null
  runAgent.mockReset()
  runAgent.mockImplementation(async () => undefined)
  document.body.innerHTML = ''
})

describe('the a2ui-surface activity renderer', () => {
  it('registers under the a2ui-surface activity type', () => {
    expect(a2uiSurfaceRenderer.activityType).toBe('a2ui-surface')
    // The provider parses an activity's content with the schema before it renders.
    expect(a2uiSurfaceRenderer.content.safeParse({ a2ui_operations: OPERATIONS }).success).toBe(true)
    expect(a2uiSurfaceRenderer.content.safeParse({}).success).toBe(true)
  })

  it('draws the run\'s surface beside the chat', async () => {
    const container = document.createElement('div')
    document.body.appendChild(container)
    mount(container, { a2ui_operations: OPERATIONS })
    await settle()
    expect(container.querySelector('[data-activity-type="a2ui-surface"]')).not.toBeNull()
    expect(container.querySelector('a2ui-surface')).not.toBeNull()
    expect(container.textContent).toContain('The runtime answered')
  })

  it('renders nothing until the run answers with operations', async () => {
    const container = document.createElement('div')
    document.body.appendChild(container)
    mount(container, {})
    await settle()
    // Vue leaves its comment placeholder where the renderer rendered nothing.
    expect(container.querySelector('a2ui-surface')).toBeNull()
    expect(container.textContent).toBe('')
  })

  it('reprocesses a repeated stream without re-creating the surface', async () => {
    const container = document.createElement('div')
    document.body.appendChild(container)
    const content = ref<{ a2ui_operations?: unknown[] }>({ a2ui_operations: OPERATIONS })
    app = createApp({
      render: () =>
        h(A2uiSurfaceRenderer, {
          activityType: 'a2ui-surface',
          content: content.value,
          message: { id: 'msg-1' },
          agent: fakeAgent(),
        }),
    })
    app.mount(container)
    await settle()
    content.value = { a2ui_operations: EXTENDED_OPERATIONS }
    await settle()
    // The repeated createSurface was dropped — otherwise processing would have thrown —
    // and the root's update stands.
    expect(container.querySelector('[data-testid="a2ui-error"]')).toBeNull()
    expect(container.textContent).toContain('The runtime answered and added a note')
  })

  it('dispatches a surface action as a new run', async () => {
    const container = document.createElement('div')
    document.body.appendChild(container)
    const agent = fakeAgent()
    mount(container, { a2ui_operations: OPERATIONS }, agent)
    await settle()
    const el = container.querySelector('a2ui-surface') as HTMLElement & { surface?: { dispatchAction(payload: unknown, sourceComponentId: string): Promise<void> } }
    await el.surface?.dispatchAction({ name: 'confirm', context: { answer: 'yes' } }, 'root')
    expect(runAgent).toHaveBeenCalledOnce()
    expect(runAgent.mock.calls[0][0]).toEqual({
      agent,
      forwardedProps: {
        a2uiAction: expect.objectContaining({ name: 'confirm', context: { answer: 'yes' } }),
      },
    })
  })

  it('drops an action while a run is in flight', async () => {
    const container = document.createElement('div')
    document.body.appendChild(container)
    mount(container, { a2ui_operations: OPERATIONS }, fakeAgent(true))
    await settle()
    const el = container.querySelector('a2ui-surface') as HTMLElement & { surface?: { dispatchAction(payload: unknown, sourceComponentId: string): Promise<void> } }
    await el.surface?.dispatchAction({ name: 'confirm', context: {} }, 'root')
    expect(runAgent).not.toHaveBeenCalled()
  })

  it('carries a processing failure on the error line', async () => {
    const container = document.createElement('div')
    document.body.appendChild(container)
    mount(container, {
      a2ui_operations: [
        { version: '1.0', updateComponents: { surfaceId: 'ui-1', components: 'not-an-array' } },
      ],
    })
    await settle()
    expect(container.querySelector('[data-testid="a2ui-error"]')?.textContent).toContain('A2UI render error')
  })
})
