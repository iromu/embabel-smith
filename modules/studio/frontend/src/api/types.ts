/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// Each interface mirrors a rest/dto record field-for-field, so a backend rename fails vue-tsc, not runtime.

import type { ComposeMultiAgentSpec, ComposeAgentSpec } from '../compose/model'

export interface StatusInfo {
  configured: boolean
  model: string | null
  error: string | null
}

/** The models the platform can run, and the configured default (null when none is set). */
export interface ModelCatalog {
  models: string[]
  defaultModel: string | null
}

export interface SourceInfo {
  uri: string
  kind: 'folder' | 'git'
}
export interface SpecInfo {
  name: string
  contentHash: string
  lifecycleState: string | null
  baselinePassRate: number | null
  drift: boolean
  updatedAt: string | null
}

export interface ScanFinding {
  severity: string
  category: string
  message: string
  evidence: string
}
export interface ScanInfo {
  specName: string
  findings: ScanFinding[]
  verdict: string
  recommendedTier: string | null
  summary: string
}

export interface LifecycleInfo {
  contentHash: string
  baselinePassRate: number
  state: string
  updatedAt: string
}
export interface PublishInfo {
  location: string
  pushed: boolean
}

export interface RunRequest {
  source: string
  goal: string
  input: string
  planner?: string
  trustTier?: string
  /** Absent means the backend's own default model. */
  model?: string
  /** Absent means no role pin; a pinned model outranks a pinned role. */
  role?: string
}
export interface RunResponse {
  success: boolean
  output: string | null
  error: string | null
  errorCode: string | null
  runId: string | null
}

/** The build target: an executable spec, or a skill with its scripts. */
export type BuildTargetKind = 'agent-spec' | 'skill'

export interface BuildRequest {
  /** Exactly one of description and docsPath — the backend refuses both or neither. */
  description?: string
  outputSource?: string
  maxRefine?: number
  overwrite?: boolean
  push?: boolean
  model?: string
  /** A docs directory the backend can read — an upload's returned path, or a server path. */
  docsPath?: string
  /** Run the discovery prompt over the docs first, as the CLI's --extract does. */
  extract?: boolean
  /** Defaults to agent-spec. */
  target?: BuildTargetKind
}
export interface BuildResponse {
  status: 'BUILT' | 'BLOCKED'
  stage: string
  specName: string | null
  /** An agent-spec build's eval score; null on a skill build, which carries the lift instead. */
  score: number | null
  issues: string[]
  scan: ScanInfo | null
  lifecycle: LifecycleInfo | null
  published: PublishInfo | null
  /** A skill build's with/without-skill lift and the two pass rates behind it. */
  lift: number | null
  withPassRate: number | null
  withoutPassRate: number | null
  /** The built agent spec the build produced; null when it produced none. */
  spec: ComposeAgentSpec | null
  /** The built multi-agent-spec the build produced; null when it produced none. */
  multiAgentSpec: ComposeMultiAgentSpec | null
  /** Which candidate the build recommends — the pick starts here, but either may be chosen. */
  recommended: 'spec' | 'multi-agent-spec' | null
  /** The built skill — its SKILL.md and every script beside it; null on every other build. */
  skill: BuiltSkill | null
  errorCode: string | null
  error: string | null
}

/** The skill a skill build produced: the files the publish step would have written. */
export interface BuiltSkill {
  name: string
  description: string
  skillMd: string
  scripts: SkillFile[]
}

/** A pipeline stage's motion through the build: entered, finished, or failed. */
export type BuildStageState = 'started' | 'done' | 'failed'

/**
 * One event off the build stream: the model's output as it is produced, the build's
 * progress as it happens — a stage's motion and the observable detail of what it is
 * doing — then the build's answer (the same BuildResponse the plain build endpoint
 * returns) or the stream's own failure.
 */
export type BuildStreamEvent =
  | { type: 'delta'; text: string }
  | { type: 'stage'; stage: string; state: BuildStageState; elapsedMillis: number }
  | { type: 'event'; kind: string; message: string }
  | { type: 'done'; response: BuildResponse }
  | { type: 'error'; message: string }

