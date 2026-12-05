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

/**
 * Money, one way for every site: `$` and three decimals. Three decimals because a step costs
 * thousandths of a dollar, and a run that reads `$0.01` is a run whose cost was rounded away.
 * This is the only money formatter the studio has — the shell's runs rail, the simplified panel's
 * meta line and its run bar all print through it, so the same cost cannot read two ways.
 */
export function moneyText(value: number): string {
  return `$${value.toFixed(3)}`
}

/**
 * The meta line under a run: elapsed, tokens, cost, clock time — each figure only when the run
 * carries it. Tokens stay absent on the runs the studio builds (no DTO reports them); cost is now
 * computed from the configured price per step, and an unpriced model leaves it absent as well. A
 * missing figure prints nothing rather than `undefined` or a `toFixed` call on nothing.
 *
 * The cost formatter is a parameter rather than a call to {@link moneyText} so the mapping stays
 * independent of how the frontend happens to render money today. Both call sites pass
 * {@link moneyText} — that is the unification, and the parameter is what is left of the design.
 */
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
