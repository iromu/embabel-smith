// The shell's conversation and writes pane, mounted with the CopilotKit hooks mocked: the
// thread renders what the agent carries, a surface turn gains its chip and floor, and the
// pane shows the selected surface's operations. The mocks stand in for the provider — the
// real one needs a runtime endpoint; this suite proves the shell's own behavior.
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick } from 'vue'

const agentRef = { value: null }
const copilotkitRef = { value: null }

vi.mock('@copilotkit/vue/v2', () => ({
  useAgent: () => ({ agent: agentRef }),
  useCopilotKit: () => ({ copilotkit: copilotkitRef }),
  UseAgentUpdate: { OnMessagesChanged: 'messages', OnStateChanged: 'state', OnRunStatusChanged: 'status' },
}))

const { default: ShellLayout } = await import('../src/layouts/ShellLayout.vue')

// jsdom carries no matchMedia; the shell reads it to decide pane versus sheet.
globalThis.matchMedia = vi.fn(() => ({ matches: false, addEventListener: () => {}, removeEventListener: () => {} }))

const OPERATIONS = [
  { version: '1.0', createSurface: { surfaceId: 'ui-1', catalogId: 'https://a2ui.org/x' } },
  {
    version: '1.0',
    updateComponents: {
      surfaceId: 'ui-1',
      components: [{ id: 'root', component: 'Text', text: 'Hi' }],
    },
  },
]

let app = null

async function mountShell() {
  const container = document.createElement('div')
  document.body.appendChild(container)
  app = createApp(h(ShellLayout))
  app.mount(container)
  // The shell's mounted hook fetches the layout and goals; let those promises settle.
  await new Promise((resolve) => setTimeout(resolve, 0))
  await nextTick()
  return container
}

afterEach(() => {
  app?.unmount()
  app = null
  agentRef.value = null
  copilotkitRef.value = null
  document.body.innerHTML = ''
})

describe('ShellLayout', () => {
  it('shows the landing while the thread is empty', async () => {
    agentRef.value = { messages: [], state: {} }
    copilotkitRef.value = { renderActivityMessages: [] }
    globalThis.fetch = vi.fn(async (url) => ({
      ok: true,
      json: async () =>
        url === '/api/layout'
          ? {
              surface: [
                {
                  updateComponents: {
                    components: [
                      { id: 'title', component: 'Text', text: 'Embabel Smith' },
                      { id: 'starters', component: 'Column', children: ['s1'] },
                      { id: 's1', component: 'Text', text: 'Write a brief on the history of computing' },
                    ],
                  },
                },
              ],
            }
          : [],
    }))
    const el = await mountShell()
    expect(el.querySelector('.landing-title')?.textContent).toBe('Embabel Smith')
    expect(el.querySelectorAll('.starter').length).toBe(1)
    // No panel or rail before the first prompt: the landing takes the whole width.
    expect(el.querySelector('.writes-pane')).toBeNull()
    expect(el.querySelector('.rail')).toBeNull()
  })

  it('renders a surface turn with its chip, and the pane shows its operations', async () => {
    agentRef.value = {
      messages: [
        { id: 'm1', role: 'user', content: 'How many employees does Acme Corp have?' },
        { id: 'm2', role: 'activity', activityType: 'a2ui-surface', content: { a2ui_operations: OPERATIONS } },
      ],
      state: {},
    }
    // The surface turn renders through the provider's registered renderer; a stub stands in.
    const SurfaceStub = { template: '<div class="surface-stub">surface</div>' }
    copilotkitRef.value = {
      renderActivityMessages: [{ activityType: 'a2ui-surface', render: SurfaceStub }],
    }
    globalThis.fetch = vi.fn(async () => ({ ok: false, json: async () => ({}) }))
    const el = await mountShell()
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
})
