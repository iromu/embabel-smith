<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  CopilotChatConfigurationProvider,
  CopilotKitProvider,
  type CopilotChatLabels,
} from '@copilotkit/vue/v2'
import Chat from './Chat.vue'
import SuggestionsConfigurator from './SuggestionsConfigurator.vue'
import { a2uiActivityRenderers } from './A2uiSurfaceRenderer'

// The runtime is this module's Java process, served on the same origin — no CORS anywhere.
const runtimeUrl = '/api/copilotkit'

// The welcome screen's suggestions are the runtime's own offerings: one per goal a run
// would accept, each carrying the pack's own sample input. A clicked suggestion sends
// that input, and the engine's Ranker routes it to the goal the pack dresses — no goal
// is picked anywhere.
const suggestions = ref<{ title: string; message: string }[]>([])

// The runtime's greeting, one random sentence from the configured list per page load.
const greeting = ref('')

// The library types every label as its own default literal, so an arbitrary greeting
// takes one assertion at this boundary; the provider's merge accepts any string.
const chatLabels = computed<Partial<CopilotChatLabels>>(() =>
  greeting.value ? { welcomeMessageText: greeting.value as CopilotChatLabels['welcomeMessageText'] } : {},
)

onMounted(async () => {
  try {
    const [suggestionsResponse, greetingResponse] = await Promise.all([
      fetch('/api/suggestions'),
      fetch('/api/greeting'),
    ])
    if (suggestionsResponse.ok) {
      const body: unknown = await suggestionsResponse.json()
      if (Array.isArray(body)) {
        suggestions.value = body.filter(
          (suggestion): suggestion is { title: string; message: string } =>
            typeof suggestion?.title === 'string' && typeof suggestion?.message === 'string',
        )
      }
    }
    if (greetingResponse.ok) {
      greeting.value = (await greetingResponse.text()).trim()
    }
  }
  catch {
    // Neither arrives: the welcome screen keeps its defaults.
  }
})
</script>

<template>
  <!-- The renderers are a stable module-level array: the provider warns when the prop's
       identity changes. A run whose pack declares a presentation answers with an
       a2ui-surface activity the renderer draws beside the chat bubbles. -->
  <CopilotKitProvider :runtime-url="runtimeUrl" :render-activity-messages="a2uiActivityRenderers">
    <SuggestionsConfigurator v-if="suggestions.length > 0" :suggestions="suggestions" />
    <CopilotChatConfigurationProvider :labels="chatLabels">
      <div style="height: 100vh; display: flex; flex-direction: column">
        <div style="flex: 1">
          <Chat />
        </div>
      </div>
    </CopilotChatConfigurationProvider>
  </CopilotKitProvider>
</template>
