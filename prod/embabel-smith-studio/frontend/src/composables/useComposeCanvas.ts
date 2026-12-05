/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The canvas mechanics the two flow editors (ComposePane, ProcessWorkspace) shared as duplicated
 * function bodies. They were byte-identical except for the step-category ramp, which had drifted:
 * the compose pane emitted `var(--k-step-N)` and the process pane a bare index. global.css consumes
 * `--cat` directly (`background: var(--cat, ...)`), so only the var form resolves against the
 * --k-step-1..6 ramp it defines; the bare index made every consumer invalid at computed-value time
 * and the cards rendered colorless. This is the resolving variant.
 *
 * What stays in each pane is what is genuinely its own: the node-card templates, the drop handling,
 * the Escape semantics (the panes close different things), and the panel lists (different keys).
 */

import { computed, onMounted, onUnmounted, ref, type Ref } from 'vue'
import { useVueFlow } from '@vue-flow/core'
import type { Connection } from '@vue-flow/core'

import { isValidConnection, nodeEdgeColors, styleEdges } from '../compose/model'

/**
 * The edge coloring and the node-card style/connection bindings, driven off the pane's own three
 * refs: the Vue Flow node list, its edge list, and the focused node.
 */
export function useComposeCanvas(nodes: Ref<any[]>, edges: Ref<any[]>, selected: Ref<any>) {
  // The focused step's in-edges are green and its out-edges red; with nothing focused every edge
  // carries its producer's identity color, so a step's fan-out is traceable by eye.
  const focusedId = computed<string | null>(() => selected.value?.id ?? null)
  const edgeColors = computed(() => nodeEdgeColors(nodes.value))
  const renderedEdges = computed(() => styleEdges(edges.value, nodes.value, focusedId.value))

  /**
   * The step box's border carries the color of the lines leaving it, which is what keys the edge
   * colors. A custom property rather than a border, so the box's own class rules still pick the
   * edge and the simulation highlight can still win.
   */
  function stepBoxStyle(id: string): Record<string, string> {
    return { '--step-color': edgeColors.value[id] }
  }

  /**
   * Spreads the handles one side of a step is carrying down that side. Vue Flow parks every handle
   * on an edge at the same midpoint, so on a step with several inputs only one of them could be
   * grabbed.
   */
  function handleSlot(index: number, types: readonly string[]): Record<string, string> {
    return { top: `${(((index + 1) * 100) / (types.length + 1)).toFixed(2)}%` }
  }

  /**
   * The category color the card's strip and glyph carry. These canvases have no run state to read
   * a step's kind off, so the hue comes from its position in the graph order — the same six-color
   * ramp on both canvases, and the reason they read as the same tool.
   */
  function stepCategory(id: string): string {
    const at = nodes.value.findIndex((n: any) => n.id === id)
    return `var(--k-step-${(at < 0 ? 0 : at) % 6 + 1})`
  }

  function onValidConnection(connection: Connection): boolean {
    return isValidConnection(connection.sourceHandle ?? null, connection.targetHandle ?? null)
  }

  function onConnect(connection: Connection): void {
    if (!isValidConnection(connection.sourceHandle ?? null, connection.targetHandle ?? null)) {
      return
    }
    edges.value.push({
      id: `${connection.source}-${connection.sourceHandle}-${connection.target}-${connection.targetHandle}`,
      source: connection.source,
      target: connection.target,
      sourceHandle: connection.sourceHandle ?? undefined,
      targetHandle: connection.targetHandle ?? undefined,
    })
  }

  function onNodeClick({ node }: { node: any }): void {
    selected.value = node
  }

  function clearFocus(): void {
    selected.value = null
  }

  return {
    renderedEdges,
    stepBoxStyle,
    handleSlot,
    stepCategory,
    onValidConnection,
    onConnect,
    onNodeClick,
    clearFocus,
  }
}

/**
 * The floating-panel mechanism: one of the pane's panels shows over the canvas, and pressing its
 * tab again retracts it. The panel list itself stays in the pane — the keys are its own business.
 * The panel is hidden with v-show and never v-if: the fields inside it are the controls a focused
 * node is bound to, and unmounting them would drop the bindings along with them.
 */
export function useSurfacePanels() {
  const panel = ref<string | null>(null)

  function openPanel(next: string): void {
    panel.value = panel.value === next ? null : next
  }

  return { panel, openPanel }
}

/**
 * Maximising hands the canvas the whole window. The pane keeps its layout underneath, so restoring
 * returns the flow to the region it came from.
 *
 * Nothing refits when the canvas's box changes size on its own: Vue Flow's resize handler only
 * updates the store's dimensions, and a fitView issued in the same frame measures the old ones.
 * Two frames clears the observer that notices the change — the wait both the maximise swap and a
 * window resize need before reframing is honest.
 */
export function useCanvasMaximise() {
  const { fitView } = useVueFlow()
  const maximised = ref(false)

  function refit(): void {
    requestAnimationFrame(() => requestAnimationFrame(() => void fitView({ padding: 0.12, duration: 300 })))
  }

  function setMaximised(on: boolean): void {
    if (maximised.value === on) return
    maximised.value = on
    refit()
  }

  return { maximised, refit, setMaximised }
}

/**
 * The window listeners a floating canvas surface answers to: Escape, the dismissal a full-window
 * surface is expected to honor (the buttons stay for pointer users and for the case where focus
 * sits inside the canvas), and resize, the only way the region ever changes size. What each key
 * means is the pane's — the registration and its unmount counterpart are the shared part.
 */
export function useCanvasSurface(handlers: {
  onEscape: (e: KeyboardEvent) => void
  onResize: () => void
}): void {
  onMounted(() => {
    window.addEventListener('keydown', handlers.onEscape)
    window.addEventListener('resize', handlers.onResize)
  })
  onUnmounted(() => {
    window.removeEventListener('keydown', handlers.onEscape)
    window.removeEventListener('resize', handlers.onResize)
  })
}
