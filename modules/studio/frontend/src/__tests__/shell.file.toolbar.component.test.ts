// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0


import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, QTooltip, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { loadedPack } from '../workspace/graph'
import { openStoredPack, saveLoadedPack } from '../composables/usePackFiles'
import { nodes, state } from '../composables/useWorkspace'
import type { ComposePack } from '../compose/model'

// jsdom has no ResizeObserver; Quasar's QResizeObserver and Vue Flow both need it to render.
vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

vi.mock('../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/client')>()
  return {
    ...actual,
    getStatus: vi.fn(),
    listModels: vi.fn(),
    listSources: vi.fn(),
    listPacks: vi.fn(),
    listGoals: vi.fn(),
    listSkills: vi.fn(),
    listStoredSpecs: vi.fn(),
    loadStoredPack: vi.fn(),
    savePack: vi.fn(),
    downloadPackZip: vi.fn(),
    uploadPackFiles: vi.fn(),
    traces: vi.fn(),
    simulate: vi.fn(),
    run: vi.fn(),
    checkTrust: vi.fn(),
  }
})

const getStatus = api.getStatus as Mock
const listModels = api.listModels as Mock
const listSources = api.listSources as Mock
const listSkills = api.listSkills as Mock
const listStoredSpecs = api.listStoredSpecs as Mock
const loadStoredPack = api.loadStoredPack as Mock
const savePack = api.savePack as Mock
const downloadPackZip = api.downloadPackZip as Mock
const uploadPackFiles = api.uploadPackFiles as Mock
const traces = api.traces as Mock

const PACK: ComposePack = {
  manifest: { name: 'pipeline', version: '1.0.0' },
  goal: { stepType: 'goal', name: 'pipeline', description: '', outputTypeName: 'Result', export: true },
  steps: [
    {
      stepType: 'action',
      name: 'draft',
      description: '',
      inputTypeNames: ['UserInput'],
      outputTypeName: 'Draft',
      prompt: '',
    },
  ],
  types: [],
}

const STORED = [
  { name: 'pipeline', kind: 'spec', goal: 'Ship it', steps: 2, agents: 1, skills: 1, savedAt: '2026-12-03T18:04:12Z' },
  { name: 'ui-verify-pack', kind: 'spec', goal: 'Insight', steps: 2, agents: 1, skills: 0, savedAt: '2026-12-03T18:04:12Z' },
  { name: 'crew', kind: 'agents-pack', goal: 'decision', steps: 5, agents: 3, skills: 2, savedAt: '2026-12-04T09:17:04Z' },
]

const mounted: ReturnType<typeof mount>[] = []

/** The shell as the app runs it, canvas in view, so the header cluster is on screen. */
async function mountShell() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/', name: 'home', component: { render: () => null }, meta: { canvas: true } }],
  })
  router.push('/')
  await router.isReady()
  const wrapper = mount(App, { global: { plugins: [router, [Quasar, { plugins: { Notify } }]] } })
  mounted.push(wrapper)
  await flushPromises()
  // The shell boots onto the start screen and opens nothing by itself; the toolbar's save and
  // export gate on a loaded pack, so the shell holds one the way the UI would put it there.
  state.view = 'canvas'
  await openStoredPack('pipeline')
  await flushPromises()
  return wrapper
}

function tool(wrapper: ReturnType<typeof mount>, label: string) {
  return wrapper.get(`button[aria-label="${label}"]`)
}

const ICON = {
  import: 'file_upload',
  open: 'folder_open',
  save: 'save',
  export: 'download',
} as const

/** A file as the folder picker hands it over: bytes, and the path relative to the picked folder. */
function picked(path: string): File {
  const file = new File(['x'], path.split('/').pop() as string, { type: 'text/yaml' })
  Object.defineProperty(file, 'webkitRelativePath', { value: path, configurable: true })
  return file
}

/** Hands the hidden input a picked folder's files and lets the change handler run. */
async function pickFolder(wrapper: ReturnType<typeof mount>, files: File[]): Promise<void> {
  const input = wrapper.get('input[type="file"]')
  Object.defineProperty(input.element, 'files', { value: files, configurable: true })
  await input.trigger('change')
  await flushPromises()
}