export interface ComposeRequest {
  source: string
  spec: ComposeAgentSpec
  overwrite?: boolean
  push?: boolean
}
export interface ComposeResponse {
  ok: boolean
  specName: string | null
  goal: string | null
  published: PublishInfo | null
  lifecycle: LifecycleInfo | null
  error: string | null
}

export type GenerateTechnique = 'single-shot' | 'embabel'

export interface GenerateRequest {
  blueprint?: string
  path?: string
  /** A repository URL to load the docs from, as the discover and extract sources take. */
  url?: string
  technique?: GenerateTechnique
  model?: string
}
export interface GenerateResponse {
  spec: ComposeAgentSpec | null
  issues: string[] | null
  error: string | null
  errorCode: string | null
}

export interface SimulateStep {
  name: string
  status: string
  durationMs: number
  outputExcerpt: string | null
}
export interface SimulateRequest {
  spec: ComposeAgentSpec
  input?: string
  model?: string
}
export interface SimulateResponse {
  success: boolean
  output: string | null
  error: string | null
  errorCode: string | null
  steps: SimulateStep[]
}

export interface DiscoverRequest {
  path?: string
  url?: string
}
export interface DiscoverResponse {
  sourceType: string | null
  location: string | null
  docs: Record<string, string> | null
  error: string | null
}

export interface ExtractRequest {
  path?: string
  url?: string
  model?: string
}
export interface ExtractResponse {
  description: string | null
  error: string | null
  errorCode: string | null
}

export interface StoredAgentSpecInfo {
  name: string
  goal: string | null
  steps: number
  savedAt: string | null
}
/**
 * A saved spec's listing entry: agent specs and multi-agent-specs in one list, each carrying the
 * goal name, step count, agent count and skill count the selectors show.
 */
export interface StoredSpecInfo {
  name: string
  kind: 'spec' | 'multi-agent-spec'
  goal: string | null
  steps: number
  agents: number
  skills: number
  savedAt: string | null
}
export interface StoredAgentSpecResponse {
  spec: ComposeAgentSpec | null
  error: string | null
  /** The spec's validation findings — empty when the spec validates clean. */
  warnings: string[]
}

/** A saved multi-agent-spec's listing entry: its name, how many member agents it holds, and when it was saved. */
export interface StoredMultiAgentSpecInfo {
  name: string
  agentCount: number
  savedAt: string | null
}
/** The load-a-saved-multi-agent-spec response: the reloaded multi-agent-spec, or a structured error. */
export interface StoredMultiAgentSpecResponse {
  spec: ComposeMultiAgentSpec | null
  error: string | null
  /** The spec's validation findings — empty when the spec validates clean. */
  warnings: string[]
}
export interface SaveAgentSpecRequest {
  spec: ComposeAgentSpec
}
export interface SaveAgentSpecResponse {
  ok: boolean
  name: string | null
  error: string | null
}
export interface SaveMultiAgentSpecRequest {
  spec: ComposeMultiAgentSpec
}
export interface SaveMultiAgentSpecResponse {
  ok: boolean
  name: string | null
  error: string | null
}

/** One file a saved spec carries in its `skills/` folders, keyed by its path within the spec. */
export interface SkillFile {
  path: string
  content: string
}
/**
 * The skill-files response: every file the spec carries, or a structured error. An empty `files`
 * list is a state the editor shows — "no files stored, re-import to capture" — not a failure.
 */
export interface SkillFilesResponse {
  ok: boolean
  files: SkillFile[]
  error: string | null
}
/** The save-a-skill-file response: whether the file was stored, or the reason it was refused. */
export interface SaveSkillFileResponse {
  ok: boolean
  error: string | null
}
export interface DiscoveryRecord {
  timestamp: string
  sourceType: string
  location: string
  docCount: number
}

/** A skill on disk that the studio lists alongside the stored specs. */
export interface SkillInfo {
  name: string
  description: string | null
  scripts: number
}

