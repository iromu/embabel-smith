/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * The guard the window-level shortcuts share: a letter typed into a field is text, not a command.
 */

/**
 * True when the key arrived on something the user is typing into. `closest` rather than
 * `isContentEditable` because an editing host is inherited by its children, and jsdom does not
 * implement the property — the selector answers in both.
 */
export function isTypingTarget(target: EventTarget | null): boolean {
  const el = target as Element | null
  if (!el || typeof el.closest !== 'function') return false
  return el.closest('input, textarea, [contenteditable=""], [contenteditable="true"]') !== null
}
