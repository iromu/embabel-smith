/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// The served shapes, one per Java record on the admin surface.

export type RunStatus = 'RUNNING' | 'COMPLETED' | 'FAILED' | 'TERMINATED' | 'REFUSED'

export type RegistrationSource = 'MANUAL' | 'SELF'

export type SignalKind =
  | 'FAILED_STEP'
  | 'TIER_REFUSAL'
  | 'UNREGISTERED_TOOL_GROUP'
  | 'RUN_ERROR'
  | 'LLM_WARNING'

export interface RunEntry {
  runId: string
  goal: string | null
  status: RunStatus
  startedAt: string | null
  refusalReason: string | null
}

export interface RuntimeInventory {
  name: string
  goals: string[]
  actions: string[]
  models: string[]
  toolGroups: string[]
  skills: string[]
}

export interface RuntimeEntry {
  identity: string
  runtimeId: string | null
  url: string | null
  registeredVia: RegistrationSource[]
  reachable: boolean | null
  probedAt: string | null
  inventory: RuntimeInventory | null
  pushedRuns: RunEntry[]
  pushedAt: string | null
}

/** One reachability verdict the probe recorded: when the runtime was seen up or down. */
export interface ReachabilityTransition {
  at: string
  reachable: boolean
}

export interface RunBoard {
  runtime: string
  runs: RunEntry[]
  pulled: boolean
  asOf: string | null
}

/** A run merged into the fleet-wide listing: the run plus the runtime whose board carried it. */
export interface FleetRun extends RunEntry {
  runtime: string
  pulled: boolean
}

export interface StepView {
  name: string
  state: string
  /** Offsets from the run's start, when the stream or the trace carried the time. */
  startMillis?: number | null
  endMillis?: number | null
}

export interface RunSignal {
  kind: SignalKind
  detail: string | null
  tier: string | null
}

/** One listed run's failure signal on the fleet's surface: the run plus the runtime that carried it. */
export interface FleetSignal {
  runtime: string
  runId: string
  goal: string | null
  kind: SignalKind
  detail: string | null
  tier: string | null
  at: string | null
}

export interface RunFlowView {
  runId: string
  goal: string | null
  status: string
  steps: StepView[]
  completedSteps: number
  planStepCount: number
  elapsedMillis: number
  signals: RunSignal[]
  live: boolean
  eventsLastMinute: number
  lastEventAt: string | null
}

export interface AgentView {
  runtime: string
  goal: string
  reachable: boolean | null
  running: number
  completed: number
  failed: number
  lastRunAt: string | null
  lastRunId: string | null
}

export interface DashboardView {
  agents: AgentView[]
  runtimesUp: number
  runtimesTotal: number
  activeRuns: number
  asOf: string
}

export interface MetricSample {
  at: string
  eventsPerMinute: number
  activeRuns: number
}

export interface RunMinute {
  minute: string
  started: number
  completed: number
  failed: number
}

export interface MetricsTiles {
  eventsPerMinute: number
  activeRuns: number
  runtimesUp: number
  runtimesTotal: number
  failedLastHour: number
}

export interface MetricsView {
  samples: MetricSample[]
  runs: RunMinute[]
  tiles: MetricsTiles
  asOf: string
}
