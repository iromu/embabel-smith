/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// The served shapes the view tests mount against, one builder per DTO so a test states only
// the fields its claim turns on.

import type {
  AgentView,
  DashboardView,
  FleetRun,
  FleetSignal,
  MetricsView,
  ReachabilityTransition,
  RunFlowView,
  RuntimeEntry,
} from '../api/types'

export function runtime(overrides: Partial<RuntimeEntry> = {}): RuntimeEntry {
  return {
    identity: 'rt-1',
    runtimeId: 'runtime-a2a',
    url: 'http://localhost:18092',
    registeredVia: ['MANUAL'],
    reachable: true,
    probedAt: new Date().toISOString(),
    inventory: {
      name: 'runtime-a2a',
      goals: ['briefDone'],
      actions: ['doIt'],
      models: ['gpt-4o'],
      toolGroups: ['math'],
      skills: [],
    },
    pushedRuns: [],
    pushedAt: null,
    ...overrides,
  }
}

export function agent(overrides: Partial<AgentView> = {}): AgentView {
  return {
    runtime: 'rt-1',
    goal: 'briefDone',
    reachable: true,
    running: 0,
    completed: 0,
    failed: 0,
    lastRunAt: null,
    lastRunId: null,
    ...overrides,
  }
}

export function dashboard(agents: AgentView[]): DashboardView {
  return {
    agents,
    runtimesUp: 1,
    runtimesTotal: 1,
    activeRuns: agents.reduce((sum, entry) => sum + entry.running, 0),
    asOf: new Date().toISOString(),
  }
}

export function fleetRun(overrides: Partial<FleetRun> = {}): FleetRun {
  return {
    runId: 'run-1',
    goal: 'briefDone',
    status: 'RUNNING',
    startedAt: null,
    refusalReason: null,
    runtime: 'rt-1',
    pulled: true,
    ...overrides,
  }
}

export function reachTransition(overrides: Partial<ReachabilityTransition> = {}): ReachabilityTransition {
  return {
    at: new Date().toISOString(),
    reachable: true,
    ...overrides,
  }
}

export function signal(overrides: Partial<FleetSignal> = {}): FleetSignal {
  return {
    runtime: 'rt-1',
    runId: 'run-1',
    goal: 'briefDone',
    kind: 'RUN_ERROR',
    detail: null,
    tier: null,
    at: new Date().toISOString(),
    ...overrides,
  }
}

export function metrics(overrides: Partial<MetricsView> = {}): MetricsView {
  return {
    samples: [
      { at: new Date(Date.now() - 120000).toISOString(), eventsPerMinute: 8, activeRuns: 1 },
      { at: new Date().toISOString(), eventsPerMinute: 14, activeRuns: 2 },
    ],
    runs: [{ minute: new Date().toISOString(), started: 2, completed: 1, failed: 0 }],
    tiles: {
      eventsPerMinute: 14,
      activeRuns: 2,
      runtimesUp: 1,
      runtimesTotal: 1,
      failedLastHour: 0,
    },
    asOf: new Date().toISOString(),
    ...overrides,
  }
}

export function flow(overrides: Partial<RunFlowView> = {}): RunFlowView {
  return {
    runId: 'run-1',
    goal: 'briefDone',
    status: 'running',
    steps: [
      { name: 's1', state: 'completed' },
      { name: 's2', state: 'running' },
    ],
    completedSteps: 1,
    planStepCount: 2,
    elapsedMillis: 6000,
    signals: [],
    live: true,
    eventsLastMinute: 12,
    lastEventAt: new Date().toISOString(),
    ...overrides,
  }
}
