/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import type { Run } from './model'

/**
 * How a value a run carries is printed. Both views that show a run — the shell's runs rail and the
 * simplified panel — format the same fields, so they format them the same way, from here.
 */

/** The clock time of a run, to the minute, in the browser's own locale. */
export function hhmm(at: Date): string {
  return at.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
}

/** A figure the run does not carry prints nothing, never `undefined` and never `NaN`. */
export function metric(value: number | undefined, format: (v: number) => string): string {
  return value === undefined || Number.isNaN(value) ? '' : format(value)
}

// Three decimals: a step costs thousandths of a dollar, so $0.01 would read as a cost rounded away.
export function moneyText(value: number): string {
  return `$${value.toFixed(3)}`
}

export function runMeta(r: Run, cost: (v: number) => string): string {
  return [
    `${(r.ms / 1000).toFixed(1)}s`,
    metric(r.tokens, (v) => `${v.toLocaleString()} tok`),
    metric(r.cost, cost),
    hhmm(r.at),
  ]
    .filter(Boolean)
    .join(' · ')
}
