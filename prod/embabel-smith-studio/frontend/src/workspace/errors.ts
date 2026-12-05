/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The one-line form of a thrown value, as the panes have always shown it: the message an Error
 * carries, the string of anything else. A catch site that renders a failure says it in the
 * thrown thing's own words rather than naming a class the user cannot act on.
 */
export function errorMessage(e: unknown): string {
  return e instanceof Error ? e.message : String(e)
}
