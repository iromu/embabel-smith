/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The data bridge to the studio backend: every fetch sits behind an exported loader, so importing
 * this module performs no I/O. See `docs/architecture/studio.md`.
 */

import { ref } from 'vue'

import { getCostSettings, getStatus, listModels, listSkills, listSources, listStoredAgentsPacks, listStoredPacks, run, saveCostSettings, simulate, traces } from '../api/client'
import type { CostSettingsSaveResponse, RunResponse, SimulateResponse, StoredAgentsPackInfo, StoredPackInfo, TraceInfo } from '../api/types'
import type { ComposePack } from '../compose/model'
import { state } from './useWorkspace'
import type { QueueItem, Run, TranscriptLine } from '../workspace/model'

/** Set by any loader that failed, so the UI shows an empty state instead of a stale fixture. */
export const liveError = ref<string | null>(null)

/** Pack names the studio offers, filled from the store by {@link applyStoredPacks}. */
export const packNames = ref<string[]>(['coding-agent'])

/** The goals the workspace offers: the one goal the opened pack exports. */
export const goals = ref<string[]>([])

/** Skills from /api/skills; replaces the SKILLS const the skill nodes read. */
export const skills = ref<Array<{ name: string; description: string; scripts: number }>>([])

/** Stored packs from /api/store/packs — the packs the studio can actually draw and run. */
export const storedPacks = ref<Array<{ name: string; goal: string | null; steps: number }>>([])

/** Stored agents-packs from /api/store/agents-packs — the multi-agent canvases the studio can draw. */
export const storedAgentsPacks = ref<Array<{ name: string; agentCount: number }>>([])

/** The source a run posts to /api/run; empty until a folder: or git: source is configured. */
export const sourceUri = ref('')

/** Price per step-call in US dollars, keyed by model; an empty map means nothing is configured. */
export const prices = ref<Record<string, number>>({})

/**
 * The model this boot resolves as its default. The trace endpoint attributes this name to every row
 * at read time — the trace record itself names no model — so moving the default re-prices history.
 */
export const platformModel = ref<string | null>(null)

/** Steps × the price of the model that ran. Undefined, not 0, whenever either half is missing. */
export function costOf(steps: number, model: string | null | undefined): number | undefined {
  const price = prices.value[model ?? platformModel.value ?? '']
  if (price === undefined || steps <= 0) return undefined
  return steps * price
}

/** The configured prices, so the settings panel can open on what the backend actually holds. */
export async function loadPrices(): Promise<void> {
  try {
    prices.value = (await getCostSettings()).prices ?? {}
  } catch (e) {
    fail('cost settings', e)
  }
}

/**
 * Save the price map and keep the local copy standing for the run views. A refusal is a 200 carrying
 * `ok: false`, so that path throws instead of adopting a map that was never written.
 */
export async function savePrices(next: Record<string, number>): Promise<void> {
  let res: CostSettingsSaveResponse
  try {
    res = await saveCostSettings({ prices: next })
  } catch (e) {
    fail('cost settings', e)
    throw e
  }
  if (res.ok === false) {
    const why = res.error ?? 'The studio kept its previous prices.'
    liveError.value = `cost settings: ${why}`
    throw new Error(why)
  }
  prices.value = res.settings?.prices ?? next
}

function fail(what: string, e: unknown): void {
  liveError.value = `${what}: ${e instanceof Error ? e.message : String(e)}`
}

/** The host:port the browser actually reached the backend on; the status payload carries no address. */
function originEndpoint(): string {
  if (typeof window === 'undefined' || !window.location?.host) return 'no endpoint'
  return window.location.host
}

/**
 * Global status plus the model catalog: the endpoint the header prints and the default model role.
 * A failure leaves the workspace's existing defaults in place, with the reason in {@link liveError}.
 */
export async function loadStatus(): Promise<void> {
  try {
    const [status, models] = await Promise.all([getStatus(), listModels()])
    platformModel.value = status.model ?? models.defaultModel ?? null
    if (!status.configured) {
      state.endpoint = 'no endpoint'
      if (status.error) liveError.value = status.error
      return
    }
    state.endpoint = originEndpoint()
    // Absent a catalog default, the workspace's own default stands.
    if (models.defaultModel) state.modelRole = models.defaultModel
  } catch (e) {
    fail('status', e)
  }
}

/** The skills published on disk, as the builder's loader reads them. */
export async function loadSkills(): Promise<void> {
  try {
    skills.value = (await listSkills()).map((s) => ({
      name: s.name,
      description: s.description ?? '',
      scripts: s.scripts,
    }))
  } catch (e) {
    fail('skills', e)
  }
}

/**
 * A trace row mapped into the workspace's Run shape. Tokens stay absent — no DTO reports them. Cost
 * is computable: the trace names its model and its steps, so with a price configured it is steps ×
 * price; with none the row prints no money.
 */
function runFromTrace(t: TraceInfo): Run {
  return {
    id: t.runId,
    at: new Date(t.timestamp),
    agent: t.pack ?? t.goal ?? 'unknown',
    request: t.input ?? '',
    verdict: t.success ? 'pass' : 'fail',
    ms: t.steps.reduce((sum, s) => sum + s.durationMs, 0),
    steps: t.steps.map((s) => s.name),
    cost: costOf(t.steps.length, t.model),
    artifacts: [],
    transcript: [],
  }
}

/** Past runs for one spec, newest first, replacing the fake run history. */
export async function loadRuns(spec: string): Promise<void> {
  try {
    const info = await traces(spec)
    const mapped = info.map(runFromTrace).sort((a, b) => b.at.getTime() - a.at.getTime())
    state.runs.splice(0, state.runs.length, ...mapped)
  } catch (e) {
    fail('runs', e)
  }
}

