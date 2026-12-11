/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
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

// Hidden with v-show, never v-if: unmounting the panel drops the focused node's control bindings.
export function useSurfacePanels() {
  const panel = ref<string | null>(null)

  function openPanel(next: string): void {
    panel.value = panel.value === next ? null : next
  }

  return { panel, openPanel }
}

// Two frames before refitting: a fit issued in the same frame measures the pre-resize box.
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
