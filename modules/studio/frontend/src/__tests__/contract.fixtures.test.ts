/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import { describe, expect, it } from 'vitest'

import type {
  CostSettings,
  CostSettingsSaveResponse,
  IterationInfo,
  ModelCatalog,
  SpecInfo,
  RunResponse,
  SimulateResponse,
  SkillInfo,
  SourceInfo,
  StatusInfo,
  StoredAgentSpecInfo,
  StoredAgentSpecResponse,
  StoredSpecInfo,
  StorageSettings,
  TraceInfo,
  TrustResponse,
} from '../api/types'
import type { ComposeActionSpec, ComposeGoalSpec, ComposeAgentSpec } from '../compose/model'

import checkTrustFixture from '../../test-fixtures/api/check-trust.json'
import costGetFixture from '../../test-fixtures/api/cost-settings-get.json'
import costPutFixture from '../../test-fixtures/api/cost-settings-put.json'
import costRefusalFixture from '../../test-fixtures/api/cost-settings-refusal.json'
import goalsFixture from '../../test-fixtures/api/goals.json'
import improveFixture from '../../test-fixtures/api/improve-ok.json'
import modelsFixture from '../../test-fixtures/api/models.json'
import agentSpecsFixture from '../../test-fixtures/api/agent-specs.json'
import runErrorFixture from '../../test-fixtures/api/run-error.json'
import runOkFixture from '../../test-fixtures/api/run-ok.json'
import simulate500Fixture from '../../test-fixtures/api/simulate-500.json'
import simulateOkFixture from '../../test-fixtures/api/simulate-ok.json'
import skillsFixture from '../../test-fixtures/api/skills.json'
import sourcesFixture from '../../test-fixtures/api/sources.json'
import statusFixture from '../../test-fixtures/api/status.json'
import storageFixture from '../../test-fixtures/api/storage-settings.json'
import storedAgentSpecFixture from '../../test-fixtures/api/stored-agent-spec.coding.json'
import storedAgentSpecsFixture from '../../test-fixtures/api/stored-agent-specs.json'
import storedSpecsFixture from '../../test-fixtures/api/stored-specs.json'
import tracesFixture from '../../test-fixtures/api/traces.coding.json'

/** Asserts every named key is present on the response object, including when its value is null. */
function readsKeys(value: object, keys: string[]): void {
  for (const key of keys) expect(key in value, `response is missing "${key}"`).toBe(true)
}

/**
 * A JSON import widens a discriminant to `string`, so the union member is re-narrowed here rather
 * than cast: an unexpected wire value throws instead of quietly typing as the first alternative.
 */
function asSourceKind(kind: string): SourceInfo['kind'] {
  if (kind !== 'folder' && kind !== 'git') throw new Error(`source kind "${kind}" is outside the declared union`)
  return kind
}

function asSpecKind(kind: string): StoredSpecInfo['kind'] {
  if (kind !== 'spec' && kind !== 'multi-agent-spec') throw new Error(`spec kind "${kind}" is outside the declared union`)
  return kind
}

function asGoalSpec(goal: { stepType: string; name: string; description: string; outputTypeName: string; export: boolean }): ComposeGoalSpec {
  if (goal.stepType !== 'goal') throw new Error(`goal stepType "${goal.stepType}" is not "goal"`)
  return { stepType: 'goal', name: goal.name, description: goal.description, outputTypeName: goal.outputTypeName, export: goal.export }
}

function asActionSpec(step: { stepType: string; name: string; description: string; inputTypeNames: string[]; outputTypeName: string; prompt: string; toolGroups?: string[] }): ComposeActionSpec {
  if (step.stepType !== 'action') throw new Error(`step stepType "${step.stepType}" is not "action"`)
  return {
    stepType: 'action',
    name: step.name,
    description: step.description,
    inputTypeNames: step.inputTypeNames,
    outputTypeName: step.outputTypeName,
    prompt: step.prompt,
    toolGroups: step.toolGroups,
  }
}