/**
 * Presses the preview dialog's Import button. The pick only opens the dialog; nothing is stored
 * until this is pressed. The dialog portals its content to the body, so the button is reached
 * there rather than through the wrapper.
 */
async function confirmPreview(): Promise<void> {
  const button = document.body.querySelector('[data-test="import-preview-confirm"]') as HTMLElement
  button.click()
  await flushPromises()
}

/** Whatever the shell said out loud — a notification is how an action reports. */
function said(): string {
  return [...document.querySelectorAll('.q-notification')].map((n) => n.textContent ?? '').join(' ')
}

/** The tooltips currently on screen. They are only on screen when a test has asked for one. */
function tooltips(): string {
  return [...document.querySelectorAll('.q-tooltip')].map((n) => n.textContent ?? '').join(' ')
}

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true })
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listSkills.mockResolvedValue([])
  listStoredSpecs.mockResolvedValue(STORED)
  loadStoredPack.mockResolvedValue({ pack: PACK, error: null })
  savePack.mockResolvedValue({ ok: true, name: 'pipeline', error: null })
  downloadPackZip.mockResolvedValue(new Blob(['zip'], { type: 'application/zip' }))
  uploadPackFiles.mockResolvedValue({ ok: true, imported: [{ name: 'ui-verify-pack', path: 'ui-verify-pack' }], failed: [], error: null })
  traces.mockResolvedValue([])
  loadedPack.value = null
  state.queue = []
  state.running = false
  state.pack = 'coding-agent'
  state.dirty = false
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  // Clear the popups a mount left behind, but not the containers Quasar caches: Notify keeps one
  // #q-notify node for the life of the process, and wiping it out of the document makes every later
  // notification invisible rather than absent.
  document.querySelectorAll('body > .q-tooltip').forEach((n) => n.remove())
  document.querySelectorAll('#q-notify .q-notifications__list').forEach((n) => {
    n.innerHTML = ''
  })
})

