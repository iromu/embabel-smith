<script setup>
import { computed } from 'vue'

// The panel beside the conversation: the selected surface's A2UI operations as the JSON the
// surface received. The runtime's emitter computes the whole graph at run end, so the panel
// shows what a run wrote, per turn — the playground's writes pane without the model's lines.
const props = defineProps({
  title: { type: String, required: true },
  operations: { type: Array, default: () => [] },
  status: { type: String, default: '' },
})

const emit = defineEmits(['collapse', 'back'])

const json = computed(() => JSON.stringify(props.operations, null, 2))
const count = computed(() => (props.operations.length ? `A2UI JSON · ${props.operations.length} operations` : ''))
</script>

<template>
  <section class="writes-pane" aria-label="What the runtime wrote">
    <header class="pane-head">
      <button type="button" class="pane-back" @click="emit('back')">← Chat</button>
      <span class="pane-divider" aria-hidden="true" />
      <h2 class="pane-title">{{ title }}</h2>
      <div class="pane-tools">
        <span class="pane-meta">{{ count }}</span>
        <button
          type="button"
          class="pane-collapse"
          aria-label="Collapse panel"
          title="Collapse panel"
          @click="emit('collapse')"
        >
          ⟩
        </button>
      </div>
    </header>
    <div class="pane-body">
      <pre v-if="operations.length" class="pane-json">{{ json }}</pre>
      <p v-else class="pane-status">{{ status }}</p>
    </div>
  </section>
</template>

<style scoped>
  .writes-pane {
    display: flex;
    flex-direction: column;
    min-height: 0;
    min-width: 0;
    background: #fff;
    border-left: 1px solid rgba(24, 24, 27, 0.09);
  }

  .pane-head {
    display: flex;
    flex: none;
    align-items: center;
    gap: 10px;
    height: 52px;
    padding: 0 10px 0 20px;
    border-bottom: 1px solid rgba(24, 24, 27, 0.09);
  }
  .pane-back {
    display: none;
    font: inherit;
    font-size: 13.5px;
    font-weight: 500;
    color: #71717a;
    background: none;
    border: none;
    padding: 6px 8px;
    border-radius: 6px;
    cursor: pointer;
  }
  .pane-back:hover {
    color: #18181b;
  }
  .pane-divider {
    display: none;
    width: 1px;
    height: 20px;
    background: rgba(24, 24, 27, 0.09);
  }
  .pane-title {
    margin: 0;
    font-size: 14px;
    font-weight: 600;
    color: #18181b;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    min-width: 0;
  }
  .pane-tools {
    display: flex;
    flex: none;
    align-items: center;
    gap: 6px;
    margin-left: auto;
  }
  .pane-meta {
    font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
    font-size: 12px;
    color: #71717a;
    white-space: nowrap;
  }
  .pane-collapse {
    display: none;
    width: 32px;
    height: 32px;
    align-items: center;
    justify-content: center;
    font-size: 15px;
    color: #71717a;
    background: none;
    border: none;
    border-radius: 6px;
    cursor: pointer;
  }
  .pane-collapse:hover {
    background: rgba(24, 24, 27, 0.05);
    color: #18181b;
  }

  .pane-body {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    padding: 12px 20px 16px;
  }
  .pane-json {
    margin: 0;
    font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
    font-size: 12.5px;
    line-height: 1.6;
    color: #3f3f46;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
  }
  .pane-status {
    margin: 0;
    font-size: 13.5px;
    line-height: 1.55;
    color: #71717a;
  }

  /* Beside the conversation the pane keeps its own edge; under 900px the shell overlays it,
     and the head gains the way back to the conversation. */
  @media (min-width: 900px) {
    .pane-collapse {
      display: inline-flex;
    }
  }
  @media (max-width: 899px) {
    .writes-pane {
      position: absolute;
      inset: 0;
      z-index: 30;
      border-left: none;
    }
    .pane-back,
    .pane-divider {
      display: inline-block;
    }
    .pane-head {
      padding-left: 8px;
    }
  }
</style>
