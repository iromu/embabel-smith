/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import { modelTimer } from '../api/client'
import type { ModelRunTimer } from '../api/client'

/** Elapsed milliseconds as `12.4s`, or `1m 02s` once past a minute. */
export function formatElapsed(ms: number): string {
  const seconds = ms / 1000
  if (seconds < 60) return `${seconds.toFixed(1)}s`
  const minutes = Math.floor(seconds / 60)
  const rest = Math.floor(seconds % 60)
  return `${minutes}m ${String(rest).padStart(2, '0')}s`
}

export function useModelRunTimer(): ModelRunTimer {
  return modelTimer
}