/** The spec database endpoint as persisted in the storage settings. */
export interface StorageDbSettings {
  url: string | null
  user: string | null
  password: string | null
}
/** The trace backend selection; `type` is jsonl / postgres-same / postgres-separate. */
export interface StorageTraceSettings {
  type: string
  url: string | null
  user: string | null
  password: string | null
}
export interface StorageSettings {
  specDb: StorageDbSettings
  trace: StorageTraceSettings
}
/** The Storage pane's save form (mirrors the backend PUT body). */
export interface StorageSettingsSaveRequest {
  url: string
  user: string
  password: string
  traceType: string
  traceUrl?: string
  traceUser?: string
  tracePassword?: string
}
export interface StorageSettingsSaveResponse {
  ok: boolean
  settings: StorageSettings | null
  error: string | null
}
/** What the storage is bound to right now, as the status API reports it. */
export type StorageMode = 'unbound' | 'external' | 'fallback-h2'
export interface StorageStatus {
  mode: StorageMode
  endpoint: string | null
  /** The configured endpoint's failure, when the H2 fallback is what answered. */
  error: string | null
}
/** The migrate form: the target endpoint the bound database is copied into. */
export interface StorageMigrateRequest {
  url: string
  user: string
  password: string
}
export interface StorageMigrateResponse {
  ok: boolean
  message: string | null
  error: string | null
}

/**
 * What a step costs, per model, in US dollars. An empty map means nothing has been configured,
 * which is a different claim from a model priced at 0 — an unpriced model shows no money at all.
 */
export interface CostSettings {
  prices: Record<string, number>
}
/** The settings panel's save form (mirrors the backend PUT body). */
export interface CostSettingsSaveRequest {
  prices: Record<string, number>
}
/**
 * The save response, shaped like the storage-settings one: what the studio stored comes back under
 * `settings` (null when the save was refused), and a refusal is a 200 carrying `ok: false` rather
 * than a 4xx — the previous prices remain in effect.
 */
export interface CostSettingsSaveResponse {
  ok: boolean
  settings: CostSettings | null
  error: string | null
}

export interface ImportAgentSpecRequest {
  path: string
}
export interface ImportAgentSpecResponse {
  ok: boolean
  name: string | null
  error: string | null
}

// ---- Spec upload (multipart, from the browser's own folder picker) ---------
/** One spec a folder upload brought in, and where it landed on the server. */
export interface ImportedSpec {
  name: string
  path: string
  /** True when the import is a multi-agent specification rather than a single agent. */
  multiAgentSpec?: boolean
}
/** One file an upload could not use, and the backend's reason for it. */
export interface FailedImport {
  path: string
  reason: string
}
/**
 * The result of uploading a picked folder. A folder holding several agents yields several `imported`
 * entries, and a partial success stays a partial success: the files that landed are listed, the rest
 * arrive in `failed` each with its own reason.
 */
export interface UploadSpecsResponse {
  ok: boolean
  imported: ImportedSpec[]
  failed: FailedImport[]
  error: string | null
}

// ---- Document upload (multipart, from the browser's own file pickers) -------
/** One document the upload kept, keyed by its path inside the upload. */
export interface UploadedDoc {
  name: string
  chars: number
}
/** One file the upload set aside, and the backend's reason for it. */
export interface RejectedDoc {
  name: string
  reason: string
}
/**
 * The result of uploading business-process documents. The `path` is what the discover, extract,
 * generate and build endpoints read from; the rest of the flow references it, so it outlives the
 * upload request itself.
 */
export interface DocsUploadResponse {
  ok: boolean
  path: string | null
  docs: UploadedDoc[]
  rejected: RejectedDoc[]
  error: string | null
}

export interface StepInfo {
  name: string
  status: string
  durationMs: number
  outputExcerpt: string | null
}
export interface TraceInfo {
  runId: string
  timestamp: string
  sourceUri: string | null
  sourceRef: string | null
  resolvedAt: string | null
  spec: string | null
  goal: string | null
  input: string | null
  planner: string | null
  trustTier: string | null
  /** The model that ran, or null when the platform default ran — the cost map is keyed by model. */
  model: string | null
  steps: StepInfo[]
  success: boolean
  error: string | null
  outputExcerpt: string | null
}

