// The A2A leg and the golden surfaces: the hand-rolled client's wire contract — the
// JSON-RPC envelope, the SSE event chain, the A2UI DataParts — proved against fake streams,
// and the emitter's golden output (the fixtures the backend's own tests assert) processed
// under the shipped catalog, one of them drawn through the official element.
import { readFileSync, readdirSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import '@a2ui/lit'
import { MessageProcessor } from '@a2ui/web_core'
import { A2UI_MIME_TYPE, DRAFT_SURFACE_ID, buildMessage, classifyResult, draftTextOf, streamRun } from '../src/a2a-client.js'
import { surfaceCatalog } from '../src/catalog.js'

// jsdom carries no constructable-stylesheet support; the renderer's elements inject their
// styles through it, so the sheet records nothing and the surface renders unstyled.
if (typeof CSSStyleSheet !== 'undefined' && !CSSStyleSheet.prototype.replaceSync) {
  CSSStyleSheet.prototype.replaceSync = function replaceSync() {}
}

// The emitter's golden fixtures, which a2ui-render's own tests assert — read, not copied.
// Vitest transforms import.meta.url through Vite's /@fs/ prefix, so paths resolve from the
// process's working directory — the frontend dir.
const GOLDEN_DIR = resolve(process.cwd(), '../../../a2ui/a2ui-render/src/test/resources/golden')

const BASIC_CATALOG_ID = 'https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json'
const CAPS = { '1.0': { supportedCatalogIds: [BASIC_CATALOG_ID] } }

function golden(name) {
  return JSON.parse(readFileSync(resolve(GOLDEN_DIR, `${name}.json`), 'utf8'))
}

const FORM = golden('form')

// The draft as the stream types it: the smith-draft surface, created once, then its one Text
// component re-typed with each tick — the shape A2uiA2ARequestHandler.sendProgress produces.
const DRAFT_MESSAGES = [
  { version: '1.0', createSurface: { surfaceId: DRAFT_SURFACE_ID, catalogId: BASIC_CATALOG_ID } },
  {
    version: '1.0',
    updateComponents: {
      surfaceId: DRAFT_SURFACE_ID,
      components: [{ id: 'draftText', component: 'Text', text: 'Quantum widgets are tiny energy sips' }],
    },
  },
]

function surfaceTask() {
  return {
    kind: 'task',
    id: 'run-1',
    status: { state: 'completed' },
    artifacts: [{ parts: [{ kind: 'data', data: { a2uiMessages: FORM }, metadata: { mimeType: A2UI_MIME_TYPE } }] }],
  }
}

// The SSE body as the endpoint sends it: one `data:` line per JSON-RPC response envelope —
// the event under `result`, or an error at the envelope level — and [DONE] at the end. The
// split option cuts the text at arbitrary boundaries, proving the reader buffers across
// chunks the way a real stream does.
function sseChunks(envelopes, { split = false } = {}) {
  const text = [...envelopes.map((envelope) => `data: ${JSON.stringify(envelope)}\n\n`), 'data: [DONE]\n\n'].join('')
  if (!split) {
    return [text]
  }
  const chunks = []
  for (let index = 0; index < text.length; index += 17) {
    chunks.push(text.slice(index, index + 17))
  }
  return chunks
}

// One successful response envelope: the event rides under `result`, as the ITs read them.
function envelope(result) {
  return { jsonrpc: '2.0', id: 'resp-1', result }
}

function readerOver(chunks) {
  const encoder = new TextEncoder()
  let index = 0
  return {
    getReader: () => ({
      read: async () =>
        index < chunks.length
          ? { done: false, value: encoder.encode(chunks[index++]) }
          : { done: true, value: undefined },
    }),
  }
}

afterEach(() => {
  document.body.innerHTML = ''
})

describe('buildMessage', () => {
  it('carries the text as a TextPart and the capabilities under the extension key', () => {
    const message = buildMessage({ text: 'Write a brief', capabilities: CAPS })
    expect(message.jsonrpc).toBe('2.0')
    expect(message.method).toBe('message/stream')
    expect(message.params.message).toMatchObject({ kind: 'message', role: 'user' })
    expect(message.params.message.parts).toEqual([{ kind: 'text', text: 'Write a brief' }])
    expect(message.params.message.metadata.a2uiRendererCapabilities).toEqual(CAPS)
    expect(message.params.metadata).toBeUndefined()
  })

  it('puts the goal at the request level, beside the message', () => {
    const message = buildMessage({ text: 'Write a brief', goal: 'write-explainer', capabilities: CAPS })
    expect(message.params.metadata).toEqual({ goal: 'write-explainer' })
    expect(message.params.message.metadata).not.toHaveProperty('goal')
  })

  it('carries an action as the A2UI DataPart the backend action rule reads', () => {
    const message = buildMessage({ action: { name: 'submit', context: { topic: 'quantum' } }, capabilities: CAPS })
    expect(message.params.message.parts).toEqual([
      {
        kind: 'data',
        data: { a2uiMessages: [{ version: '1.0', action: { name: 'submit', context: { topic: 'quantum' } } }] },
        metadata: { mimeType: A2UI_MIME_TYPE },
      },
    ])
  })
})

describe('classifyResult', () => {
  it('classifies a progress message text part', () => {
    expect(classifyResult({ kind: 'message', parts: [{ kind: 'text', text: 'Thinking' }] })).toEqual([
      { kind: 'progress', text: 'Thinking' },
    ])
  })

  it('classifies an A2UI DataPart as a draft batch', () => {
    const events = classifyResult({
      kind: 'message',
      parts: [{ kind: 'data', data: { a2uiMessages: DRAFT_MESSAGES }, metadata: { mimeType: A2UI_MIME_TYPE } }],
    })
    expect(events).toEqual([{ kind: 'draft', messages: DRAFT_MESSAGES }])
  })

  it('keeps both events of a message carrying a line and a draft', () => {
    const events = classifyResult({
      kind: 'message',
      parts: [
        { kind: 'text', text: 'Thinking' },
        { kind: 'data', data: { a2uiMessages: DRAFT_MESSAGES }, metadata: { mimeType: A2UI_MIME_TYPE } },
      ],
    })
    expect(events.map((event) => event.kind)).toEqual(['progress', 'draft'])
  })

  it('ignores a data part that is not the A2UI mime', () => {
    const events = classifyResult({
      kind: 'message',
      parts: [{ kind: 'data', data: { other: true }, metadata: { mimeType: 'application/json' } }],
    })
    expect(events).toEqual([])
  })

  it('passes the task and the terminal status update through', () => {
    const task = { kind: 'task', id: 'run-1' }
    expect(classifyResult(task)).toEqual([{ kind: 'task', task }])
    const update = { kind: 'status-update', taskId: 'run-1' }
    expect(classifyResult(update)).toEqual([{ kind: 'statusUpdate', task: update }])
  })

  it('reads anything else as no event', () => {
    expect(classifyResult(null)).toEqual([])
    expect(classifyResult({ kind: 'something-else' })).toEqual([])
  })
})

describe('draftTextOf', () => {
  it('reads the draft component text', () => {
    expect(draftTextOf(DRAFT_MESSAGES)).toBe('Quantum widgets are tiny energy sips')
  })

  it('is empty when no draft component has arrived', () => {
    expect(draftTextOf([])).toBe('')
    expect(draftTextOf(undefined)).toBe('')
    expect(draftTextOf([{ version: '1.0', updateComponents: { components: [{ id: 'other', text: 'x' }] } }])).toBe('')
  })
})

describe('streamRun', () => {
  it('posts one JSON-RPC message/stream call to /a2a', async () => {
    const calls = []
    const fetchImpl = async (url, init) => {
      calls.push([url, init])
      return { ok: true, body: readerOver([]) }
    }
    await streamRun({ text: 'hello', capabilities: CAPS, fetchImpl })
    expect(calls).toHaveLength(1)
    const [url, init] = calls[0]
    expect(url).toBe('/a2a')
    expect(init.method).toBe('POST')
    expect(init.headers['Content-Type']).toBe('application/json')
    expect(init.headers.Accept).toBe('text/event-stream')
    const body = JSON.parse(init.body)
    expect(body.jsonrpc).toBe('2.0')
    expect(body.method).toBe('message/stream')
    expect(body.params.message.parts).toEqual([{ kind: 'text', text: 'hello' }])
    expect(body.params.message.metadata.a2uiRendererCapabilities).toEqual(CAPS)
  })

  it('hands each classified event to onEvent, across chunk boundaries', async () => {
    const events = []
    const outcome = await streamRun({
      text: 'Write the brief',
      capabilities: CAPS,
      onEvent: (event) => events.push(event),
      fetchImpl: async () => ({
        ok: true,
        body: readerOver(
          sseChunks(
            [
              envelope({ kind: 'message', parts: [{ kind: 'text', text: 'Planning the run' }] }),
              envelope({
                kind: 'message',
                parts: [{ kind: 'data', data: { a2uiMessages: DRAFT_MESSAGES }, metadata: { mimeType: A2UI_MIME_TYPE } }],
              }),
              envelope(surfaceTask()),
            ],
            { split: true },
          ),
        ),
      }),
    })
    expect(events.map((event) => event.kind)).toEqual(['progress', 'draft', 'task'])
    expect(events[0].text).toBe('Planning the run')
    expect(events[1].messages).toEqual(DRAFT_MESSAGES)
    expect(outcome.taskId).toBe('run-1')
    expect(outcome.state).toBe('completed')
    expect(outcome.a2uiMessages).toEqual(FORM)
    expect(outcome.error).toBeNull()
  })

  it('records a JSON-RPC error on the outcome', async () => {
    const outcome = await streamRun({
      text: 'hello',
      capabilities: CAPS,
      fetchImpl: async () => ({
        ok: true,
        body: readerOver(sseChunks([{ jsonrpc: '2.0', id: 'resp-1', error: { code: -32603, message: 'the run broke' } }])),
      }),
    })
    expect(outcome.error).toBe('the run broke')
  })

  it('reads a failed task status message as the error', async () => {
    const outcome = await streamRun({
      text: 'hello',
      capabilities: CAPS,
      fetchImpl: async () => ({
        ok: true,
        body: readerOver(
          sseChunks([
            envelope({
              kind: 'task',
              id: 'run-9',
              status: { state: 'failed', message: { parts: [{ kind: 'text', text: 'The model refused.' }] } },
            }),
          ]),
        ),
      }),
    })
    expect(outcome.state).toBe('failed')
    expect(outcome.error).toBe('The model refused.')
  })

  it('resolves a text artifact as the reply', async () => {
    const outcome = await streamRun({
      text: 'hello',
      capabilities: CAPS,
      fetchImpl: async () => ({
        ok: true,
        body: readerOver(
          sseChunks([
            envelope({
              kind: 'task',
              id: 'run-8',
              status: { state: 'completed' },
              artifacts: [{ parts: [{ kind: 'text', text: 'Done.' }] }],
            }),
          ]),
        ),
      }),
    })
    expect(outcome.text).toBe('Done.')
    expect(outcome.a2uiMessages).toBeNull()
  })

  it('reports a non-OK endpoint answer', async () => {
    const outcome = await streamRun({ text: 'hello', capabilities: CAPS, fetchImpl: async () => ({ ok: false, status: 503 }) })
    expect(outcome.error).toContain('503')
  })
})

describe('the golden surfaces', () => {
  it('processes every golden fixture under the shipped catalog', () => {
    const files = readdirSync(GOLDEN_DIR).filter((file) => file.endsWith('.json'))
    expect(files.length).toBeGreaterThan(0)
    for (const file of files) {
      const operations = golden(file.replace(/\.json$/, ''))
      const processor = new MessageProcessor([surfaceCatalog])
      processor.processMessages(operations)
      const surfaceId = operations.find((operation) => operation.createSurface).createSurface.surfaceId
      const surface = processor.model.getSurface(surfaceId)
      expect(surface, file).toBeTruthy()
      expect(surface.componentsModel.get('root'), file).toBeTruthy()
    }
  })

  it('renders the form surface through the official element', async () => {
    const processor = new MessageProcessor([surfaceCatalog])
    processor.processMessages(FORM)
    const surfaceId = FORM.find((operation) => operation.createSurface).createSurface.surfaceId
    const el = document.createElement('a2ui-surface')
    el.surface = processor.model.getSurface(surfaceId)
    document.body.appendChild(el)
    await new Promise((done) => setTimeout(done, 150))
    expect(el.textContent).toContain('Topic')
    expect(el.textContent).toContain('Submit')
  })
})
