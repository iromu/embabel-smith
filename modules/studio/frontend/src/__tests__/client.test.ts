import { afterEach, describe, expect, it, vi } from 'vitest'

import * as api from '../api/client'
import type { ComposeAgentSpec } from '../compose/model'

interface Call {
  url: string
  init?: RequestInit
}

/** Stub the global `fetch` to return `body`, recording each call for inspection. */
function stubFetch(body: unknown, ok = true, status = 200) {
  const calls: Call[] = []
  const mock = vi.fn(async (url: string, init?: RequestInit) => {
    calls.push({ url, init })
    return { ok, status, json: async () => body } as unknown as Response
  })
  vi.stubGlobal('fetch', mock)
  return { calls, mock }
}

function bodyOf(call: Call): Record<string, unknown> {
  return JSON.parse(String(call.init?.body)) as Record<string, unknown>
}

/** A fetch stub whose response is a server-sent stream of the given frames. */
function stubStream(frames: string[]) {
  const calls: Call[] = []
  const encoder = new TextEncoder()
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      for (const frame of frames) {
        controller.enqueue(encoder.encode(frame))
      }
      controller.close()
    },
  })
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, init })
      return { ok: true, status: 200, body } as unknown as Response
    }),
  )
  return { calls }
}

const BUILT = {
  status: 'BUILT',
  stage: 'done',
  specName: 'new-spec',
  score: 0.8,
  issues: [],
  scan: null,
  lifecycle: null,
  published: null,
  lift: null,
  withPassRate: null,
  withoutPassRate: null,
  errorCode: null,
  error: null,
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('api/client — the single fetch site', () => {
  it('listSources GETs /api/sources and parses the source list', async () => {
    const { calls } = stubFetch([{ uri: 'folder:/specs', kind: 'folder' }])
    const sources = await api.listSources()
    expect(calls).toHaveLength(1)
    expect(calls[0].url).toBe('/api/sources')
    expect(calls[0].init?.method).toBeUndefined()
    expect(sources[0].uri).toBe('folder:/specs')
    expect(sources[0].kind).toBe('folder')
  })

  it('listSpecs GETs /api/specs with the source encoded in the query', async () => {
    const { calls } = stubFetch([
      {
        name: 'alpha',
        contentHash: 'h',
        lifecycleState: 'ACTIVE',
        baselinePassRate: 0.9,
        drift: false,
        updatedAt: '2026-01-01T00:00:00Z',
      },
    ])
    const specs = await api.listSpecs('git:https://x/repo.git')
    expect(calls[0].url).toBe(`/api/specs?source=${encodeURIComponent('git:https://x/repo.git')}`)
    expect(specs[0].name).toBe('alpha')
    expect(specs[0].lifecycleState).toBe('ACTIVE')
  })

  it('run POSTs the request and parses the endpoint-gated response', async () => {
    const { calls } = stubFetch({
      success: false,
      output: null,
      error: 'No model endpoint configured',
      errorCode: 'MODEL_NOT_CONFIGURED',
      runId: null,
    })
    const res = await api.run({ source: 'folder:/s', goal: 'g', input: 'hi', trustTier: 'STANDARD' })
    expect(calls[0].url).toBe('/api/run')
    expect(calls[0].init?.method).toBe('POST')
    expect(calls[0].init?.headers).toEqual({ 'Content-Type': 'application/json' })
    expect(bodyOf(calls[0])).toEqual({
      source: 'folder:/s',
      goal: 'g',
      input: 'hi',
      trustTier: 'STANDARD',
    })
    expect(res.errorCode).toBe('MODEL_NOT_CONFIGURED')
  })

  it('build POSTs the description and output source and parses the report', async () => {
    const { calls } = stubFetch({
      status: 'BUILT',
      stage: 'publish',
      specName: 'new-spec',
      score: 0.8,
      issues: [],
      scan: null,
      lifecycle: null,
      published: null,
      errorCode: null,
      error: null,
    })
    const res = await api.build({ description: 'a spec', outputSource: 'folder:/out' })
    expect(calls[0].url).toBe('/api/build')
    expect(bodyOf(calls[0])).toEqual({ description: 'a spec', outputSource: 'folder:/out' })
    expect(res.status).toBe('BUILT')
    expect(res.specName).toBe('new-spec')
  })

  it('buildStream dispatches the deltas, the progress frames and the answer', async () => {
    const { calls } = stubStream([
      `data:{"type":"stage","stage":"compile","state":"started","elapsedMillis":0}\n\n`,
      `data:{"type":"delta","text":"Hel"}\n\n`,
      `data:{"type":"event","kind":"draft","message":"draft 'new-spec'"}\n\n`,
      `data:{"type":"stage","stage":"compile","state":"done","elapsedMillis":4200}\n\n`,
      `data:{"type":"delta","text":"lo"}\n\n`,
      `data:{"type":"done","response":${JSON.stringify(BUILT)}}\n\n`,
    ])
    const deltas: string[] = []
    const stages: Array<[string, string, number]> = []
    const events: Array<[string, string]> = []
    const res = await api.buildStream({ description: 'a spec' }, {
      onDelta: (text) => deltas.push(text),
      onStage: (stage, state, elapsedMillis) => stages.push([stage, state, elapsedMillis]),
      onEvent: (kind, message) => events.push([kind, message]),
    })
    expect(calls[0].url).toBe('/api/build/stream')
    expect(calls[0].init?.method).toBe('POST')
    expect(bodyOf(calls[0])).toEqual({ description: 'a spec' })
    expect(deltas).toEqual(['Hel', 'lo'])
    expect(stages).toEqual([
      ['compile', 'started', 0],
      ['compile', 'done', 4200],
    ])
    expect(events).toEqual([['draft', "draft 'new-spec'"]])
    expect(res.status).toBe('BUILT')
    expect(res.specName).toBe('new-spec')
  })

  it('buildStream throws the stream\'s own error frame', async () => {
    stubStream([`data:{"type":"error","message":"the stream broke"}\n\n`])
    await expect(api.buildStream({ description: 'a spec' }, {})).rejects.toThrow('the stream broke')
  })

  it('buildStream fails when the stream ends without an answer', async () => {
    stubStream([`data:{"type":"delta","text":"Hel"}\n\n`])
    await expect(api.buildStream({ description: 'a spec' }, {})).rejects.toThrow(
      'the build stream ended without an answer',
    )
  })

  it('buildStream carries the signal to fetch and an abort mid-stream rejects the call', async () => {
    const calls: Call[] = []
    const controller = new AbortController()
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init?: RequestInit) => {
        calls.push({ url, init })
        // The stub wires abort to the stream the way the real fetch does: the pending
        // read rejects with the abort reason and the reader loop exits with it.
        const body = new ReadableStream<Uint8Array>({
          start(stream) {
            init?.signal?.addEventListener('abort', () =>
              stream.error(init.signal?.reason ?? new Error('aborted')),
            )
          },
        })
        return { ok: true, status: 200, body } as unknown as Response
      }),
    )

    const pending = api.buildStream({ description: 'a spec' }, {}, controller.signal)
    expect(calls[0].init?.signal).toBe(controller.signal)

    controller.abort()
    await expect(pending).rejects.toThrow()
  })

  it('evaluate POSTs source + spec and parses the eval response', async () => {
    const { calls } = stubFetch({
      error: null,
      errorCode: null,
      spec: 'alpha',
      score: 0.75,
      refinementCount: 1,
      failingTasks: ['t1'],
      passed: false,
      revisedPrompt: 'improved',
    })
    const res = await api.evaluate({ source: 'folder:/s', spec: 'alpha' })
    expect(calls[0].url).toBe('/api/eval')
    expect(bodyOf(calls[0])).toEqual({ source: 'folder:/s', spec: 'alpha' })
    expect(res.score).toBe(0.75)
    expect(res.failingTasks).toEqual(['t1'])
  })

  it('scan POSTs source + spec and parses the verdict + findings', async () => {
    const { calls } = stubFetch({
      error: null,
      scan: {
        specName: 'shell-runner',
        verdict: 'REVIEW',
        recommendedTier: 'HIGH',
        summary: 'one finding',
        findings: [{ severity: 'HIGH', category: 'HIGH_PRIVILEGE_TOOL', message: 'm', evidence: 'e' }],
      },
    })
    const res = await api.scan({ source: 'folder:/s', spec: 'shell-runner' })
    expect(calls[0].url).toBe('/api/security')
    expect(bodyOf(calls[0])).toEqual({ source: 'folder:/s', spec: 'shell-runner' })
    expect(res.scan?.verdict).toBe('REVIEW')
    expect(res.scan?.findings[0].category).toBe('HIGH_PRIVILEGE_TOOL')
  })

  it('checkTrust POSTs source + spec + tier and parses the allowlist result', async () => {
    const { calls } = stubFetch({
      error: null,
      specName: 'shell-runner',
      tier: 'STANDARD',
      allowed: false,
      disallowedGroups: ['shell'],
      declaredToolGroups: ['shell', 'files'],
    })
    const res = await api.checkTrust({ source: 'folder:/s', spec: 'shell-runner', tier: 'STANDARD' })
    expect(calls[0].url).toBe('/api/trust')
    expect(bodyOf(calls[0])).toEqual({ source: 'folder:/s', spec: 'shell-runner', tier: 'STANDARD' })
    expect(res.allowed).toBe(false)
    expect(res.disallowedGroups).toEqual(['shell'])
  })

  it('traces GETs /api/traces with spec + limit and parses the window', async () => {
    const { calls } = stubFetch([
      {
        runId: 'r1',
        timestamp: '2026-01-01T00:00:00Z',
        sourceUri: null,
        sourceRef: null,
        resolvedAt: null,
        spec: 'alpha',
        goal: 'g',
        input: null,
        planner: null,
        trustTier: null,
        model: null,
        steps: [],
        success: true,
        error: null,
        outputExcerpt: null,
      },
    ])
    const res = await api.traces('alpha', 50)
    expect(calls[0].url).toBe(`/api/traces?spec=${encodeURIComponent('alpha')}&limit=50`)
    expect(res[0].runId).toBe('r1')
  })

  it('listCandidates GETs /api/improve/candidates and parses the list', async () => {
    const { calls } = stubFetch([
      {
        id: 'c1',
        spec: 'alpha',
        score: 0.9,
        baseline: 0.7,
        diffSummary: 'tightened prompt',
        scan: null,
        evidence: [],
        proposedState: 'ACTIVE',
      },
    ])
    const res = await api.listCandidates()
    expect(calls[0].url).toBe('/api/improve/candidates')
    expect(res[0].id).toBe('c1')
  })

  it('approveCandidate and rejectCandidate POST to the candidate endpoints', async () => {
    const { calls } = stubFetch({ ok: true, location: 'folder:/out', error: null })
    await api.approveCandidate('c 1')
    await api.rejectCandidate('c 1')
    expect(calls[0].url).toBe('/api/improve/candidates/c%201/approve')
    expect(calls[1].url).toBe('/api/improve/candidates/c%201/reject')
    expect(calls[0].init?.method).toBe('POST')
  })

  it('loop control endpoints hit the /api/loop surface', async () => {
    const { calls } = stubFetch({ ran: true, candidates: 1, publishedSpecs: [], queuedSpecs: ['a'], autoPublish: false, errorCode: null, error: null })
    await api.triggerLoop()
    await api.startLoop()
    await api.stopLoop()
    await api.loopStatus()
    await api.getAutoPublish()
    await api.setAutoPublish({ autoPublish: true })
    expect(calls[0].url).toBe('/api/loop/trigger')
    expect(calls[1].url).toBe('/api/loop/start')
    expect(calls[2].url).toBe('/api/loop/stop')
    expect(calls[3].url).toBe('/api/loop/status')
    expect(calls[4].url).toBe('/api/loop/auto-publish')
    expect(calls[5].url).toBe('/api/loop/auto-publish')
    expect(calls[5].init?.method).toBe('PUT')
    expect(bodyOf(calls[5])).toEqual({ autoPublish: true })
  })

  it('extract POSTs the docs source and parses the endpoint-gated description', async () => {
    const { calls } = stubFetch({ description: '# Business Overview', error: null, errorCode: null })
    const res = await api.extract({ path: '/docs' })
    expect(calls[0].url).toBe('/api/extract')
    expect(calls[0].init?.method).toBe('POST')
    expect(bodyOf(calls[0])).toEqual({ path: '/docs' })
    expect(res.description).toBe('# Business Overview')
    expect(res.errorCode).toBeNull()
  })

  it('extract surfaces the MODEL_NOT_CONFIGURED error', async () => {
    stubFetch({ description: null, error: 'No endpoint', errorCode: 'MODEL_NOT_CONFIGURED' })
    const res = await api.extract({ url: 'https://x/repo' })
    expect(res.errorCode).toBe('MODEL_NOT_CONFIGURED')
  })

  it('listStoredAgentSpecs GETs /api/store/agent-specs and parses the list', async () => {
    const { calls } = stubFetch([
      { name: 'alpha', goal: 'alpha_goal', steps: 3, savedAt: '2026-01-01T00:00:00Z' },
    ])
    const specs = await api.listStoredAgentSpecs()
    expect(calls[0].url).toBe('/api/store/agent-specs')
    expect(specs[0].name).toBe('alpha')
    expect(specs[0].steps).toBe(3)
  })

  it('listStoredSpecs GETs /api/store/specs and parses the unified list', async () => {
    const { calls } = stubFetch([
      { name: 'alpha', kind: 'spec', goal: 'alpha_goal', steps: 3, agents: 1, skills: 2, savedAt: '2026-01-01T00:00:00Z' },
      { name: 'loan-intake', kind: 'multi-agent-spec', goal: 'decision', steps: 5, agents: 3, skills: 1, savedAt: '2026-01-02T00:00:00Z' },
    ])
    const specs = await api.listStoredSpecs()
    expect(calls[0].url).toBe('/api/store/specs')
    expect(specs[0].kind).toBe('spec')
    expect(specs[0].agents).toBe(1)
    expect(specs[1].kind).toBe('multi-agent-spec')
    expect(specs[1].agents).toBe(3)
  })

  it('loadStoredAgentSpec GETs /api/store/agent-specs/{name} with the name encoded', async () => {
    const { calls } = stubFetch({ spec: { manifest: { name: 'a b', version: '1.0.0' } }, error: null })
    const res = await api.loadStoredAgentSpec('a b')
    expect(calls[0].url).toBe(`/api/store/agent-specs/${encodeURIComponent('a b')}`)
    expect(res.error).toBeNull()
  })

  it('saveAgentSpec POSTs the spec and parses the save result', async () => {
    const { calls } = stubFetch({ ok: true, name: 'alpha', error: null })
    const spec: ComposeAgentSpec = {
      manifest: { name: 'alpha', version: '1.0.0' },
      goal: { stepType: 'goal', name: 'alpha', description: 'd', outputTypeName: 'Final', export: true },
      steps: [],
      types: [],
    }
    const res = await api.saveAgentSpec({ spec })
    expect(calls[0].url).toBe('/api/store/agent-specs')
    expect(calls[0].init?.method).toBe('POST')
    expect(bodyOf(calls[0])).toEqual({ spec })
    expect(res.ok).toBe(true)
    expect(res.name).toBe('alpha')
  })

  it('listDiscoveries GETs /api/store/discoveries and parses the history', async () => {
    const { calls } = stubFetch([
      { timestamp: '2026-01-01T00:00:00Z', sourceType: 'folder', location: '/docs', docCount: 2 },
    ])
    const history = await api.listDiscoveries()
    expect(calls[0].url).toBe('/api/store/discoveries')
    expect(history[0].location).toBe('/docs')
    expect(history[0].docCount).toBe(2)
  })

  it('getStorageSettings GETs /api/storage-settings and parses the settings', async () => {
    const { calls } = stubFetch({
      specDb: { url: 'jdbc:postgresql://localhost:5432/embabel_smith', user: 'embabel_smith', password: 'embabel_smith' },
      trace: { type: 'postgres-same', url: null, user: null, password: null },
    })
    const settings = await api.getStorageSettings()
    expect(calls[0].url).toBe('/api/storage-settings')
    expect(settings.specDb.url).toBe('jdbc:postgresql://localhost:5432/embabel_smith')
    expect(settings.trace.type).toBe('postgres-same')
  })

  it('saveStorageSettings PUTs the form and parses the save result', async () => {
    const { calls } = stubFetch({ ok: true, settings: null, error: null })
    const res = await api.saveStorageSettings({
      url: 'jdbc:postgresql://localhost:5432/embabel_smith',
      user: 'embabel_smith',
      password: 'embabel_smith',
      traceType: 'postgres-same',
    })
    expect(calls[0].url).toBe('/api/storage-settings')
    expect(calls[0].init?.method).toBe('PUT')
    expect(bodyOf(calls[0])).toEqual({
      url: 'jdbc:postgresql://localhost:5432/embabel_smith',
      user: 'embabel_smith',
      password: 'embabel_smith',
      traceType: 'postgres-same',
    })
    expect(res.ok).toBe(true)
  })

  it('getCostSettings GETs /api/cost-settings and parses the price map', async () => {
    const { calls } = stubFetch({ prices: { 'gpt-4.1': 0.012 } })
    const settings = await api.getCostSettings()
    expect(calls[0].url).toBe('/api/cost-settings')
    expect(calls[0].init?.method).toBeUndefined()
    expect(settings.prices['gpt-4.1']).toBe(0.012)
  })

  it('getCostSettings reads an unconfigured backend as an empty map, which is not the same as free', async () => {
    stubFetch({ prices: {} })
    expect(await api.getCostSettings()).toEqual({ prices: {} })
  })

  it('saveCostSettings PUTs the whole price map and parses the stored one back', async () => {
    const { calls } = stubFetch({ ok: true, settings: { prices: { 'gpt-4.1': 0.01 } }, error: null })
    const res = await api.saveCostSettings({ prices: { 'gpt-4.1': 0.01 } })
    expect(calls[0].url).toBe('/api/cost-settings')
    expect(calls[0].init?.method).toBe('PUT')
    expect(bodyOf(calls[0])).toEqual({ prices: { 'gpt-4.1': 0.01 } })
    expect(res.ok).toBe(true)
    // The stored map comes back nested under settings, the way the storage-settings response carries
    // it — which is why a caller reads the map from there rather than assuming its own request won.
    expect(res.settings?.prices['gpt-4.1']).toBe(0.01)
  })

  it('importAgentSpec POSTs the path to /api/store/agent-specs/import', async () => {
    const { calls } = stubFetch({ ok: true, name: 'alpha', error: null })
    const res = await api.importAgentSpec({ path: '/specs/alpha' })
    expect(calls[0].url).toBe('/api/store/agent-specs/import')
    expect(calls[0].init?.method).toBe('POST')
    expect(bodyOf(calls[0])).toEqual({ path: '/specs/alpha' })
    expect(res.name).toBe('alpha')
  })

  it('getSkillFiles GETs /api/store/agent-specs/{name}/skill-files with the name encoded', async () => {
    const { calls } = stubFetch({
      ok: true,
      files: [{ path: 'skills/repo-map/SKILL.md', content: '# Map' }],
      error: null,
    })
    const res = await api.getSkillFiles('a b')
    expect(calls[0].url).toBe(`/api/store/agent-specs/${encodeURIComponent('a b')}/skill-files`)
    expect(calls[0].init?.method).toBeUndefined()
    expect(res.ok).toBe(true)
    expect(res.files[0].path).toBe('skills/repo-map/SKILL.md')
    expect(res.files[0].content).toBe('# Map')
  })

  it('getSkillFiles reads a spec with no captured files as an empty list, not a failure', async () => {
    stubFetch({ ok: true, files: [], error: null })
    const res = await api.getSkillFiles('alpha')
    expect(res.ok).toBe(true)
    expect(res.files).toEqual([])
    expect(res.error).toBeNull()
  })

  it('saveSkillFile PUTs the path and content and parses the save result', async () => {
    const { calls } = stubFetch({ ok: true, error: null })
    const res = await api.saveSkillFile('alpha', 'skills/repo-map/SKILL.md', '# Edited')
    expect(calls[0].url).toBe(`/api/store/agent-specs/${encodeURIComponent('alpha')}/skill-files`)
    expect(calls[0].init?.method).toBe('PUT')
    expect(bodyOf(calls[0])).toEqual({ path: 'skills/repo-map/SKILL.md', content: '# Edited' })
    expect(res.ok).toBe(true)
  })

  it('downloadAgentSpecZip GETs the download endpoint and returns the blob', async () => {
    const blob = new Blob(['zip-bytes'], { type: 'application/zip' })
    const calls: Call[] = []
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        calls.push({ url })
        return { ok: true, status: 200, blob: async () => blob } as unknown as Response
      }),
    )
    const got = await api.downloadAgentSpecZip('a b')
    expect(calls[0].url).toBe(`/api/store/agent-specs/${encodeURIComponent('a b')}/download`)
    expect(got).toBe(blob)
  })

  it('downloadAgentSpecZip surfaces the backend error on a non-2xx', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: false,
        status: 500,
        json: async () => ({ error: 'No spec named x is stored.' }),
      }) as unknown as Response),
    )
    await expect(api.downloadAgentSpecZip('x')).rejects.toThrow('No spec named x is stored.')
  })

  it('throws when the endpoint returns a non-2xx status', async () => {
    stubFetch({}, false, 500)
    await expect(api.run({ source: 's', goal: 'g', input: 'i' })).rejects.toThrow(/status 500/)
  })

  it('listBridges GETs /api/remote/bridges and parses reachability plus the advertised actions', async () => {
    const { calls } = stubFetch({
      bridges: [
        {
          name: 'digest',
          baseUrl: 'http://127.0.0.1:18090',
          urlProbed: 'http://127.0.0.1:18090/api/v1/actions',
          reachable: false,
          reason: 'ConnectException',
          actions: [],
        },
      ],
      malformedBridges: ['http://localhost:18090'],
      mcpEndpoint: 'http://127.0.0.1:8081/mcp',
    })
    const res = await api.listBridges()
    expect(calls[0].url).toBe('/api/remote/bridges')
    expect(calls[0].init?.method).toBeUndefined()
    expect(res.bridges[0].reachable).toBe(false)
    expect(res.bridges[0].reason).toBe('ConnectException')
    expect(res.malformedBridges).toEqual(['http://localhost:18090'])
    expect(res.mcpEndpoint).toBe('http://127.0.0.1:8081/mcp')
  })

  it('executeRemote POSTs the bridge, action and input and parses the sidecar output', async () => {
    const { calls } = stubFetch({
      error: null,
      bridge: 'digest',
      action: 'remoteDigest',
      urlProbed: 'http://127.0.0.1:18090/api/v1/actions/execute',
      output: 'Digested on the sidecar: 2 words',
      reason: null,
      status: null,
      sidecarBody: null,
    })
    const res = await api.executeRemote({ bridge: 'digest', action: 'remoteDigest', input: 'two words' })
    expect(calls[0].url).toBe('/api/remote/execute')
    expect(calls[0].init?.method).toBe('POST')
    expect(bodyOf(calls[0])).toEqual({ bridge: 'digest', action: 'remoteDigest', input: 'two words' })
    expect(res.output).toBe('Digested on the sidecar: 2 words')
  })

  it('executeRemote carries a decline as the sidecar status and body, not an output', async () => {
    stubFetch({
      error: null,
      bridge: 'digest',
      action: 'nope',
      urlProbed: 'http://x/api/v1/actions/execute',
      output: null,
      reason: null,
      status: 400,
      sidecarBody: '{"error":"unknown action: nope"}',
    })
    const res = await api.executeRemote({ bridge: 'digest', action: 'nope', input: 'x' })
    expect(res.output).toBeNull()
    expect(res.status).toBe(400)
    expect(res.sidecarBody).toContain('unknown action')
  })

  it('listModels GETs /api/models and shapes the catalog', async () => {
    const { calls } = stubFetch({ models: ['gpt-4.1', 'claude-sonnet-4-6'], defaultModel: 'gpt-4.1' })
    const catalog = await api.listModels()
    expect(calls).toHaveLength(1)
    expect(calls[0].url).toBe('/api/models')
    expect(calls[0].init?.method).toBeUndefined()
    expect(catalog.models).toEqual(['gpt-4.1', 'claude-sonnet-4-6'])
    expect(catalog.defaultModel).toBe('gpt-4.1')
  })

  it('triggerLoop posts an empty body by default and the chosen model otherwise', async () => {
    const { calls } = stubFetch({
      ran: true,
      candidates: 0,
      publishedSpecs: [],
      queuedSpecs: [],
      autoPublish: false,
      errorCode: null,
      error: null,
    })
    await api.triggerLoop()
    await api.triggerLoop({ model: 'gpt-4.1' })
    expect(calls[0].url).toBe('/api/loop/trigger')
    expect(bodyOf(calls[0])).toEqual({})
    expect(bodyOf(calls[1])).toEqual({ model: 'gpt-4.1' })
  })
})

