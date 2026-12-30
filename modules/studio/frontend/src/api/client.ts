/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The single `fetch` site for the studio: every pane goes through here, so tests mock `fetch` once.
 * Each exported method is one backend endpoint, typed by the DTOs in {@link ./types}.
 */

import { ref } from 'vue'
import type { Ref } from 'vue'

import type {
  ApproveResponse,
  AutoPublishRequest,
  BridgesResponse,
  BuildRequest,
  BuildResponse,
  BuildStageState,
  BuildStreamEvent,
  CandidateInfo,
  ComposeRequest,
  ComposeResponse,
  CostSettings,
  CostSettingsSaveRequest,
  CostSettingsSaveResponse,
  DiscoveryRecord,
  DiscoverRequest,
  DiscoverResponse,
  DocsUploadResponse,
  EvalRequest,
  EvalResponse,
  ExtractRequest,
  ExtractResponse,
  GenerateRequest,
  GenerateResponse,
  ImportAgentSpecRequest,
  ImportAgentSpecResponse,
  ImproveTextRequest,
  ImproveTextResponse,
  IterationInfo,
  LoopStatus,
  LoopTriggerRequest,
  ModelCatalog,
  SpecInfo,
  RejectResponse,
  RemoteExecuteRequest,
  RemoteExecuteResponse,
  RetrieveRequest,
  RetrieveResponse,
  RunRequest,
  RunResponse,
  SaveMultiAgentSpecRequest,
  SaveMultiAgentSpecResponse,
  SaveAgentSpecRequest,
  SaveAgentSpecResponse,
  SaveSkillFileResponse,
  SecurityRequest,
  SecurityResponse,
  SimulateRequest,
  SimulateResponse,
  SkillFilesResponse,
  SkillInfo,
  SourceInfo,
  StatusInfo,
  StoredMultiAgentSpecInfo,
  StoredMultiAgentSpecResponse,
  StoredAgentSpecInfo,
  StoredAgentSpecResponse,
  StoredSpecInfo,
  StorageMigrateRequest,
  StorageMigrateResponse,
  StorageSettings,
  StorageSettingsSaveRequest,
  StorageSettingsSaveResponse,
  StorageStatus,
  TraceInfo,
  TrustRequest,
  TrustResponse,
  UploadSpecsResponse,
} from './types'

/** A non-2xx response is a hard failure; the pane surfaces the thrown message. */
async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(path, init)
  if (!res.ok) {
    throw new Error(`${init?.method ?? 'GET'} ${path} failed with status ${res.status}`)
  }
  return (await res.json()) as T
}

function get<T>(path: string): Promise<T> {
  return request<T>(path)
}

