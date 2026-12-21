<script setup lang="ts">
import { computed } from 'vue'
import { CopilotChat, useAgent, UseAgentUpdate } from '@copilotkit/vue/v2'

// The updates are named explicitly so state changes re-render the ref: the run's
// progress lines and reply draft arrive as STATE_SNAPSHOT events applied to
// agent.state while the run is in flight.
const { agent } = useAgent({
  updates: [UseAgentUpdate.OnMessagesChanged, UseAgentUpdate.OnStateChanged, UseAgentUpdate.OnRunStatusChanged],
})

// The reply as the model is producing it: the runtime snapshots the draft alongside the
// progress lines while the run's model calls stream, and the bubble types it with a
// caret. The run's answer replaces the draft when it lands, so the draft shows only in
// flight.
const streamDraft = computed(() => {
  const text = agent.value?.state?.draft
  return agent.value?.isRunning && typeof text === 'string' ? text : ''
})

// The slot fires after every message; the draft belongs to the transcript's end only.
function isLastMessage(message: { id?: string } | undefined): boolean {
  const messages = agent.value?.messages ?? []
  return messages.length > 0 && message?.id === messages[messages.length - 1]?.id
}
</script>

<template>
  <CopilotChat>
    <template #message-after="props">
      <div v-if="isLastMessage(props.message) && streamDraft" class="draft-bubble">
        <span>{{ streamDraft }}</span><span class="draft-caret" aria-hidden="true" />
      </div>
    </template>
  </CopilotChat>
</template>

<style scoped>
/* The reply as it types: a bubble with a violet edge while the model is still producing
   it, and a caret at the text's end. The run's answer replaces the draft when it lands. */
.draft-bubble {
  margin: 0.5rem 1rem;
  padding: 0.625rem 0.875rem;
  max-width: 85%;
  border: 1px solid rgba(124, 58, 237, 0.35);
  border-radius: 0.75rem;
  white-space: pre-wrap;
  background: light-dark(#ffffff, #18181b);
  color: light-dark(#18181b, #f4f4f5);
  font-size: 0.875rem;
  line-height: 1.5;
}

.draft-caret {
  display: inline-block;
  width: 7px;
  height: 15px;
  margin-left: 2px;
  vertical-align: text-bottom;
  background: rgba(124, 58, 237, 0.75);
  animation: draft-caret-blink 1s step-end infinite;
}

@keyframes draft-caret-blink {
  50% {
    opacity: 0;
  }
}
</style>
