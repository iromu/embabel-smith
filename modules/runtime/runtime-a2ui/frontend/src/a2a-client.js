// The surface's A2A leg, hand-rolled: every run is one JSON-RPC 2.0 call to POST /a2a,
// method message/stream, and the answer arrives as SSE events — progress Messages while the
// run is in flight, then the Task and its terminal TaskStatusUpdateEvent. The A2UI payloads
// ride the extension's DataParts: the message list under "a2uiMessages" with the DataPart
// metadata "application/a2ui+json". A dispatched action is a new run: its message carries
// the action as an A2UI DataPart instead of text.
export const A2UI_MIME_TYPE = 'application/a2ui+json'

// The one draft surface a stream types the reply into, and the component that carries it.
export const DRAFT_SURFACE_ID = 'smith-draft'
const DRAFT_COMPONENT_ID = 'draftText'

/**
 * The message metadata the backend's scoping rule reads: renderer capabilities for the
 * extension's protocol version, keyed "1.0".
 */
export function buildMessage({ text, goal, action, capabilities }) {
  const parts = []
  if (text) {
    parts.push({ kind: 'text', text })
  }
  if (action) {
    parts.push({
      kind: 'data',
      data: { a2uiMessages: [{ version: '1.0', action: { name: action.name, context: action.context ?? {} } }] },
      metadata: { mimeType: A2UI_MIME_TYPE },
    })
  }
  const message = {
    kind: 'message',
    role: 'user',
    parts,
    messageId: crypto.randomUUID(),
    metadata: { a2uiRendererCapabilities: capabilities },
  }
  const params = { message }
  if (goal) {
    params.metadata = { goal }
  }
  return { jsonrpc: '2.0', id: crypto.randomUUID(), method: 'message/stream', params }
}

/**
 * One classified SSE event: a progress line, a batch of draft A2UI messages, the run's
 * Task, its terminal status update, or the stream's error.
 */
export function classifyResult(result) {
  if (!result || typeof result !== 'object') {
    return []
  }
  const kind = result.kind
  if (kind === 'message') {
    const events = []
    for (const part of result.parts ?? []) {
      if (part.kind === 'text' && typeof part.text === 'string' && part.text) {
        events.push({ kind: 'progress', text: part.text })
      }
      else if (part.kind === 'data' && part.metadata?.mimeType === A2UI_MIME_TYPE) {
        const messages = part.data?.a2uiMessages
        if (Array.isArray(messages)) {
          events.push({ kind: 'draft', messages })
        }
      }
    }
    return events
  }
  if (kind === 'task') {
    return [{ kind: 'task', task: result }]
  }
  if (kind === 'status-update') {
    return [{ kind: 'statusUpdate', task: result }]
  }
  return []
}

/** The draft's text so far: the updateComponents entry that types the reply. */
export function draftTextOf(messages) {
  for (const message of messages ?? []) {
    for (const component of message.updateComponents?.components ?? []) {
      if (component.id === DRAFT_COMPONENT_ID && typeof component.text === 'string') {
        return component.text
      }
    }
  }
  return ''
}

// The run's answer: the surface artifact's A2UI messages, or the text artifact's reply.
// A failed run carries no artifact — the error rides the task's status.
function answerOf(task) {
  const outcome = { taskId: task.id ?? null, state: task.status?.state ?? null, error: null, text: null, a2uiMessages: null }
  if (outcome.state === 'failed') {
    const message = task.status?.message
    outcome.error = (message?.parts ?? [])
      .filter((part) => part.kind === 'text')
      .map((part) => part.text)
      .join('\n') || 'The run failed.'
    return outcome
  }
  for (const artifact of task.artifacts ?? []) {
    for (const part of artifact.parts ?? []) {
      if (part.kind === 'data' && part.metadata?.mimeType === A2UI_MIME_TYPE) {
        if (Array.isArray(part.data?.a2uiMessages)) {
          outcome.a2uiMessages = part.data.a2uiMessages
        }
      }
      else if (part.kind === 'text' && typeof part.text === 'string') {
        outcome.text = part.text
      }
    }
  }
  return outcome
}

/**
 * One streamed run: POST the message, read the SSE body, and hand each classified event
 * to onEvent. Resolves with the terminal Task's outcome; a JSON-RPC error resolves as
 * that error, never a rejection, so the shell has one failure path.
 */
export async function streamRun({ text, goal, action, capabilities, onEvent = () => {}, fetchImpl = globalThis.fetch }) {
  const response = await fetchImpl('/a2a', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
    body: JSON.stringify(buildMessage({ text, goal, action, capabilities })),
  })
  if (!response.ok) {
    return { taskId: null, state: null, error: `The endpoint answered ${response.status}.`, text: null, a2uiMessages: null }
  }
  let outcome = { taskId: null, state: null, error: null, text: null, a2uiMessages: null }
  let pending = ''
  const decoder = new TextDecoder()
  const reader = response.body.getReader()
  for (;;) {
    const { done, value } = await reader.read()
    if (done) {
      break
    }
    pending += decoder.decode(value, { stream: true })
    let boundary
    while ((boundary = pending.indexOf('\n')) !== -1) {
      const line = pending.slice(0, boundary).replace(/\r$/, '')
      pending = pending.slice(boundary + 1)
      if (!line.startsWith('data:')) {
        continue
      }
      const payload = line.slice('data:'.length).trim()
      if (!payload || payload === '[DONE]') {
        continue
      }
      const envelope = JSON.parse(payload)
      if (envelope.error) {
        outcome = { ...outcome, error: envelope.error.message ?? 'The stream reported an error.' }
        continue
      }
      for (const event of classifyResult(envelope.result)) {
        onEvent(event)
        if (event.kind === 'task') {
          outcome = answerOf(event.task)
        }
      }
    }
  }
  return outcome
}