describe('api/client — the model-run timer', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  it('settles with the elapsed time and the call label when the request succeeds', async () => {
    stubFetch({ success: true, output: 'ok', error: null, errorCode: null, runId: 'r' })
    const res = await api.run({ source: 's', goal: 'g', input: 'i' })
    expect(res.success).toBe(true)
    expect(api.modelTimer.running.value).toBe(false)
    expect(api.modelTimer.label.value).toBe('Run')
    expect(api.modelTimer.lastFailed.value).toBe(false)
    expect(api.modelTimer.lastElapsedMs.value).toBeTypeOf('number')
  })

  it('settles as failed when fetch itself throws, so the display never sticks at running', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new TypeError('network down')
      }),
    )
    await expect(api.build({ description: 'd', outputSource: 'folder:/o' })).rejects.toThrow('network down')
    expect(api.modelTimer.running.value).toBe(false)
    expect(api.modelTimer.lastFailed.value).toBe(true)
    expect(api.modelTimer.label.value).toBe('Build')
    expect(api.modelTimer.lastElapsedMs.value).toBeTypeOf('number')
  })

  it('settles as failed on a non-2xx response', async () => {
    stubFetch({}, false, 500)
    await expect(api.evaluate({ source: 's', spec: 'alpha' })).rejects.toThrow(/status 500/)
    expect(api.modelTimer.running.value).toBe(false)
    expect(api.modelTimer.lastFailed.value).toBe(true)
    expect(api.modelTimer.label.value).toBe('Evaluate')
  })

  it('ticks while the request is in flight and leaves no interval running after it settles', async () => {
    vi.useFakeTimers()
    let rejectFetch!: (reason: Error) => void
    vi.stubGlobal(
      'fetch',
      vi.fn(
        () =>
          new Promise<Response>((_resolve, reject) => {
            rejectFetch = reject
          }),
      ),
    )

    const inFlight = api.run({ source: 's', goal: 'g', input: 'i' })
    // Attach the rejection handler before advancing timers so the throw stays handled.
    const settledExpectation = expect(inFlight).rejects.toThrow('boom')

    vi.advanceTimersByTime(250)
    expect(api.modelTimer.running.value).toBe(true)
    expect(api.modelTimer.elapsedMs.value).toBeGreaterThanOrEqual(200)

    rejectFetch(new Error('boom'))
    await settledExpectation

    const finalElapsed = api.modelTimer.elapsedMs.value
    vi.advanceTimersByTime(2000)
    expect(api.modelTimer.running.value).toBe(false)
    expect(api.modelTimer.elapsedMs.value).toBe(finalElapsed)
    expect(api.modelTimer.lastElapsedMs.value).toBe(finalElapsed)
  })

  /** A fetch stub that leaves every call in flight until its gate is opened. */
  function stubDeferredFetch() {
    const gates: Array<{ resolve: () => void; reject: (error: Error) => void }> = []
    vi.stubGlobal(
      'fetch',
      vi.fn(
        () =>
          new Promise<Response>((resolve, reject) => {
            gates.push({
              resolve: () => resolve({ ok: true, status: 200, json: async () => ({}) } as unknown as Response),
              reject,
            })
          }),
      ),
    )
    return gates
  }

  it('an earlier call settling while a newer one is in flight leaves the newer call\'s timer alive', async () => {
    vi.useFakeTimers()
    const gates = stubDeferredFetch()

    const first = api.run({ source: 's', goal: 'g', input: 'i' })
    const second = api.build({ description: 'd', outputSource: 'folder:/o' })

    vi.advanceTimersByTime(150)
    gates[0].resolve()
    await first

    // The widget still belongs to the in-flight Build call: running, and its counter
    // keeps ticking — the earlier call's settle must not have cleared the newer
    // call's interval or flipped the display off.
    expect(api.modelTimer.running.value).toBe(true)
    expect(api.modelTimer.label.value).toBe('Build')
    const elapsedAtSettle = api.modelTimer.elapsedMs.value
    vi.advanceTimersByTime(250)
    expect(api.modelTimer.elapsedMs.value).toBeGreaterThan(elapsedAtSettle)

    gates[1].resolve()
    await second
    expect(api.modelTimer.running.value).toBe(false)
    expect(api.modelTimer.lastFailed.value).toBe(false)
    expect(api.modelTimer.lastElapsedMs.value).toBeTypeOf('number')
  })

  it('an earlier call that fails still rejects its own caller while the widget keeps the newer call', async () => {
    vi.useFakeTimers()
    const gates = stubDeferredFetch()

    const first = api.run({ source: 's', goal: 'g', input: 'i' })
    const firstFailure = expect(first).rejects.toThrow('boom')
    const second = api.build({ description: 'd', outputSource: 'folder:/o' })

    gates[0].reject(new Error('boom'))
    await firstFailure

    expect(api.modelTimer.running.value).toBe(true)
    expect(api.modelTimer.label.value).toBe('Build')

    gates[1].resolve()
    await second
    // The settled record is the latest call's: the earlier failure does not leak into it.
    expect(api.modelTimer.running.value).toBe(false)
    expect(api.modelTimer.lastFailed.value).toBe(false)
  })
})