describe('the header file toolbar', () => {
  it('offers the four file actions by name, inside the header', async () => {
    const wrapper = await mountShell()
    const head = wrapper.get('header.shell__head')

    const labels = [
      'Import agents from this computer',
      'Open a pack from the database',
      'Save the loaded pack to the database',
      'Export the loaded pack as a zip',
    ]
    for (const label of labels) {
      // In the header, not floated over the canvas: the cluster is the header's own child.
      expect(head.find(`button[aria-label="${label}"]`).exists()).toBe(true)
    }
    for (const icon of Object.values(ICON)) {
      expect(head.html()).toContain(icon)
    }
  })

  it('disables Save and Export against an empty workspace, and names the reason', async () => {
    // Nothing loads: the store answers with no pack, which is the state the buttons must be honest about.
    loadStoredPack.mockResolvedValue({ pack: null, error: null })
    const wrapper = await mountShell()
    expect(loadedPack.value).toBeNull()

    for (const label of ['Save the loaded pack to the database', 'Export the loaded pack as a zip']) {
      const button = tool(wrapper, label)
      expect(button.attributes('disabled')).toBeDefined()
      // The reason rides on the slot around the button: a disabled button never fires hover, so a
      // tooltip inside it could never be read.
      const slot = button.element.parentElement as Element
      expect(slot.getAttribute('data-off')).toBe('1')
    }

    // And the reason reaches the screen: showing the tooltips those slots carry prints it.
    for (const tip of wrapper.findAllComponents(QTooltip)) (tip.vm as { show?: () => void }).show?.()
    await flushPromises()
    expect(tooltips()).toContain('Nothing loaded — open a pack from the database first.')

    // And the action itself stays honest when called anyway: nothing goes to the backend.
    const report = await saveLoadedPack()
    expect(report.message).toBe('Nothing loaded')
    expect(savePack).not.toHaveBeenCalled()

    expect(tool(wrapper, 'Import agents from this computer').attributes('disabled')).toBeUndefined()
    expect(tool(wrapper, 'Open a pack from the database').attributes('disabled')).toBeUndefined()
  })

  it('sends the loaded pack on Save and reports the database’s rejection with its reason', async () => {
    const wrapper = await mountShell()
    savePack.mockResolvedValue({ ok: false, name: null, error: 'pack name must not be blank' })

    await tool(wrapper, 'Save the loaded pack to the database').trigger('click')
    await vi.waitFor(() => expect(said()).toContain('pack name must not be blank'))

    expect(savePack).toHaveBeenCalledWith({ pack: PACK })
    expect(said()).toContain('refused')
    // A rejection is not a save: the header's saved-at time is still the one it had before the try.
    expect(state.savedAt).not.toBe('just now')
  })

  it('carries a planner edited on the agent node into the pack it saves', async () => {
    const wrapper = await mountShell()
    // The inspector writes the planner onto the node the canvas holds; the save has to carry that
    // edit into the pack it sends, or the choice dies with the canvas and the store never sees it.
    const planner = nodes.value
      .find((n) => n.id === 'agent:pipeline')
      ?.data.fields.find((f) => f.key === 'planner')
    expect(planner).toBeDefined()
    if (planner) planner.value = 'UTILITY'

    await tool(wrapper, 'Save the loaded pack to the database').trigger('click')
    await vi.waitFor(() => expect(savePack).toHaveBeenCalledTimes(1))

    const sent = (savePack.mock.calls[0][0] as { pack: ComposePack }).pack
    expect(sent.manifest.defaultPlanner).toBe('UTILITY')
  })

  it('asks for the zip on Export and hands the browser a file named after the pack', async () => {
    const clicks: string[] = []
    // jsdom implements neither object URLs nor download navigation, so those two browser halves are
    // stood in for; the request the app makes and the name it puts on the anchor are its own doing.
    const create = URL.createObjectURL
    const revoke = URL.revokeObjectURL
    const click = HTMLElement.prototype.click
    URL.createObjectURL = (() => 'blob:studio/pipeline.zip') as typeof URL.createObjectURL
    URL.revokeObjectURL = (() => undefined) as typeof URL.revokeObjectURL
    HTMLElement.prototype.click = function (this: HTMLElement) {
      clicks.push((this as HTMLAnchorElement).download)
    }

    const wrapper = await mountShell()
    await tool(wrapper, 'Export the loaded pack as a zip').trigger('click')
    await vi.waitFor(() => expect(clicks).toEqual(['pipeline.zip']))

    HTMLElement.prototype.click = click
    URL.createObjectURL = create
    URL.revokeObjectURL = revoke

    expect(downloadPackZip).toHaveBeenCalledWith('pipeline')
    expect(said()).toContain('pipeline.zip')
  })

  it('lists the stored specs on Open, agent specs and multi-agent specs in one list', async () => {
    const wrapper = await mountShell()
    // The first pack the shell loaded at mount is the one the menu is showing as current.
    await tool(wrapper, 'Open a pack from the database').trigger('click')
    await flushPromises()

    const items = document.body.querySelectorAll('.q-item__label')
    const names = [...items].map((n) => n.textContent ?? '')
    expect(names).toContain('ui-verify-pack')
    expect(names).toContain('pipeline')
    // The multi-agent spec stands in the same list, with the same four counts under its name.
    expect(names).toContain('crew')
    expect(document.body.textContent).toContain('goal decision · 5 steps · 3 agents · 2 skills')
    expect(document.body.textContent).toContain('goal Ship it · 2 steps · 1 agent · 1 skill')

    loadStoredPack.mockResolvedValue({ pack: { ...PACK, manifest: { name: 'ui-verify-pack', version: '1.0.0' } }, error: null })
    const target = [...document.body.querySelectorAll('.q-item')].find((i) => i.textContent?.includes('ui-verify-pack')) as HTMLElement
    target.click()
    await vi.waitFor(() => expect(state.pack).toBe('ui-verify-pack'))

    expect(loadStoredPack).toHaveBeenCalledWith('ui-verify-pack')
    expect(loadedPack.value?.manifest.name).toBe('ui-verify-pack')
    expect(said()).toContain('Opened from the database')
  })

  it('reports what the store found wrong with a pack it opened', async () => {
    const wrapper = await mountShell()
    await tool(wrapper, 'Open a pack from the database').trigger('click')
    await flushPromises()

    loadStoredPack.mockResolvedValue({
      pack: { ...PACK, manifest: { name: 'ui-verify-pack', version: '1.0.0' } },
      error: null,
      warnings: ["input type 'Ghost' is neither framework-provided nor declared in types/"],
    })
    const target = [...document.body.querySelectorAll('.q-item')].find((i) => i.textContent?.includes('ui-verify-pack')) as HTMLElement
    target.click()
    await vi.waitFor(() => expect(state.pack).toBe('ui-verify-pack'))

    expect(said()).toContain('1 spec issue')
    expect(said()).toContain('Ghost')
  })

  it('posts the picked folder with each file named by its path inside the folder', async () => {
    const wrapper = await mountShell()
    await pickFolder(wrapper, [picked('ui-verify-pack/manifest.yml'), picked('ui-verify-pack/steps/insight.yml')])
    await confirmPreview()

    expect(uploadPackFiles).toHaveBeenCalledTimes(1)
    const form = uploadPackFiles.mock.calls[0][0] as FormData
    expect([...(form.getAll('files') as File[])].map((f) => f.name)).toEqual([
      'ui-verify-pack/manifest.yml',
      'ui-verify-pack/steps/insight.yml',
    ])
    expect(form.get('prefix')).toBe('ui-verify-pack')
  })

  it('renders a partial import as the partial success it was, and opens what arrived', async () => {
    const wrapper = await mountShell()
    uploadPackFiles.mockResolvedValue({
      ok: false,
      imported: [
        { name: 'alpha', path: 'alpha' },
        { name: 'beta', path: 'beta' },
      ],
      failed: [{ path: 'gamma/manifest.yml', reason: 'no exported goal' }],
      error: null,
    })

    await pickFolder(wrapper, [picked('alpha/manifest.yml'), picked('beta/manifest.yml'), picked('gamma/manifest.yml')])
    await confirmPreview()

    expect(said()).toContain('Imported 2 agents')
    expect(said()).toContain('1 not imported')
    expect(said()).toContain('gamma/manifest.yml: no exported goal')
    // The spec list is re-read and the first thing that landed is what the canvas now shows.
    await vi.waitFor(() => expect(listStoredSpecs).toHaveBeenCalled())
    expect(loadStoredPack).toHaveBeenCalledWith('alpha')
  })

  it('marks a process.yml folder as the multi-agent it is', async () => {
    const wrapper = await mountShell()
    await pickFolder(wrapper, [picked('crew/process.yml'), picked('crew/agents/greeter/manifest.yml')])

    // The dialog speaks the surface vocabulary: the wire's 'agents-pack' reads as multi-agent,
    // in the badges and the counts alike, and the old term never reaches the screen.
    const dialog = document.body.querySelector('.import-preview')
    expect(dialog?.textContent ?? '').toContain('multi-agent')
    expect(dialog?.textContent ?? '').not.toContain('agents-pack')
    expect(document.body.querySelector('[data-test="import-preview-summary"]')?.textContent ?? '').toContain('1 multi-agent')
  })

  it('says so plainly when the folder held nothing the store could use', async () => {
    const wrapper = await mountShell()

    await pickFolder(wrapper, [picked('random-stuff/notes.txt')])

    // The preview gate is where the user is told: the folder holds no agent spec, so Import
    // cannot be pressed and no request ever reaches the backend.
    expect(document.body.textContent ?? '').toContain('No agent specs in this folder')
    const confirm = document.body.querySelector('[data-test="import-preview-confirm"]') as HTMLElement
    expect(confirm.hasAttribute('disabled')).toBe(true)
    expect(uploadPackFiles).not.toHaveBeenCalled()
  })
})
