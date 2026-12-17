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

export interface RunBoard {
  runtime: string
  runs: RunEntry[]
  pulled: boolean
  asOf: string | null
}

export interface StepView {
  name: string
  state: string
}

export interface RunSignal {
  kind: SignalKind
  detail: string | null
  tier: string | null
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
}