export interface CandidateInfo {
  id: string
  spec: string
  score: number
  baseline: number
  diffSummary: string
  scan: ScanInfo | null
  evidence: TraceInfo[]
  proposedState: string
}
export interface LoopStatus {
  running: boolean
  autoPublish: boolean
}
export interface AutoPublishRequest {
  autoPublish: boolean
}
/** The on-demand loop iteration accepts an explicit model; an empty body means the default. */
export interface LoopTriggerRequest {
  model?: string
}
export interface IterationInfo {
  ran: boolean
  candidates: number
  publishedSpecs: string[]
  queuedSpecs: string[]
  autoPublish: boolean
  errorCode: string | null
  error: string | null
}
export interface ApproveResponse {
  ok: boolean
  location: string | null
  error: string | null
}
export interface RejectResponse {
  ok: boolean
  error: string | null
}

// On-demand text improvement, the revision the studio's Improve buttons ask for.
/** What kind of text the Improve buttons are revising; each picks a revision goal on the backend. */
export type ImproveKind = 'prompt' | 'skill' | 'script'
export interface ImproveTextRequest {
  text: string
  kind: ImproveKind
  /** Absent means the platform's own default model. */
  model?: string
}
export interface ImproveTextResponse {
  improved: string | null
  error: string | null
  errorCode: string | null
}

export interface EvalTaskDto {
  name: string
  input: string
  expected: string
}
export interface EvalRequest {
  source: string
  spec: string
  tasks?: EvalTaskDto[]
  model?: string
}
export interface EvalResponse {
  error: string | null
  errorCode: string | null
  spec: string | null
  score: number | null
  refinementCount: number
  failingTasks: string[]
  passed: boolean
  revisedPrompt: string | null
}

export interface SecurityRequest {
  source: string
  spec: string
}
export interface SecurityResponse {
  error: string | null
  scan: ScanInfo | null
}
export interface TrustRequest {
  source: string
  spec: string
  tier: string
}
export interface TrustResponse {
  error: string | null
  specName: string | null
  tier: string | null
  allowed: boolean
  disallowedGroups: string[]
  declaredToolGroups: string[]
}

export interface RetrieveRequest {
  source: string
  query: string
  /** How many hits to return; omitted means the backend's default. */
  k?: number | null
}
export interface RetrieveResult {
  name: string
  description: string
  /** The curated score — below the scorer's own when the spec is degraded. */
  score: number
  outputType: string | null
  /** The spec's recorded lifecycle state, or "UNKNOWN" when it has no lifecycle sidecar. */
  lifecycleState: string
}
export interface RetrieveResponse {
  error: string | null
  /** The active scorer's name, so the pane can show which one ranked the hits. */
  scorer: string | null
  results: RetrieveResult[]
}

/** One action a sidecar advertised, named as the sidecar named it. */
export interface ActionInfo {
  name: string
  description: string
  /** What the action declares it consumes, so an unrunnable one explains what it wants. */
  inputTypeNames: string[]
  /** False when the action needs anything other than one `UserInput` — this pane has one text box. */
  runnable: boolean
}
export interface BridgeInfo {
  name: string
  baseUrl: string
  /** The catalog URL that was actually contacted. */
  urlProbed: string
  reachable: boolean
  /** The failure, only when unreachable. */
  reason: string | null
  actions: ActionInfo[]
}
export interface BridgesResponse {
  bridges: BridgeInfo[]
  /** Configured entries that were not `name@url`; reported rather than guessed. */
  malformedBridges: string[]
  /** Reported only — the product is not an MCP client, so it never probes or invokes this. */
  mcpEndpoint: string | null
}
export interface RemoteExecuteRequest {
  bridge: string
  action: string
  input: string
}
export interface RemoteExecuteResponse {
  /** Why the product refused to try; `urlProbed` is null beside it, proving nothing was contacted. */
  error: string | null
  bridge: string | null
  action: string | null
  urlProbed: string | null
  /** The content the sidecar returned, null unless it ran the action. */
  output: string | null
  /** Why no process answered, null when one did. */
  reason: string | null
  /** The sidecar's own status when it declined. */
  status: number | null
  /** The sidecar's untouched body when it declined. */
  sidecarBody: string | null
}

/**
 * True when a response is the structured "no model endpoint configured" error — the endpoint-gated
 * panes (Run, Build, Eval) render a dedicated banner for it rather than a generic failure.
 */
export function isModelNotConfigured(response: {
  errorCode?: string | null
} | null | undefined): boolean {
  return response?.errorCode === 'MODEL_NOT_CONFIGURED'
}
