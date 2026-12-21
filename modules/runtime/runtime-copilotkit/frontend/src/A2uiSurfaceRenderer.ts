// The renderer for the `a2ui-surface` activity: a run whose pack declares a presentation
// answers with an ACTIVITY_SNAPSHOT event carrying A2UI v1.0 messages under a2ui_operations.
// The component feeds those messages through a v1.0 MessageProcessor — the root processor of
// @a2ui/web_core, which reads the v1.0 wire the built-in CopilotKit A2UI renderer (v0.9) does
// not — and draws each surface with the official <a2ui-surface> element. A surface action
// becomes a new run carrying the action as a forwarded prop.
import { defineComponent, h, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import type { PropType } from 'vue'
import { z } from 'zod'
import type { ActivityMessage } from '@ag-ui/core'
import type { AbstractAgent } from '@ag-ui/client'
import { MessageProcessor } from '@a2ui/web_core'
import type { ActionPayload, ProcessableMessagePayload, SurfaceModel } from '@a2ui/web_core'
import { useCopilotKit } from '@copilotkit/vue/v2'
import type { VueActivityMessageRenderer, VueActivityMessageRendererProps } from '@copilotkit/vue/v2'
import { surfaceCatalog } from './catalog'

// The activity content the runtime sends: the run's A2UI messages, in order.
type A2uiActivityContent = {
  a2ui_operations?: unknown[]
}

// The provider parses an activity's content with this schema before it renders; the parsed
// result is what the render component receives.
const contentSchema = z.object({
  a2ui_operations: z.array(z.any()).optional(),
})

// The surface a v1.0 message belongs to — the key operations are grouped under before
// processing, since a createSurface is dropped for a surface the processor already holds.
function surfaceIdOf(operation: unknown): string {
  const op = operation as Record<string, Record<string, unknown> | undefined>
  const carrier = op.createSurface ?? op.updateComponents ?? op.updateDataModel ?? op.deleteSurface
  return typeof carrier?.surfaceId === 'string' ? carrier.surfaceId : 'default'
}

export const A2uiSurfaceRenderer = defineComponent({
  name: 'A2uiSurfaceActivityRenderer',
  props: {
    activityType: { type: String, required: true },
    content: { type: Object as PropType<A2uiActivityContent>, required: true },
    message: { type: Object as PropType<ActivityMessage>, required: true },
    agent: { type: Object as PropType<AbstractAgent>, required: false },
  },
  setup(props) {
    const { copilotkit } = useCopilotKit()

    // The processor holds private state that Vue's deep reactivity would strip, so it lives
    // in a shallowRef; surfaceVersion counts the processed batches to re-render the surfaces.
    const processorRef = shallowRef<MessageProcessor | null>(null)
    const surfaceVersion = ref(0)
    const error = ref<string | null>(null)
    let lastOperationsHash = ''

    async function handleAction(action: ActionPayload) {
      const agent = props.agent
      // A run in flight cannot take another; an action during a run is dropped rather than
      // interleaved.
      if (!agent || agent.isRunning) {
        return
      }
      try {
        await copilotkit.value.runAgent({ agent, forwardedProps: { a2uiAction: action } })
      }
      catch (exception) {
        console.warn('[a2ui] the action run failed:', exception)
      }
    }

    function getOrCreateProcessor(): MessageProcessor {
      if (!processorRef.value) {
        processorRef.value = new MessageProcessor(
          [surfaceCatalog],
          (action) => {
            void handleAction(action)
          },
          { version: '1.0' },
        )
      }
      return processorRef.value
    }

    function processOperations(operations: unknown[]) {
      if (!operations.length) {
        return
      }
      // The same message set re-rendered must not re-process: the processor keeps its state
      // and edits it as the person interacts.
      const hash = JSON.stringify(operations)
      if (hash === lastOperationsHash) {
        return
      }
      lastOperationsHash = hash
      const processor = getOrCreateProcessor()
      try {
        const grouped = new Map<string, unknown[]>()
        for (const operation of operations) {
          const surfaceId = surfaceIdOf(operation)
          const bucket = grouped.get(surfaceId)
          if (bucket) {
            bucket.push(operation)
          }
          else {
            grouped.set(surfaceId, [operation])
          }
        }
        for (const [surfaceId, ops] of grouped) {
          // createSurface throws on a surface that already exists: a repeated message
          // stream carries it again, so it is dropped for a surface the processor holds.
          const filtered = processor.model.getSurface(surfaceId)
            ? ops.filter((operation) => !('createSurface' in (operation as Record<string, unknown>)))
            : ops
          // The operations are JSON; the round trip strips Vue's reactive proxies, which
          // the processor's validation cannot read.
          processor.processMessages(JSON.parse(JSON.stringify(filtered)) as ProcessableMessagePayload)
        }
        error.value = null
      }
      catch (exception) {
        console.warn('[a2ui] processMessages error:', exception)
        error.value = exception instanceof Error ? exception.message : String(exception)
      }
      surfaceVersion.value++
    }

    watch(
      () => props.content,
      () => {
        processOperations(props.content?.a2ui_operations ?? [])
      },
      { deep: true, immediate: true },
    )

    onBeforeUnmount(() => {
      processorRef.value = null
      lastOperationsHash = ''
    })

    return () => {
      const operations = props.content?.a2ui_operations ?? []
      if (!operations.length) {
        return null
      }
      // Touch the version so a processed batch re-renders the surfaces below.
      void surfaceVersion.value
      const processor = processorRef.value
      if (!processor) {
        return null
      }
      const surfaceIds = [...new Set(operations.map(surfaceIdOf))]
      const surfaces: Array<{ surfaceId: string; surface: SurfaceModel }> = []
      for (const surfaceId of surfaceIds) {
        const surface = processor.model.getSurface(surfaceId)
        if (surface) {
          surfaces.push({ surfaceId, surface })
        }
      }
      return h(
        'div',
        { 'data-activity-type': props.activityType, 'data-message-id': props.message.id },
        error.value
          ? h('div', { 'data-testid': 'a2ui-error' }, `A2UI render error: ${error.value}`)
          : surfaces.map(({ surfaceId, surface }) =>
              h('div', { 'data-surface-id': surfaceId }, [h('a2ui-surface', { surface })]),
            ),
      )
    }
  },
})

// The registration the provider takes. The provider's prop is
// VueActivityMessageRenderer<unknown>[] and its props type requires `agent` as a key while
// the component declares it optional — the registration forwards through a function, which
// the renderer union admits, and the package's own A2UI factory registers under `any` too.
export const a2uiSurfaceRenderer: VueActivityMessageRenderer<any> = {
  activityType: 'a2ui-surface',
  content: contentSchema,
  render: (rendererProps: VueActivityMessageRendererProps<any>) => h(A2uiSurfaceRenderer, rendererProps),
}

// The prop must be a stable array: the provider warns when its identity changes.
export const a2uiActivityRenderers: VueActivityMessageRenderer<any>[] = [a2uiSurfaceRenderer]
