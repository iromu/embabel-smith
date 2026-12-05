/**
 * The single `fetch` site for the unified builder (POC 22). Every pane goes through this module, so
 * the request shaping and response parsing live in one place that the tests can mock `fetch` against
 * once. Each exported method is one backend endpoint, typed by the DTOs in {@link ./types}.
 */

import type {
  CanvasRequest,
  CanvasResponse,
  ComposeRequest,
  ComposeResponse,
  CurateRequest,
  CurateResponse,
  EvalRequest,
  EvalResponse,
  RemoteRequest,
  RemoteResponse,
  RetrieveRequest,
  RetrieveResponse,
  RunRequest,
  RunResponse,
  CompileRequest,
  CompileResponse,
  ScaleResponse,
  SecurityRequest,
  SecurityResponse,
  SpecInfo,
  TrustRequest,
  TrustResponse,
} from './types'

/** A non-2xx response is a hard failure; the pane surfaces the thrown message. */
async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(path, init)
  if (!res.ok) {
    throw new Error(`${init?.method ?? 'GET'} ${path} failed with status ${res.status}`)
  }
  return (await res.json()) as T
}

function get<T>(path: string): Promise<T> {
  return request<T>(path)
}

function post<T>(path: string, body: unknown): Promise<T> {
  return request<T>(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
}

export const listSpecs = (): Promise<SpecInfo[]> => get<SpecInfo[]>('/api/specs')
export const validateCanvas = (req: CanvasRequest): Promise<CanvasResponse> =>
  post<CanvasResponse>('/api/canvas', req)
export const compose = (req: ComposeRequest): Promise<ComposeResponse> =>
  post<ComposeResponse>('/api/compose', req)

export const retrieve = (req: RetrieveRequest): Promise<RetrieveResponse> =>
  post<RetrieveResponse>('/api/retrieve', req)

export const scan = (req: SecurityRequest): Promise<SecurityResponse> =>
  post<SecurityResponse>('/api/security', req)

export const checkTrust = (req: TrustRequest): Promise<TrustResponse> =>
  post<TrustResponse>('/api/trust', req)

export const scale = (): Promise<ScaleResponse> => get<ScaleResponse>('/api/scale')

export const run = (req: RunRequest): Promise<RunResponse> => post<RunResponse>('/api/run', req)

export const compile = (req: CompileRequest): Promise<CompileResponse> =>
  post<CompileResponse>('/api/compile', req)

export const evaluate = (req: EvalRequest): Promise<EvalResponse> =>
  post<EvalResponse>('/api/eval', req)

export const curate = (req: CurateRequest): Promise<CurateResponse> =>
  post<CurateResponse>('/api/curate', req)

export const invokeRemote = (req: RemoteRequest): Promise<RemoteResponse> =>
  post<RemoteResponse>('/api/remote', req)

/**
 * True when a pane's error is the "no model endpoint configured" gating message (the endpoint-gated
 * panes render a dedicated, non-error state for it rather than a generic failure).
 */
export function isEndpointNotConfigured(message: string | null | undefined): boolean {
  return message?.includes('No resolvable model endpoint') ?? false
}
