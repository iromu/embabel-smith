// The writes pane beside the conversation: the selected surface's operations as the JSON the
// surface received. Mounted standalone — the pane carries no CopilotKit dependency, it is
// props in and DOM out, plus the two buttons the shell listens to.
import { afterEach, describe, expect, it } from 'vitest'
import { createApp, h, nextTick } from 'vue'
import WritesPane from '../src/layouts/WritesPane.vue'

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

async function mountPane(props) {
  const emitted = {}
  const container = document.createElement('div')
  document.body.appendChild(container)
  app = createApp(
    h(WritesPane, {
      ...props,
      onCollapse: () => {
        emitted.collapse = true
      },
      onBack: () => {
        emitted.back = true
      },
    }),
  )
  app.mount(container)
  await nextTick()
  return { container, emitted }
}

afterEach(() => {
  app?.unmount()
  app = null
  document.body.innerHTML = ''
})

describe('WritesPane', () => {
  it('shows the operations as the JSON the surface received', async () => {
    const { container } = await mountPane({ title: 'The runtime wrote', operations: OPERATIONS })
    expect(container.textContent).toContain('The runtime wrote')
    expect(container.textContent).toContain('A2UI JSON · 2 operations')
    expect(container.textContent).toContain('createSurface')
    expect(container.querySelector('pre')).not.toBeNull()
  })

  it('shows the status while no operations have arrived', async () => {
    const { container } = await mountPane({
      title: 'The runtime is writing',
      operations: [],
      status: 'The run is in flight; its operations arrive when it answers.',
    })
    expect(container.textContent).toContain('The run is in flight')
    expect(container.querySelector('pre')).toBeNull()
  })

  it('tells the shell when the panel is collapsed or the sheet closed', async () => {
    const { container, emitted } = await mountPane({ title: 'The runtime wrote', operations: OPERATIONS })
    container.querySelector('.pane-collapse').click()
    container.querySelector('.pane-back').click()
    await nextTick()
    expect(emitted.collapse).toBe(true)
    expect(emitted.back).toBe(true)
  })
})
