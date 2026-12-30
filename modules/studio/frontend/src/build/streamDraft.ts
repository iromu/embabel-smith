/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The spec the model is writing, read off the build stream as it is produced. The stream is the
 * model's raw output — one or more JSON documents, possibly fenced, the last still incomplete —
 * so the extractor takes what closes and reads the piece still being written leniently. A complete
 * document parses whole; a trailing partial one yields its closed pieces plus the one in flight,
 * marked so the views can pulse it and let it settle as it closes.
 */

export interface DraftStep {
  name: string
  description: string
  /** The types the step reads — the canvas graph wires its TYPE edges from these. */
  inputTypeNames?: string[]
  outputTypeName?: string
  references?: string[]
  toolGroups?: string[]
  /** True while the model is still writing this step — the one piece the views pulse. */
  writing?: boolean
}

export interface DraftGoal {
  name: string
  description?: string
  outputTypeName?: string
  export?: boolean
  /** True while the model is still writing this goal — the one piece the views pulse. */
  writing?: boolean
}

export interface DraftAgent {
  name: string | null
  version?: string
  steps: DraftStep[]
  goal: DraftGoal | null
}

export interface Draft {
  /** A single-agent spec, or the multi-agent unit the model attempted. */
  kind: 'spec' | 'multi-agent-spec'
  /** The spec's agent name, or the multi-agent-spec's process name; null until it has been written. */
  name: string | null
  agents: DraftAgent[]
  /** True once the whole document parsed; false while the model is still writing it. */
  complete: boolean
}

/**
 * The one piece the model is writing — the step or goal the extractor marked in flight — or null
 * when every piece has closed. The views pulse this piece and only this piece.
 */
export function writingPieceOf(draft: Draft): { kind: 'step' | 'goal'; name: string } | null {
  for (const agent of draft.agents) {
    for (const step of agent.steps) {
      if (step.writing) return { kind: 'step', name: step.name }
    }
    if (agent.goal !== null && agent.goal.writing) return { kind: 'goal', name: agent.goal.name }
  }
  return null
}

/** The index just past the bracket closing the one at {@link open}, or -1 while it is still open. */
function balancedEnd(text: string, open: number): number {
  let depth = 0
  let inString = false
  let escaped = false
  for (let i = open; i < text.length; i++) {
    const c = text[i]
    if (escaped) {
      escaped = false
      continue
    }
    if (inString) {
      if (c === '\\') escaped = true
      else if (c === '"') inString = false
      continue
    }
    if (c === '"') inString = true
    else if (c === '{' || c === '[') depth++
    else if ((c === '}' || c === ']') && --depth === 0) return i + 1
  }
  return -1
}

/** Markdown fences the model sometimes wraps its JSON in; stripped so the scan sees only code. */
function stripFences(text: string): string {
  return text.replace(/```[a-z]*\n?/g, '')
}

function str(value: unknown): string | undefined {
  return typeof value === 'string' ? value : undefined
}

/** A string field off an object's text: parsed whole when the object is complete, regexed when not. */
function fieldString(objectText: string, key: string): string | null {
  try {
    const parsed = JSON.parse(objectText) as Record<string, unknown>
    return str(parsed[key]) ?? null
  } catch {
    const m = new RegExp(`"${key}"\\s*:\\s*"((?:[^"\\\\]|\\\\.)*)"`).exec(objectText)
    return m ? (m[1] as string).replace(/\\"/g, '"').replace(/\\\\/g, '\\') : null
  }
}

function stringArray(value: unknown): string[] | undefined {
  return Array.isArray(value) ? value.filter((v): v is string => typeof v === 'string') : undefined
}

/** A string-array field off an object's text, read the way {@link fieldString} reads a string. */
function fieldStrings(objectText: string, key: string): string[] | undefined {
  try {
    return stringArray((JSON.parse(objectText) as Record<string, unknown>)[key])
  } catch {
    const m = new RegExp(`"${key}"\\s*:\\s*\\[([^\\]]*)\\]`).exec(objectText)
    if (m === null) return undefined
    const items = [...(m[1] as string).matchAll(/"((?:[^"\\]|\\.)*)"/g)].map((x) =>
      (x[1] as string).replace(/\\"/g, '"').replace(/\\\\/g, '\\'),
    )
    return items.length > 0 ? items : undefined
  }
}

/** A boolean field off an object's text, read the way {@link fieldString} reads a string. */
function fieldBool(objectText: string, key: string): boolean | undefined {
  try {
    const value = (JSON.parse(objectText) as Record<string, unknown>)[key]
    return typeof value === 'boolean' ? value : undefined
  } catch {
    const m = new RegExp(`"${key}"\\s*:\\s*(true|false)`).exec(objectText)
    return m === null ? undefined : m[1] === 'true'
  }
}

