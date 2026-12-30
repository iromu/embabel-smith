/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// This routing must mirror the upload endpoint exactly — a divergence makes the preview lie about what Import stores.

import { folderPrefix, relativePath } from './upload'

export type PreviewNode =
  | {
      kind: 'dir'
      name: string
      path: string
      children: PreviewNode[]
      annotation?: 'multi-agent-spec' | 'agent'
    }
  | { kind: 'file'; name: string; path: string }

/** One agent of a multi-agent-spec, as the created panel lists it. */
export interface PreviewMember {
  name: string
  steps: number
  hasSkills: boolean
}

/** What the import will store: each annotated directory is exactly one stored record. */
export type PreviewCreated =
  | { kind: 'multi-agent-spec'; path: string; name: string; members: PreviewMember[] }
  | { kind: 'agent'; path: string; name: string; steps: number; hasSkills: boolean }

export interface ImportPreview {
  multiAgentSpecs: number
  agents: number
  files: number
  created: PreviewCreated[]
  totalAgents: number
  root: PreviewNode
}

interface MutableDir {
  kind: 'dir'
  name: string
  path: string
  dirs: Map<string, MutableDir>
  files: Map<string, Extract<PreviewNode, { kind: 'file' }>>
  annotation?: 'multi-agent-spec' | 'agent'
}

/** Paths are relative to the picked folder's root, which is the empty string. */
function insert(root: MutableDir, relPath: string): void {
  const at = relPath.lastIndexOf('/')
  let dir = root
  for (const segment of at === -1 ? [] : relPath.slice(0, at).split('/')) {
    const existing = dir.dirs.get(segment)
    if (existing !== undefined) {
      dir = existing
      continue
    }
    const made: MutableDir = {
      kind: 'dir',
      name: segment,
      path: dir.path === '' ? segment : `${dir.path}/${segment}`,
      dirs: new Map(),
      files: new Map(),
    }
    dir.dirs.set(segment, made)
    dir = made
  }
  const name = at === -1 ? relPath : relPath.slice(at + 1)
  dir.files.set(name, { kind: 'file', name, path: dir.path === '' ? name : `${dir.path}/${name}` })
}

function underAnySpec(path: string, specs: Set<string>): boolean {
  for (const spec of specs) {
    // An empty spec path is the picked folder's own root: every directory in it is then a member.
    if (path === spec || spec === '' || path.startsWith(`${spec}/`)) return true
  }
  return false
}

function annotate(dir: MutableDir, specs: Set<string>): void {
  // agents.yml wins over manifest.yml in the same folder: the endpoint imports that folder as an
  // multi-agent-spec, and its manifest.yml is a member, never a standalone agent. Ancestors are visited
  // before descendants, so every spec that could contain `dir` is already in `specs` here.
  if (dir.files.has('agents.yml')) {
    dir.annotation = 'multi-agent-spec'
    specs.add(dir.path)
  } else if (dir.files.has('manifest.yml') && !underAnySpec(dir.path, specs)) {
    dir.annotation = 'agent'
  }
  for (const child of dir.dirs.values()) annotate(child, specs)
}

function compareNodes(a: PreviewNode, b: PreviewNode): number {
  if (a.kind !== b.kind) return a.kind === 'dir' ? -1 : 1
  return a.name.localeCompare(b.name)
}

function finalize(dir: MutableDir): PreviewNode {
  const children: PreviewNode[] = []
  for (const child of dir.dirs.values()) children.push(finalize(child))
  for (const file of dir.files.values()) children.push(file)
  children.sort(compareNodes)
  const node: Extract<PreviewNode, { kind: 'dir' }> = { kind: 'dir', name: dir.name, path: dir.path, children }
  if (dir.annotation !== undefined) node.annotation = dir.annotation
  return node
}

function tally(node: PreviewNode): { multiAgentSpecs: number; agents: number; files: number } {
  if (node.kind === 'file') return { multiAgentSpecs: 0, agents: 0, files: 1 }
  let multiAgentSpecs = node.annotation === 'multi-agent-spec' ? 1 : 0
  let agents = node.annotation === 'agent' ? 1 : 0
  let files = 0
  for (const child of node.children) {
    const t = tally(child)
    multiAgentSpecs += t.multiAgentSpecs
    agents += t.agents
    files += t.files
  }
  return { multiAgentSpecs, agents, files }
}

function childPath(dirPath: string, name: string): string {
  return dirPath === '' ? name : `${dirPath}/${name}`
}

