/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import type { DashboardView, MetricsView, RunBoard, RunFlowView, RuntimeEntry } from './types'

async function getJson<T>(path: string): Promise<T> {
  const response = await fetch(path)
  if (!response.ok) {
    throw new Error(`${response.status} ${response.statusText} for ${path}`)
  }
  return (await response.json()) as T
}

export function listRuntimes(): Promise<RuntimeEntry[]> {
  return getJson<RuntimeEntry[]>('/api/admin/runtimes')
}

export function dashboard(): Promise<DashboardView> {
  return getJson<DashboardView>('/api/admin/dashboard')
}

export function metrics(): Promise<MetricsView> {
  return getJson<MetricsView>('/api/admin/metrics')
}

export function boardFor(identity: string): Promise<RunBoard> {
  return getJson<RunBoard>(`/api/admin/runtimes/${encodeURIComponent(identity)}/runs`)
}

export function flowFor(identity: string, runId: string): Promise<RunFlowView> {
  return getJson<RunFlowView>(
    `/api/admin/runtimes/${encodeURIComponent(identity)}/runs/${encodeURIComponent(runId)}/flow`,
  )
}