/** The balanced object written after {@link key}, or null when the key is absent or still open. */
function objectAfterKey(text: string, key: string): string | null {
  const m = new RegExp(`"${key}"\\s*:\\s*\\{`).exec(text)
  if (m === null) return null
  const open = (m.index as number) + m[0].length - 1
  const end = balancedEnd(text, open)
  return end === -1 ? null : text.slice(open, end)
}

/** The complete `{...}` elements of the array written after {@link key}, in order. */
function arrayElements(text: string, key: string): string[] {
  const m = new RegExp(`"${key}"\\s*:\\s*\\[`).exec(text)
  if (m === null) return []
  const arrOpen = (m.index as number) + m[0].length - 1
  const arrEnd = balancedEnd(text, arrOpen)
  const inner = arrEnd === -1 ? text.slice(arrOpen + 1) : text.slice(arrOpen + 1, arrEnd - 1)
  const elements: string[] = []
  let i = 0
  while (i < inner.length) {
    const open = inner.indexOf('{', i)
    if (open === -1) break
    const end = balancedEnd(inner, open)
    if (end === -1) break
    elements.push(inner.slice(open, end))
    i = end
  }
  return elements
}

/**
 * The array's trailing `{...` element that has not closed yet — the piece the model is writing —
 * or null when the array is closed or holds no open element. Its fields are read leniently, so
 * the piece can be drawn and pulsed as the tokens land instead of vanishing until it closes.
 */
function trailingOpenElement(text: string, key: string): string | null {
  const m = new RegExp(`"${key}"\\s*:\\s*\\[`).exec(text)
  if (m === null) return null
  const arrOpen = (m.index as number) + m[0].length - 1
  if (balancedEnd(text, arrOpen) !== -1) return null
  const inner = text.slice(arrOpen + 1)
  let i = 0
  while (i < inner.length) {
    const open = inner.indexOf('{', i)
    if (open === -1) return null
    const end = balancedEnd(inner, open)
    if (end === -1) return inner.slice(open)
    i = end
  }
  return null
}

/** The object after {@link key} that has not closed yet — the piece the model is writing — or null. */
function openObjectAfterKey(text: string, key: string): string | null {
  const m = new RegExp(`"${key}"\\s*:\\s*\\{`).exec(text)
  if (m === null) return null
  const open = (m.index as number) + m[0].length - 1
  if (balancedEnd(text, open) !== -1) return null
  return text.slice(open)
}

function stepFromElement(element: string): DraftStep {
  return {
    name: fieldString(element, 'name') ?? '',
    description: fieldString(element, 'description') ?? '',
    inputTypeNames: fieldStrings(element, 'inputTypeNames'),
    outputTypeName: fieldString(element, 'outputTypeName') ?? undefined,
    references: fieldStrings(element, 'references'),
    toolGroups: fieldStrings(element, 'toolGroups'),
  }
}

function goalFrom(text: string): DraftGoal | null {
  const goal = objectAfterKey(text, 'goal')
  if (goal !== null) {
    return {
      name: fieldString(goal, 'name') ?? '',
      description: fieldString(goal, 'description') ?? undefined,
      outputTypeName: fieldString(goal, 'outputTypeName') ?? undefined,
      export: fieldBool(goal, 'export'),
    }
  }
  // No closed goal: the model may be writing one now. Read what has landed so far, marked in
  // flight — but only once it has a name, so a goal that has merely opened is not an empty pulse.
  const open = openObjectAfterKey(text, 'goal')
  if (open === null) return null
  const name = fieldString(open, 'name') ?? ''
  if (name === '') return null
  return {
    name,
    description: fieldString(open, 'description') ?? undefined,
    outputTypeName: fieldString(open, 'outputTypeName') ?? undefined,
    export: fieldBool(open, 'export'),
    writing: true,
  }
}

/** The agent's name from its manifest, falling back to the document's own name or process. */
function agentName(text: string, manifest: string | null): string | null {
  if (manifest !== null) return fieldString(manifest, 'name')
  return fieldString(text, 'process') ?? fieldString(text, 'name')
}

function agentFromText(text: string): DraftAgent {
  const manifest = objectAfterKey(text, 'manifest')
  const steps = arrayElements(text, 'steps').map(stepFromElement).filter((s) => s.name !== '')
  // The step the model is writing now: the steps array's trailing open element, drawn as it fills in.
  const openStep = trailingOpenElement(text, 'steps')
  if (openStep !== null) {
    const step = stepFromElement(openStep)
    if (step.name !== '') steps.push({ ...step, writing: true })
  }
  return {
    name: agentName(text, manifest),
    version: manifest !== null ? fieldString(manifest, 'version') ?? undefined : undefined,
    steps,
    goal: goalFrom(text),
  }
}