// The backend's MultiAgentSpecReader counts a spec's agents as its immediate subdirectories holding a
// manifest.yml — depth one, no deeper — so the preview lists the same members.
function memberDirs(dir: Extract<PreviewNode, { kind: 'dir' }>): Extract<PreviewNode, { kind: 'dir' }>[] {
  return dir.children.filter(
    (child): child is Extract<PreviewNode, { kind: 'dir' }> =>
      child.kind === 'dir' && child.children.some((file) => file.kind === 'file' && file.name === 'manifest.yml'),
  )
}

// AgentSpecReader reads the steps as the .yml/.yaml files directly under `steps/`, so the count is
// that same list.
function stepCount(dir: Extract<PreviewNode, { kind: 'dir' }>): number {
  const steps = dir.children.find(
    (child): child is Extract<PreviewNode, { kind: 'dir' }> => child.kind === 'dir' && child.name === 'steps',
  )
  if (steps === undefined) return 0
  return steps.children.filter(
    (file) => file.kind === 'file' && (file.name.endsWith('.yml') || file.name.endsWith('.yaml')),
  ).length
}

// A `skills` dir node only ever exists when a file sits under it — dirs are built from file paths —
// so its presence is the answer: the skills folder was picked, or it is not part of the import.
function hasSkills(dir: Extract<PreviewNode, { kind: 'dir' }>): boolean {
  return dir.children.some((child) => child.kind === 'dir' && child.name === 'skills')
}

/**
 * The first top-level `key:` value in a spec file's text. No YAML library: the preview only needs
 * one scalar, and a file it cannot make sense of falls back to the folder name rather than breaking
 * the whole preview.
 */
function topLevelValue(text: string, key: string): string | undefined {
  for (const line of text.split('\n')) {
    // Column 0 only: a nested or list-item `name:` belongs to some other object.
    if (!line.startsWith(`${key}:`)) continue
    let value = line.slice(key.length + 1).trim()
    if (value.length >= 2 && ((value.startsWith('"') && value.endsWith('"')) || (value.startsWith("'") && value.endsWith("'")))) {
      value = value.slice(1, -1)
    }
    return value === '' ? undefined : value
  }
  return undefined
}

async function declaredValue(byPath: Map<string, File>, path: string, key: string): Promise<string | undefined> {
  const file = byPath.get(path)
  if (file === undefined) return undefined
  let text: string
  try {
    text = await file.text()
  } catch {
    // A file the browser cannot hand over must not take the whole preview down with it.
    return undefined
  }
  return topLevelValue(text, key)
}

async function createdFor(
  dir: Extract<PreviewNode, { kind: 'dir' }>,
  byPath: Map<string, File>,
): Promise<PreviewCreated> {
  if (dir.annotation === 'multi-agent-spec') {
    const declared = await declaredValue(byPath, childPath(dir.path, 'agents.yml'), 'process')
    const members = await Promise.all(
      memberDirs(dir).map(async (member) => {
        const name = await declaredValue(byPath, childPath(member.path, 'manifest.yml'), 'name')
        return { name: name ?? member.name, steps: stepCount(member), hasSkills: hasSkills(member) }
      }),
    )
    return { kind: 'multi-agent-spec', path: dir.path, name: declared ?? dir.name, members }
  }
  const name = await declaredValue(byPath, childPath(dir.path, 'manifest.yml'), 'name')
  return { kind: 'agent', path: dir.path, name: name ?? dir.name, steps: stepCount(dir), hasSkills: hasSkills(dir) }
}

async function collectCreated(node: PreviewNode, byPath: Map<string, File>, out: PreviewCreated[]): Promise<void> {
  if (node.kind !== 'dir') return
  if (node.annotation !== undefined) out.push(await createdFor(node, byPath))
  for (const child of node.children) await collectCreated(child, byPath, out)
}

export async function buildImportPreview(files: File[]): Promise<ImportPreview> {
  const prefix = folderPrefix(files)
  const root: MutableDir = {
    kind: 'dir',
    name: prefix === '' ? '.' : prefix,
    path: '',
    dirs: new Map(),
    files: new Map(),
  }
  const byPath = new Map<string, File>()
  for (const file of files) {
    const rel = relativePath(file)
    const stored = prefix !== '' && rel.startsWith(`${prefix}/`) ? rel.slice(prefix.length + 1) : rel
    byPath.set(stored, file)
    insert(root, stored)
  }
  annotate(root, new Set())
  const tree = finalize(root)
  const created: PreviewCreated[] = []
  await collectCreated(tree, byPath, created)
  return {
    ...tally(tree),
    created,
    totalAgents: created.reduce((sum, item) => sum + (item.kind === 'multi-agent-spec' ? item.members.length : 1), 0),
    root: tree,
  }
}
