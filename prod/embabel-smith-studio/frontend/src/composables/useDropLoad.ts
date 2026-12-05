/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The drop wiring for a flow canvas. A pane hands over what to do with a drop and gets back the two
 * listeners its canvas element needs: `dragover` has to be cancelled or the browser refuses the drop
 * and never fires `drop`, and `drop` converts the release point into graph coordinates so the pane
 * knows where on the surface the thing landed. Where proto's canvas does the same conversion inline,
 * this is the one place both production canvases share it.
 */

import { useVueFlow } from '@vue-flow/core'

/** The screen point of a drag event, in the flow coordinate space of the canvas it landed on. */
function dropPoint(event: DragEvent): { x: number; y: number } {
  const { screenToFlowCoordinate } = useVueFlow()
  return screenToFlowCoordinate({ x: event.clientX, y: event.clientY })
}

/**
 * The pair of handlers to bind to the canvas container: `@dragover.prevent="onDragOver"` and
 * `@drop="onDrop"`. The point is resolved before the callback runs, so a callback that ignores it —
 * a drop whose payload names a server path rather than a node to place — still sees a valid one.
 */
export function useDropLoad(onDropAt: (at: { x: number; y: number }, event: DragEvent) => void): {
  onDragOver: (event: DragEvent) => void
  onDrop: (event: DragEvent) => void
} {
  return {
    // Cancelling dragover is what tells the browser this element accepts the drop.
    onDragOver: (event: DragEvent) => {
      event.preventDefault()
    },
    onDrop: (event: DragEvent) => {
      event.preventDefault()
      onDropAt(dropPoint(event), event)
    },
  }
}
