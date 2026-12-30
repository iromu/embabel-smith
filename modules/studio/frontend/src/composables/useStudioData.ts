/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The data bridge to the studio backend: every fetch sits behind an exported loader, so importing
 * this module performs no I/O. See `docs/architecture/studio.md`.
 */

import { computed, ref } from 'vue'

import { getCostSettings, getStatus, listModels, listSkills, listSources, listStoredSpecs, run, saveCostSettings, simulate, traces } from '../api/client'
import type { CostSettingsSaveResponse, RunResponse, SimulateResponse, StoredSpecInfo, TraceInfo } from '../api/types'
import type { ComposeAgentSpec } from '../compose/model'
import { state } from './useWorkspace'
import type { QueueItem, Run, TranscriptLine } from '../workspace/model'

/** Set by any loader that failed, so the UI shows an empty state instead of a stale fixture. */
export const liveError = ref<string | null>(null)

/** Stored specs from /api/store/specs — agent specs and multi-agent-specs in one list, alphabetical. */
export const storedSpecs = ref<StoredSpecInfo[]>([])

/**
 * The spec names the header's picker offers: the spec kind of the stored list, so both lists always
 * agree. Multi-agent specifications are not among them — a multi-agent spec is navigated by the agent picker once
 * loaded, not switched between like the working specs.
 */
export const specNames = computed(() => storedSpecs.value.filter((s) => s.kind === 'spec').map((s) => s.name))

/** The goals the workspace offers: the one goal the opened spec exports. */
export const goals = ref<string[]>([])

/** Skills from /api/skills — the published set the skill nodes and the inspector's chip pool read. */
export const skills = ref<Array<{ name: string; description: string; scripts: number }>>([])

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
 * Global status plus the model catalog: the endpoint the header prints and the platform's
 * default model, which the footer and the price map read. The run's two pins stay empty —
 * the catalog default is what a run takes when nothing is pinned, not a preselection.
 * A failure leaves the workspace's existing defaults in place, with the reason in
 * {@link liveError}.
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
  } catch (e) {
    fail('status', e)
  }
}

/** The skills published on disk, as the builder's loader reads them. */
export async function loadSkills(): Promise<void> {
  try {
    skills.value = (await listSkills())
      .sort((a, b) => a.name.localeCompare(b.name))
      .map((s) => ({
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
    agent: t.spec ?? t.goal ?? 'unknown',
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

export async function runGoal(args: {
  source: string
  goal: string
  input: string
  planner?: string
  trustTier?: string
  model?: string
  role?: string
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
 * The unified listing applied, alphabetical per the standing selector ruling. An empty listing leaves
 * the current list standing: a store answering with nothing is likelier a failed read than an empty
 * database, and the pickers would go blank on a guess.
 */
function applyStoredSpecs(specs: StoredSpecInfo[]): void {
  if (!specs.length) return
  storedSpecs.value = [...specs].sort((a, b) => a.name.localeCompare(b.name))
}

/**
 * The spec catalog: the stored specs drive the spec pickers, and `/api/sources` is read for the
 * `folder:`/`git:` source `/api/run` needs.
 */
export async function loadCatalog(): Promise<void> {
  try {
    const [sources, specs] = await Promise.all([listSources(), listStoredSpecs()])
    if (sources.length) sourceUri.value = sources[0].uri
    applyStoredSpecs(specs)
  } catch (e) {
    fail('catalog', e)
  }
}

/** The stored specs alone, after something just changed them — an upload, a save; not the sources. */
export async function loadStoredSpecs(): Promise<void> {
  try {
    applyStoredSpecs(await listStoredSpecs())
  } catch (e) {
    fail('stored specs', e)
  }
}

/** The goal a stored spec exports, or null when the workspace knows none. */
export function goalOf(name: string): string | null {
  return storedSpecs.value.find((s) => s.name === name)?.goal ?? null
}

/**
 * Run the spec on screen through `/api/simulate` — the endpoint that takes a spec rather than a
 * source URI. `entry` is the queue item the shell queued, which the response closes.
 */
export async function simulateSpec(spec: ComposeAgentSpec, input: string, entry?: QueueItem): Promise<Run> {
  const item: QueueItem = entry ?? { id: 'q' + Date.now().toString(36), agent: spec.goal.name, request: input, source: `store:${spec.manifest.name}` }
  if (!entry) state.queue.push(item)
  const close = () => {
    const at = state.queue.indexOf(item)
    if (at >= 0) state.queue.splice(at, 1)
  }
  const started = Date.now()
  let res: SimulateResponse
  try {
    res = await simulate({ spec, input })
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
    agent: `${spec.manifest.name}/${spec.goal.name}`,
    request: input,
    verdict: res.success ? 'pass' : 'fail',
    ms: Date.now() - started,
    steps: res.steps.map((s) => s.name),
    // `/api/simulate` takes no model, so the platform default priced it.
    cost: costOf(res.steps.length, null),
    artifacts: res.output ? [{ name: 'output', typeName: spec.goal.outputTypeName, summary: 'run output', lines: res.output.split('\n').slice(0, 40) }] : [],
    transcript,
  }
  state.runs.unshift(run_)
  state.activeRun = run_.id
  if (res.errorCode) liveError.value = res.error ?? res.errorCode
  return run_
}