function post<T>(path: string, body?: unknown): Promise<T> {
  return request<T>(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
}

function put<T>(path: string, body: unknown): Promise<T> {
  return request<T>(path, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
}

/**
 * POSTs a JSON body and reads the response as a server-sent stream: each `data:` frame's
 * JSON goes to `onEvent` as it arrives, and the `done` frame's response resolves the
 * promise. A stream that ends without one is a failure — the build's answer never landed.
 * An aborted signal rejects the call: the fetch refuses before the response lands, and the
 * reader loop exits with the abort once the stream is already open.
 */
async function streamBuild(
  body: BuildRequest,
  onEvent: (event: BuildStreamEvent) => void,
  signal?: AbortSignal,
): Promise<BuildResponse> {
  const res = await fetch('/api/build/stream', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    signal,
  })
  if (!res.ok || !res.body) {
    throw new Error(`POST /api/build/stream failed with status ${res.status}`)
  }
  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let result: BuildResponse | undefined
  for (;;) {
    const { done, value } = await reader.read()
    if (done) {
      break
    }
    buffer += decoder.decode(value, { stream: true })
    let boundary = buffer.indexOf('\n\n')
    while (boundary !== -1) {
      const frame = buffer.slice(0, boundary)
      buffer = buffer.slice(boundary + 2)
      boundary = buffer.indexOf('\n\n')
      const event = parseFrame(frame)
      if (event === null) {
        continue
      }
      onEvent(event)
      if (event.type === 'done') {
        result = event.response
      }
      else if (event.type === 'error') {
        throw new Error(event.message)
      }
    }
  }
  if (result === undefined) {
    throw new Error('the build stream ended without an answer')
  }
  return result
}

/** One SSE frame's `data:` lines joined and parsed; a frame that is not an event is skipped. */
function parseFrame(frame: string): BuildStreamEvent | null {
  const data = frame
    .split('\n')
    .filter((line) => line.startsWith('data:'))
    .map((line) => line.slice('data:'.length).trimStart())
    .join('')
  if (data === '') {
    return null
  }
  try {
    return JSON.parse(data) as BuildStreamEvent
  }
  catch {
    return null
  }
}

/** Fetches a binary (zip) resource, surfacing a non-2xx (and the backend's error) as a throw. */
async function download(path: string): Promise<Blob> {
  const res = await fetch(path)
  if (!res.ok) {
    let message = `GET ${path} failed with status ${res.status}`
    try {
      const body = (await res.json()) as { error?: string }
      if (body?.error) message = body.error
    } catch {
      // Not a JSON error body; keep the generic status message.
    }
    throw new Error(message)
  }
  return res.blob()
}

/**
 * Shared state for the live timer that runs while a model-launching call is in flight. It lives
 * here because this module is the single `fetch` site: wrapping the model calls in one place means
 * every pane gets the measurement without having to start and stop anything itself.
 */
export interface ModelRunTimer {
  /** True while a model call is in flight. */
  running: Ref<boolean>
  /** Which call is (or was) running, e.g. "Run". */
  label: Ref<string>
  /** Live elapsed milliseconds, updated on the tick while in flight. */
  elapsedMs: Ref<number>
  /** Elapsed milliseconds of the last settled call; null before the first one ever ran. */
  lastElapsedMs: Ref<number | null>
  /** Whether that last call failed (a thrown `fetch` and a non-2xx both count). */
  lastFailed: Ref<boolean>
}

export const modelTimer: ModelRunTimer = {
  running: ref(false),
  label: ref(''),
  elapsedMs: ref(0),
  lastElapsedMs: ref(null),
  lastFailed: ref(false),
}

let tick: ReturnType<typeof setInterval> | undefined
let startedAt = 0
// The widget tracks the latest call: one that settles after a newer one started must not clear
// the newer call's interval or record its elapsed — the newer call owns the display until it
// settles itself.
let generation = 0

/**
 * Measures one model call. The settle runs in a `finally` so a call that throws — including a
 * non-2xx, which {@link request} turns into a throw — still clears the interval and stops showing
 * "running"; a second call also clears any interval the first one left behind.
 */
async function withModelTimer<T>(label: string, call: () => Promise<T>): Promise<T> {
  if (tick !== undefined) clearInterval(tick)
  const token = ++generation
  startedAt = Date.now()
  modelTimer.running.value = true
  modelTimer.label.value = label
  modelTimer.elapsedMs.value = 0
  modelTimer.lastElapsedMs.value = null
  tick = setInterval(() => {
    modelTimer.elapsedMs.value = Date.now() - startedAt
  }, 100)
  let failed = false
  try {
    return await call()
  } catch (e) {
    failed = true
    throw e
  } finally {
    if (token === generation) {
      clearInterval(tick)
      tick = undefined
      const elapsed = Date.now() - startedAt
      modelTimer.elapsedMs.value = elapsed
      modelTimer.lastElapsedMs.value = elapsed
      modelTimer.running.value = false
      modelTimer.lastFailed.value = failed
    }
  }
}

/** Whether a model endpoint is resolvable, and which default model it would use. */
export const getStatus = (): Promise<StatusInfo> => get<StatusInfo>('/api/status')

/** The models the platform can run, for the panes' model selector. */
export const listModels = (): Promise<ModelCatalog> => get<ModelCatalog>('/api/models')

export const listSources = (): Promise<SourceInfo[]> => get<SourceInfo[]>('/api/sources')
export const listSpecs = (source: string): Promise<SpecInfo[]> =>
  get<SpecInfo[]>(`/api/specs?source=${encodeURIComponent(source)}`)
/** The goal names a source's specs export — the Run pane runs a goal, not a spec name. */
export const listGoals = (source: string): Promise<string[]> =>
  get<string[]>(`/api/goals?source=${encodeURIComponent(source)}`)

export const run = (req: RunRequest): Promise<RunResponse> =>
  withModelTimer('Run', () => post<RunResponse>('/api/run', req))

export const build = (req: BuildRequest): Promise<BuildResponse> =>
  withModelTimer('Build', () => post<BuildResponse>('/api/build', req))

/** What a build's stream can tell its caller as it happens: each handler is optional. */
export interface BuildStreamHandlers {
  /** The model's tokens, as it produces them. */
  onDelta?: (text: string) => void
  /** A pipeline stage's motion, with the stage's runtime once it is not started. */
  onStage?: (stage: string, state: BuildStageState, elapsedMillis: number) => void
  /** One observable detail — the draft's shape, an eval round, a run's step or tool. */
  onEvent?: (kind: string, message: string) => void
}

/**
 * The build with its progress live: the handlers hear the model's tokens as they are
 * produced and the build's stage motions and observable details as they happen, and the
 * promise resolves with the build's answer — the same BuildResponse the plain endpoint
 * returns — once the stream lands.
 */
export const buildStream = (
  req: BuildRequest,
  handlers: BuildStreamHandlers,
  signal?: AbortSignal,
): Promise<BuildResponse> =>
  withModelTimer('Build', () =>
    streamBuild(req, (event) => {
      if (event.type === 'delta') {
        handlers.onDelta?.(event.text)
      }
      else if (event.type === 'stage') {
        handlers.onStage?.(event.stage, event.state, event.elapsedMillis)
      }
      else if (event.type === 'event') {
        handlers.onEvent?.(event.kind, event.message)
      }
    }, signal))

export const compose = (req: ComposeRequest): Promise<ComposeResponse> =>
  post<ComposeResponse>('/api/compose', req)

// ---- Generate / Simulate / Discover (the author-a-process workspace) --------
export const generate = (req: GenerateRequest): Promise<GenerateResponse> =>
  withModelTimer('Generate', () => post<GenerateResponse>('/api/generate', req))
export const simulate = (req: SimulateRequest): Promise<SimulateResponse> =>
  withModelTimer('Simulate', () => post<SimulateResponse>('/api/simulate', req))
export const discover = (req: DiscoverRequest): Promise<DiscoverResponse> =>
  post<DiscoverResponse>('/api/discover', req)
export const extract = (req: ExtractRequest): Promise<ExtractResponse> =>
  withModelTimer('Extract', () => post<ExtractResponse>('/api/extract', req))

export const listStoredAgentSpecs = (): Promise<StoredAgentSpecInfo[]> =>
  get<StoredAgentSpecInfo[]>('/api/store/agent-specs')
/** The saved specs — agent specs and multi-agent-specs in one list — with the counts the selectors show. */
export const listStoredSpecs = (): Promise<StoredSpecInfo[]> =>
  get<StoredSpecInfo[]>('/api/store/specs')
export const loadStoredAgentSpec = (name: string): Promise<StoredAgentSpecResponse> =>
  get<StoredAgentSpecResponse>(`/api/store/agent-specs/${encodeURIComponent(name)}`)
/** The saved multi-agent-specs, most recently saved first; a name held at several versions is listed once. */
export const listStoredMultiAgentSpecs = (): Promise<StoredMultiAgentSpecInfo[]> =>
  get<StoredMultiAgentSpecInfo[]>('/api/store/multi-agent-specs')
/** The saved multi-agent-spec stored under `name`, resolving the name to its highest version. */
export const loadStoredMultiAgentSpec = (name: string): Promise<StoredMultiAgentSpecResponse> =>
  get<StoredMultiAgentSpecResponse>(`/api/store/multi-agent-specs/${encodeURIComponent(name)}`)
export const saveAgentSpec = (req: SaveAgentSpecRequest): Promise<SaveAgentSpecResponse> =>
  post<SaveAgentSpecResponse>('/api/store/agent-specs', req)
/** Store an edited multi-agent-spec back under the name its manifest declares. */
export const saveMultiAgentSpec = (req: SaveMultiAgentSpecRequest): Promise<SaveMultiAgentSpecResponse> =>
  post<SaveMultiAgentSpecResponse>('/api/store/multi-agent-specs', req)
/**
 * The skill files a saved spec carries in its `skills/` folders, so the SKILL box can show and edit
 * them. An empty `files` list is the honest "nothing captured" state, not an error.
 */
export const getSkillFiles = (spec: string): Promise<SkillFilesResponse> =>
  get<SkillFilesResponse>(`/api/store/agent-specs/${encodeURIComponent(spec)}/skill-files`)
/** Store one edited skill file back to the spec; a refused path comes back as `ok: false`. */
export const saveSkillFile = (spec: string, path: string, content: string): Promise<SaveSkillFileResponse> =>
  put<SaveSkillFileResponse>(`/api/store/agent-specs/${encodeURIComponent(spec)}/skill-files`, { path, content })
export const listDiscoveries = (): Promise<DiscoveryRecord[]> =>
  get<DiscoveryRecord[]>('/api/store/discoveries')
/** The stored spec as a downloadable zip (binary blob). */
export const downloadAgentSpecZip = (name: string): Promise<Blob> =>
  download(`/api/store/agent-specs/${encodeURIComponent(name)}/download`)
/** Import a valid agent-spec directory from the server filesystem into the database. */
export const importAgentSpec = (req: ImportAgentSpecRequest): Promise<ImportAgentSpecResponse> =>
  post<ImportAgentSpecResponse>('/api/store/agent-specs/import', req)
// No Content-Type is set — the multipart boundary belongs to the browser.
export const uploadSpecFiles = (form: FormData): Promise<UploadSpecsResponse> =>
  request<UploadSpecsResponse>('/api/store/agent-specs/upload', { method: 'POST', body: form })
// The document half of the builder's input: picked files become a server-side docs directory the
// discover, extract, generate and build endpoints read from.
export const uploadDocs = (form: FormData): Promise<DocsUploadResponse> =>
  request<DocsUploadResponse>('/api/docs/upload', { method: 'POST', body: form })

/** The skills published on disk, as the builder's own loader reads that directory. */
export const listSkills = (): Promise<SkillInfo[]> => get<SkillInfo[]>('/api/skills')

export const getStorageSettings = (): Promise<StorageSettings> =>
  get<StorageSettings>('/api/storage-settings')
/** Validates the endpoint and rebinds on success; the previous binding is kept on failure. */
export const saveStorageSettings = (req: StorageSettingsSaveRequest): Promise<StorageSettingsSaveResponse> =>
  put<StorageSettingsSaveResponse>('/api/storage-settings', req)
/** What the storage is bound to: the configured endpoint, the H2 fallback, or nothing. */
export const getStorageStatus = (): Promise<StorageStatus> => get<StorageStatus>('/api/storage-status')
/** Copies every stored row into the target endpoint, rebinds to it and persists it as the configured one. */
export const migrateStorage = (req: StorageMigrateRequest): Promise<StorageMigrateResponse> =>
  post<StorageMigrateResponse>('/api/storage-migrate', req)

/**
 * The price per step-call, in US dollars, keyed by model. An empty map is the answer of a studio
 * where nothing has been configured yet, and the views treat it as "no money to show" rather than
 * as every model being free.
 */
export const getCostSettings = (): Promise<CostSettings> => get<CostSettings>('/api/cost-settings')
/** Replaces the whole map; a model missing from `prices` is unpriced, not free. */
export const saveCostSettings = (req: CostSettingsSaveRequest): Promise<CostSettingsSaveResponse> =>
  put<CostSettingsSaveResponse>('/api/cost-settings', req)

export const evaluate = (req: EvalRequest): Promise<EvalResponse> =>
  withModelTimer('Evaluate', () => post<EvalResponse>('/api/eval', req))

export const scan = (req: SecurityRequest): Promise<SecurityResponse> =>
  post<SecurityResponse>('/api/security', req)
export const checkTrust = (req: TrustRequest): Promise<TrustResponse> =>
  post<TrustResponse>('/api/trust', req)

/** Rank a source's specs against a task. No model call, so no timer wrapper. */
export const retrieve = (req: RetrieveRequest): Promise<RetrieveResponse> =>
  post<RetrieveResponse>('/api/retrieve', req)

/**
 * Probe every configured bridge. A sidecar that is not running comes back as an unreachable entry
 * in a successful response, so the pane renders it as a state rather than a failed request.
 */
export const listBridges = (): Promise<BridgesResponse> => get<BridgesResponse>('/api/remote/bridges')
/** Run one advertised action on one configured bridge; the output is the sidecar's own text. */
export const executeRemote = (req: RemoteExecuteRequest): Promise<RemoteExecuteResponse> =>
  post<RemoteExecuteResponse>('/api/remote/execute', req)

export const traces = (spec: string, limit = 100): Promise<TraceInfo[]> =>
  get<TraceInfo[]>(`/api/traces?spec=${encodeURIComponent(spec)}&limit=${limit}`)

export const listCandidates = (): Promise<CandidateInfo[]> =>
  get<CandidateInfo[]>('/api/improve/candidates')
export const approveCandidate = (id: string): Promise<ApproveResponse> =>
  post<ApproveResponse>(`/api/improve/candidates/${encodeURIComponent(id)}/approve`)
export const rejectCandidate = (id: string): Promise<RejectResponse> =>
  post<RejectResponse>(`/api/improve/candidates/${encodeURIComponent(id)}/reject`)
export const triggerLoop = (req: LoopTriggerRequest = {}): Promise<IterationInfo> =>
  withModelTimer('Loop iteration', () => post<IterationInfo>('/api/loop/trigger', req))
export const startLoop = (): Promise<LoopStatus> => post<LoopStatus>('/api/loop/start')
export const stopLoop = (): Promise<LoopStatus> => post<LoopStatus>('/api/loop/stop')
export const loopStatus = (): Promise<LoopStatus> => get<LoopStatus>('/api/loop/status')
export const getAutoPublish = (): Promise<LoopStatus> => get<LoopStatus>('/api/loop/auto-publish')
export const setAutoPublish = (req: AutoPublishRequest): Promise<LoopStatus> =>
  put<LoopStatus>('/api/loop/auto-publish', req)

/** Revise one prompt, skill document or script on demand; a model call, so it rides the timer. */
export const improveText = (req: ImproveTextRequest): Promise<ImproveTextResponse> =>
  withModelTimer('Improve', () => post<ImproveTextResponse>('/api/improve/text', req))