/**
 * One real run: a queue item appears immediately, the response closes it. The backend does the
 * stepping, so the graph is driven by the step statuses it returns, never by a timer here.
 *
 * `entry` is the queue item the shell already put there — the item that was queued is the one the
 * response closes. Without one, this call owns its item.
 */
export async function runGoal(args: {
  source: string
  goal: string
  input: string
  planner?: string
  trustTier?: string
  model?: string
}, entry?: QueueItem): Promise<Run> {
  const item: QueueItem = entry ?? { id: 'q' + Date.now().toString(36), agent: args.goal, request: args.input, source: args.source }
  if (!entry) state.queue.push(item)
  const close = () => {
    const at = state.queue.indexOf(item)
    if (at >= 0) state.queue.splice(at, 1)
  }
  const started = Date.now()
  let res: RunResponse
  try {
    res = await run(args)
  } catch (e) {
    fail('run', e)
    close()
    throw e
  }
  close()
  const run_: Run = {
    id: res.runId ?? 'r' + Date.now().toString(36),
    at: new Date(),
    agent: args.goal,
    request: args.input,
    verdict: res.success ? 'pass' : 'fail',
    ms: Date.now() - started,
    steps: [],
    // `/api/run` reports no steps, so a total would be over steps nobody counted.
    cost: costOf(0, args.model),
    artifacts: res.output ? [{ name: 'output', typeName: 'Text', summary: 'run output', lines: [res.output.slice(0, 500)] }] : [],
    transcript: res.error ? [{ kind: 'verdict', text: res.error }] : [],
  }
  state.runs.unshift(run_)
  state.activeRun = run_.id
  if (res.errorCode) liveError.value = res.error ?? res.errorCode
  return run_
}

/**
 * A stored-pack listing mapped into the two refs the pack pickers read. An empty listing leaves the
 * current list standing: a store answering with nothing is likelier a failed read than an empty
 * database, and the pickers would go blank on a guess.
 */
function applyStoredPacks(packs: StoredPackInfo[]): void {
  if (!packs.length) return
  storedPacks.value = packs.map((p) => ({ name: p.name, goal: p.goal, steps: p.steps }))
  packNames.value = packs.map((p) => p.name)
}

/**
 * The pack catalog: stored packs drive the pack picker, and `/api/sources` is read for the
 * `folder:`/`git:` source `/api/run` needs.
 */
export async function loadCatalog(): Promise<void> {
  try {
    const [sources, packs] = await Promise.all([listSources(), listStoredPacks()])
    if (sources.length) sourceUri.value = sources[0].uri
    applyStoredPacks(packs)
  } catch (e) {
    fail('catalog', e)
  }
  // Agents-packs load on their own: a failed read — or an endpoint not deployed yet — must not
  // blank the pack catalog beside it.
  void loadStoredAgentsPacks()
}

/** The stored packs alone, after something just changed them — an upload, a save; not the sources. */
export async function loadStoredPacks(): Promise<void> {
  try {
    applyStoredPacks(await listStoredPacks())
  } catch (e) {
    fail('stored packs', e)
  }
}

/**
 * The stored agents-packs alone. An empty listing leaves the current list standing, the same rule
 * {@link applyStoredPacks} follows: a store answering with nothing is likelier a failed read than an
 * empty database.
 */
export async function loadStoredAgentsPacks(): Promise<void> {
  try {
    const packs = await listStoredAgentsPacks()
    if (packs.length) storedAgentsPacks.value = packs.map((p) => ({ name: p.name, agentCount: p.agentCount }))
  } catch (e) {
    fail('agents-packs', e)
  }
}

/** The goal a stored pack exports, or null when the workspace knows none. */
export function goalOf(name: string): string | null {
  return storedPacks.value.find((p) => p.name === name)?.goal ?? null
}

/**
 * Run the pack on screen through `/api/simulate` — the endpoint that takes a pack rather than a
 * source URI. `entry` is the queue item the shell queued, which the response closes.
 */
export async function simulatePack(pack: ComposePack, input: string, entry?: QueueItem): Promise<Run> {
  const item: QueueItem = entry ?? { id: 'q' + Date.now().toString(36), agent: pack.goal.name, request: input, source: `store:${pack.manifest.name}` }
  if (!entry) state.queue.push(item)
  const close = () => {
    const at = state.queue.indexOf(item)
    if (at >= 0) state.queue.splice(at, 1)
  }
  const started = Date.now()
  let res: SimulateResponse
  try {
    res = await simulate({ pack, input })
  } catch (e) {
    fail('simulate', e)
    close()
    throw e
  }
  close()
  const transcript: TranscriptLine[] = res.steps.map((s) => ({
    kind: 'tool' as const,
    text: `${s.name} — ${s.status.toLowerCase()}`,
    detail: s.outputExcerpt ?? undefined,
    ms: s.durationMs,
  }))
  if (res.error) transcript.push({ kind: 'verdict', text: res.error })
  const run_: Run = {
    id: 's' + Date.now().toString(36),
    at: new Date(),
    agent: `${pack.manifest.name}/${pack.goal.name}`,
    request: input,
    verdict: res.success ? 'pass' : 'fail',
    ms: Date.now() - started,
    steps: res.steps.map((s) => s.name),
    // `/api/simulate` takes no model, so the platform default priced it.
    cost: costOf(res.steps.length, null),
    artifacts: res.output ? [{ name: 'output', typeName: pack.goal.outputTypeName, summary: 'run output', lines: res.output.split('\n').slice(0, 40) }] : [],
    transcript,
  }
  state.runs.unshift(run_)
  state.activeRun = run_.id
  if (res.errorCode) liveError.value = res.error ?? res.errorCode
  return run_
}
