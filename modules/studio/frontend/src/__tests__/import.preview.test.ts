// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest'

import { buildImportPreview } from '../workspace/importPreview'
import type { PreviewNode } from '../workspace/importPreview'

function file(path: string, relative: string | null = path, content = 'x'): File {
  const f = new File([content], path.split('/').pop() as string, { type: 'text/yaml' })
  Object.defineProperty(f, 'webkitRelativePath', { value: relative ?? '', configurable: true })
  // jsdom's File has no text(); a browser's does, and the preview reads the spec files with it.
  Object.defineProperty(f, 'text', { value: async () => content, configurable: true })
  return f
}

function findNode(root: PreviewNode, path: string): PreviewNode | undefined {
  if (root.path === path) return root
  if (root.kind !== 'dir') return undefined
  for (const child of root.children) {
    const found = findNode(child, path)
    if (found !== undefined) return found
  }
  return undefined
}

function annotationAt(root: PreviewNode, path: string): string | undefined {
  const node = findNode(root, path)
  return node !== undefined && node.kind === 'dir' ? node.annotation : undefined
}

describe('the preview a picked folder gets before anything is stored', () => {
  it('counts a agents.yml folder as one multi-agent-spec and its manifest members as nothing', async () => {
    const preview = await buildImportPreview([
      file('shop/spec/agents.yml'),
      file('shop/spec/agents/till/manifest.yml'),
      file('shop/spec/agents/till/steps/take-payment.yml'),
      file('shop/spec/agents/refund/manifest.yml'),
    ])

    expect(preview.multiAgentSpecs).toBe(1)
    expect(preview.agents).toBe(0)
    expect(preview.files).toBe(4)
    expect(preview.root.name).toBe('shop')
    expect(annotationAt(preview.root, 'spec')).toBe('multi-agent-spec')
    // The members import with the spec, so they wear no agent badge of their own.
    expect(annotationAt(preview.root, 'spec/agents/till')).toBeUndefined()
    expect(annotationAt(preview.root, 'spec/agents/refund')).toBeUndefined()
  })

  it('treats the picked folder itself as the multi-agent-spec when it holds agents.yml', async () => {
    const preview = await buildImportPreview([file('direct/agents.yml'), file('direct/member/manifest.yml')])

    expect(preview.multiAgentSpecs).toBe(1)
    expect(preview.agents).toBe(0)
    expect(preview.root.name).toBe('direct')
    expect(annotationAt(preview.root, '')).toBe('multi-agent-spec')
    expect(annotationAt(preview.root, 'member')).toBeUndefined()
  })

  it('counts every manifest.yml folder as a single agent when no multi-agent-spec is present', async () => {
    const preview = await buildImportPreview([
      file('bundle/alpha/manifest.yml'),
      file('bundle/alpha/steps/one.yml'),
      file('bundle/beta/manifest.yml'),
      file('bundle/gamma/manifest.yml'),
    ])

    expect(preview.multiAgentSpecs).toBe(0)
    expect(preview.agents).toBe(3)
    expect(preview.files).toBe(4)
    expect(annotationAt(preview.root, 'alpha')).toBe('agent')
    expect(annotationAt(preview.root, 'gamma')).toBe('agent')
    expect(annotationAt(preview.root, 'beta')).toBe('agent')
  })

  it('counts both kinds in a mixed folder', async () => {
    const preview = await buildImportPreview([
      file('mix/spec/agents.yml'),
      file('mix/spec/member/manifest.yml'),
      file('mix/solo/manifest.yml'),
      file('mix/solo/steps/ask.yml'),
    ])

    expect(preview.multiAgentSpecs).toBe(1)
    expect(preview.agents).toBe(1)
    expect(preview.files).toBe(4)
    expect(annotationAt(preview.root, 'spec')).toBe('multi-agent-spec')
    expect(annotationAt(preview.root, 'spec/member')).toBeUndefined()
    expect(annotationAt(preview.root, 'solo')).toBe('agent')
  })

  it('does not count a manifest.yml folder nested under a multi-agent-spec as a single agent', async () => {
    const preview = await buildImportPreview([
      file('x/deep/spec/agents.yml'),
      file('x/deep/spec/nested/manifest.yml'),
      file('x/deep/spec/nested/deeper/manifest.yml'),
      file('x/deep/standalone/manifest.yml'),
    ])

    expect(preview.multiAgentSpecs).toBe(1)
    expect(preview.agents).toBe(1)
    expect(annotationAt(preview.root, 'deep/spec/nested')).toBeUndefined()
    expect(annotationAt(preview.root, 'deep/spec/nested/deeper')).toBeUndefined()
    expect(annotationAt(preview.root, 'deep/standalone')).toBe('agent')
  })

  it('treats a folder holding both specs as the multi-agent-spec alone', async () => {
    const preview = await buildImportPreview([file('y/both/agents.yml'), file('y/both/manifest.yml')])

    expect(preview.multiAgentSpecs).toBe(1)
    expect(preview.agents).toBe(0)
    expect(annotationAt(preview.root, 'both')).toBe('multi-agent-spec')
  })

  it('counts every file once, at any depth, with dirs listed before files', async () => {
    const preview = await buildImportPreview([
      file('z/agents.yml'),
      file('z/a.yml'),
      file('z/deep/b.yml'),
      file('z/deep/deeper/c.yml'),
    ])

    expect(preview.files).toBe(4)
    expect(preview.multiAgentSpecs).toBe(1)
    expect(preview.agents).toBe(0)
    const root = preview.root
    expect(root.kind === 'dir' ? root.children.map((c) => c.name) : []).toEqual(['deep', 'a.yml', 'agents.yml'])
  })

  it('roots the tree at the folder name, or at "." when the pick carries no prefix', async () => {
    const preview = await buildImportPreview([file('manifest.yml', '')])

    expect(preview.root.kind).toBe('dir')
    expect(preview.root.name).toBe('.')
    expect(preview.agents).toBe(1)
    expect(annotationAt(preview.root, '')).toBe('agent')
  })

  it('names each created object after its spec, and lists the agents a spec holds', async () => {
    const preview = await buildImportPreview([
      file('shop/spec/agents.yml', undefined, 'process: shop-spec\n'),
      file('shop/spec/till/manifest.yml', undefined, 'name: till-agent\n'),
      file('shop/spec/till/steps/take-payment.yml'),
      file('shop/spec/refund/manifest.yml', undefined, 'name: refund-agent\n'),
      file('shop/spec/refund/skills/refund-flow/SKILL.md'),
      file('shop/spec/notes/README.md'),
      file('shop/solo/manifest.yml', undefined, 'name: solo-agent\n'),
    ])

    // created follows the tree's alphabetical order: solo sorts before spec.
    expect(preview.created).toEqual([
      { kind: 'agent', path: 'solo', name: 'solo-agent', steps: 0, hasSkills: false },
      {
        kind: 'multi-agent-spec',
        path: 'spec',
        name: 'shop-spec',
        members: [
          { name: 'refund-agent', steps: 0, hasSkills: true },
          { name: 'till-agent', steps: 1, hasSkills: false },
        ],
      },
    ])
    expect(preview.totalAgents).toBe(3)
  })

  it('counts member agents when the picked folder itself is the multi-agent-spec', async () => {
    const preview = await buildImportPreview([
      file('direct/agents.yml'),
      file('direct/till/manifest.yml'),
      file('direct/refund/manifest.yml'),
    ])

    // No `process:` in the spec, so the spec wears the picked folder's own name.
    expect(preview.created).toEqual([
      {
        kind: 'multi-agent-spec',
        path: '',
        name: 'direct',
        members: [
          { name: 'refund', steps: 0, hasSkills: false },
          { name: 'till', steps: 0, hasSkills: false },
        ],
      },
    ])
    expect(preview.totalAgents).toBe(2)
  })

  it('reports the step count and the skills of each standalone agent', async () => {
    const preview = await buildImportPreview([
      file('bundle/alpha/manifest.yml', undefined, 'meta:\n  name: decoy\nname: "alpha-agent"\n'),
      file('bundle/alpha/steps/one.yml'),
      file('bundle/alpha/steps/two.yaml'),
      file('bundle/alpha/steps/notes.md'),
      file('bundle/alpha/skills/ask/SKILL.md'),
      file('bundle/beta/manifest.yml', undefined, 'version: 1.0.0\n'),
    ])

    // alpha: the nested `name:` belongs to another object, the quoted top-level one is alpha's;
    // .yml and .yaml both count as steps; the skills folder was picked. beta declares no name, so
    // the folder name stands in.
    expect(preview.created).toEqual([
      { kind: 'agent', path: 'alpha', name: 'alpha-agent', steps: 2, hasSkills: true },
      { kind: 'agent', path: 'beta', name: 'beta', steps: 0, hasSkills: false },
    ])
    expect(preview.totalAgents).toBe(2)
  })

  it('previews an empty pick as nothing to store', async () => {
    expect(await buildImportPreview([])).toEqual({
      multiAgentSpecs: 0,
      agents: 0,
      files: 0,
      created: [],
      totalAgents: 0,
      root: { kind: 'dir', name: '.', path: '', children: [] },
    })
  })
})