/** The spec as the store's own JSON carries it, before the literal discriminants are re-narrowed. */
interface SpecWire {
  manifest: { name: string; version: string }
  goal: { stepType: string; name: string; description: string; outputTypeName: string; export: boolean }
  steps: Array<{ stepType: string; name: string; description: string; inputTypeNames: string[]; outputTypeName: string; prompt: string; toolGroups?: string[] }>
  types: Array<{ name: string; description: string }>
}

function asComposeAgentSpec(spec: SpecWire): ComposeAgentSpec {
  return {
    manifest: { name: spec.manifest.name, version: spec.manifest.version },
    goal: asGoalSpec(spec.goal),
    steps: spec.steps.map(asActionSpec),
    types: spec.types.map((t) => ({ name: t.name, description: t.description })),
  }
}

// ---- Compile-time contract: each fixture is the response type it stands for -----------------

const status: StatusInfo = statusFixture
const models: ModelCatalog = modelsFixture
const sources: SourceInfo[] = sourcesFixture.map((s) => ({ uri: s.uri, kind: asSourceKind(s.kind) }))
const specs: SpecInfo[] = agentSpecsFixture
const goals: string[] = goalsFixture
const skills: SkillInfo[] = skillsFixture
const storedAgentSpecs: StoredAgentSpecInfo[] = storedAgentSpecsFixture
const storedSpecs: StoredSpecInfo[] = storedSpecsFixture.map((s) => ({ ...s, kind: asSpecKind(s.kind) }))
const storedAgentSpec: StoredAgentSpecResponse = {
  spec: asComposeAgentSpec(storedAgentSpecFixture.spec),
  error: storedAgentSpecFixture.error,
  warnings: storedAgentSpecFixture.warnings,
}
const traces: TraceInfo[] = tracesFixture
const simulateOk: SimulateResponse = simulateOkFixture
const runOk: RunResponse = runOkFixture
const runError: RunResponse = runErrorFixture
const costGet: CostSettings = costGetFixture
const costPut: CostSettingsSaveResponse = costPutFixture
const costRefusal: CostSettingsSaveResponse = costRefusalFixture
const storage: StorageSettings = storageFixture
const trust: TrustResponse = checkTrustFixture
const iteration: IterationInfo = improveFixture