/** One multi-agent-spec member, read the way a whole spec is read — the helpers are shape-agnostic. */
function memberFromElement(element: string): DraftAgent | null {
  const agent = agentFromText(element)
  if (agent.name === null && agent.steps.length === 0 && agent.goal === null) return null
  return agent
}

function draftFromObject(obj: Record<string, unknown>, complete: boolean): Draft | null {
  const agents = obj['agents']
  if (Array.isArray(agents)) {
    const members = agents.map(memberFromObject).filter((a): a is DraftAgent => a !== null)
    if (members.length === 0 && !complete) return null
    return {
      kind: 'multi-agent-spec',
      name: str(obj['process']) ?? str((obj['manifest'] as Record<string, unknown> | undefined)?.['name']) ?? null,
      agents: members,
      complete,
    }
  }
  if (obj['goal'] != null && Array.isArray(obj['steps'])) {
    const agent = memberFromObject(obj)
    if (agent === null) return null
    return { kind: 'spec', name: agent.name, agents: [agent], complete }
  }
  return null
}

function memberFromObject(obj: unknown): DraftAgent | null {
  if (obj == null || typeof obj !== 'object') return null
  const o = obj as Record<string, unknown>
  const manifest = o['manifest'] as Record<string, unknown> | undefined
  const name = str(manifest?.['name']) ?? null
  const steps = Array.isArray(o['steps'])
    ? (o['steps'] as Record<string, unknown>[]).map((s) => ({
        name: str(s['name']) ?? '',
        description: str(s['description']) ?? '',
        inputTypeNames: stringArray(s['inputTypeNames']),
        outputTypeName: str(s['outputTypeName']),
        references: stringArray(s['references']),
        toolGroups: stringArray(s['toolGroups']),
      })).filter((s) => s.name !== '')
    : []
  const goalObj = o['goal']
  const goalExport = goalObj != null && typeof goalObj === 'object'
    ? (goalObj as Record<string, unknown>)['export']
    : undefined
  const goal = goalObj != null && typeof goalObj === 'object'
    ? {
        name: str((goalObj as Record<string, unknown>)['name']) ?? '',
        description: str((goalObj as Record<string, unknown>)['description']),
        outputTypeName: str((goalObj as Record<string, unknown>)['outputTypeName']),
        export: typeof goalExport === 'boolean' ? goalExport : undefined,
      }
    : null
  if (name === null && steps.length === 0 && goal === null) return null
  return { name, version: str(manifest?.['version']) ?? undefined, steps, goal }
}

/** The trailing document the model is still writing, read leniently: closed pieces plus the one in flight. */
function lenientDraft(text: string): Draft | null {
  if (/"agents"\s*:/.test(text)) {
    const members = arrayElements(text, 'agents').map(memberFromElement).filter((a): a is DraftAgent => a !== null)
    // The member the model is writing now: the agents array's trailing open element, read leniently
    // so its own in-flight step or goal is marked too.
    const openMember = trailingOpenElement(text, 'agents')
    if (openMember !== null) {
      const agent = memberFromElement(openMember)
      if (agent !== null) members.push(agent)
    }
    const name = fieldString(text, 'process')
    if (name === null && members.length === 0) return null
    return { kind: 'multi-agent-spec', name, agents: members, complete: false }
  }
  const agent = agentFromText(text)
  if (agent.name === null && agent.steps.length === 0 && agent.goal === null) return null
  return { kind: 'spec', name: agent.name, agents: [agent], complete: false }
}

/**
 * Every spec the stream holds so far, in the order the model wrote them: each complete document
 * parsed whole, the trailing partial one read for the pieces that have closed. The model's output
 * is one or more JSON documents — the compile spec, then a multi-agent attempt — so a build can
 * hold more than one draft, and the last is the one still being written.
 */
export function extractDrafts(text: string): Draft[] {
  const cleaned = stripFences(text)
  const drafts: Draft[] = []
  let i = 0
  while (i < cleaned.length) {
    const open = cleaned.indexOf('{', i)
    if (open === -1) break
    const end = balancedEnd(cleaned, open)
    if (end === -1) {
      const draft = lenientDraft(cleaned.slice(open))
      if (draft !== null) drafts.push(draft)
      break
    }
    const doc = cleaned.slice(open, end)
    try {
      const draft = draftFromObject(JSON.parse(doc) as Record<string, unknown>, true)
      if (draft !== null) drafts.push(draft)
    } catch {
      // A complete-but-malformed document: read it leniently rather than dropping it whole.
      const draft = lenientDraft(doc)
      if (draft !== null) drafts.push(draft)
    }
    i = end
  }
  return drafts
}