describe('api contract fixtures — keys the frontend reads', () => {
  it('status carries what the header and the default-model role read', () => {
    readsKeys(status, ['configured', 'model', 'error'])
    expect(status.model).toBe('instruct')
  })

  it('models carries the selector list and the platform default', () => {
    readsKeys(models, ['models', 'defaultModel'])
    expect(models.models).toContain('instruct')
  })

  it('sources carries the uri the run posts to and the kind the picker labels', () => {
    for (const source of sourcesFixture) readsKeys(source, ['uri', 'kind'])
    expect(sources[0].uri).toBe('folder:/srv/embabel/agent-specs')
  })

  it('specs carries the lifecycle card fields', () => {
    for (const spec of agentSpecsFixture) readsKeys(spec, ['name', 'contentHash', 'lifecycleState', 'baselinePassRate', 'drift', 'updatedAt'])
  })

  it('goals is a list of goal names the Run pane offers', () => {
    expect(goals.length).toBeGreaterThan(0)
    expect(goals.every((g) => typeof g === 'string')).toBe(true)
  })

  it('skills carries the name, description and script count the skill nodes read', () => {
    for (const skill of skillsFixture) readsKeys(skill, ['name', 'description', 'scripts'])
  })

  it('stored-agent-specs carries the picker fields and nothing beyond the step count', () => {
    for (const spec of storedAgentSpecsFixture) readsKeys(spec, ['name', 'goal', 'steps'])
    expect(storedAgentSpecs.map((p) => p.name)).toContain('coding')
  })

  it('stored-specs carries the unified list: both kinds with the four counts the selectors show', () => {
    for (const spec of storedSpecsFixture) readsKeys(spec, ['name', 'kind', 'goal', 'steps', 'agents', 'skills'])
    expect(storedSpecs.map((s) => s.name)).toContain('coding')
    expect(storedSpecs[0].kind).toBe('spec')
    expect(storedSpecs[1].kind).toBe('multi-agent-spec')
  })

  it('a stored spec carries the canvas graph the flow builder draws', () => {
    readsKeys(storedAgentSpecFixture, ['spec', 'error', 'warnings'])
    const spec = storedAgentSpecFixture.spec
    readsKeys(spec, ['manifest', 'goal', 'steps', 'types'])
    readsKeys(spec.manifest, ['name', 'version'])
    readsKeys(spec.goal, ['stepType', 'name', 'description', 'outputTypeName', 'export'])
    for (const step of spec.steps) readsKeys(step, ['stepType', 'name', 'description', 'inputTypeNames', 'outputTypeName', 'prompt'])
    for (const type of spec.types) readsKeys(type, ['name', 'description'])
    expect(storedAgentSpec.spec?.steps).toHaveLength(3)
  })

  it('traces carries the run rows, the step drill-down and the model the price map keys on', () => {
    expect(traces).toHaveLength(3)
    for (const trace of tracesFixture) {
      readsKeys(trace, ['runId', 'timestamp', 'sourceUri', 'sourceRef', 'resolvedAt', 'spec', 'goal', 'input', 'planner', 'trustTier', 'model', 'steps', 'success', 'error', 'outputExcerpt'])
      for (const step of trace.steps) readsKeys(step, ['name', 'status', 'durationMs', 'outputExcerpt'])
      expect(trace.model).toBe('instruct')
    }
  })

  it('a successful simulate carries the transcript lines and the step names', () => {
    readsKeys(simulateOkFixture, ['success', 'output', 'error', 'errorCode', 'steps'])
    for (const step of simulateOkFixture.steps) readsKeys(step, ['name', 'status', 'durationMs', 'outputExcerpt'])
  })

  it('a run response carries the id, verdict, output and error code on both paths', () => {
    readsKeys(runOkFixture, ['success', 'output', 'error', 'errorCode', 'runId'])
    readsKeys(runErrorFixture, ['success', 'output', 'error', 'errorCode', 'runId'])
    expect(runError.errorCode).toBe('MODEL_NOT_CONFIGURED')
  })

  it('cost settings carry the price map on the get and the stored map on the save', () => {
    readsKeys(costGetFixture, ['prices'])
    expect(costGet.prices['instruct']).toBe(0.01)
    readsKeys(costPutFixture, ['ok', 'settings', 'error'])
    readsKeys(costPutFixture.settings ?? {}, ['prices'])
  })

  it('a refused cost save is a 200 with ok false, a null settings and a reason', () => {
    readsKeys(costRefusalFixture, ['ok', 'settings', 'error'])
    expect(costRefusal.ok).toBe(false)
    expect(costRefusal.settings).toBeNull()
    expect(costRefusal.error).toBeTruthy()
  })

  it('storage settings carry the spec database and the trace selection the storage form binds', () => {
    // The GET response also carries specDb.configured — DbSettings.isConfigured() is a derived
    // accessor, serialized beside the components but not one of them, and no StorageDbSettings
    // field declares it. It stays out of the fixture and out of this list; DtoFixtureTest names it.
    readsKeys(storageFixture, ['specDb', 'trace'])
    readsKeys(storageFixture.specDb, ['url', 'user', 'password'])
    readsKeys(storageFixture.trace, ['type', 'url', 'user', 'password'])
  })

  it('a trust check carries the verdict, the tier and both group lists', () => {
    readsKeys(checkTrustFixture, ['error', 'specName', 'tier', 'allowed', 'disallowedGroups', 'declaredToolGroups'])
    expect(trust.allowed).toBe(trust.disallowedGroups.length === 0)
  })

  it('an improvement iteration carries the counts, the spec lists and the endpoint error code', () => {
    readsKeys(improveFixture, ['ran', 'candidates', 'publishedSpecs', 'queuedSpecs', 'autoPublish', 'errorCode', 'error'])
  })

  it('a 500 is the Spring error envelope, which the client never parses', () => {
    readsKeys(simulate500Fixture, ['timestamp', 'status', 'error', 'path'])
    expect(simulate500Fixture.status).toBe(500)
    expect(simulate500Fixture.path).toBe('/api/simulate')
  })
})
