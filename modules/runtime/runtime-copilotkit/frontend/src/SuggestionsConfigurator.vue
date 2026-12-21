<script setup lang="ts">
import { onScopeDispose } from 'vue'
import { useCopilotKit, useConfigureSuggestions } from '@copilotkit/vue/v2'

const props = defineProps<{ suggestions: { title: string; message: string }[] }>()

// The runtime's offerings as the chat's static suggestions, shown on the welcome screen.
// The availability window keeps them in the empty chat — the default,
// "before-first-message", so nothing restates them mid-conversation.
useConfigureSuggestions({ suggestions: props.suggestions, available: 'before-first-message' })

// The registration reloads suggestions for the agents it finds at mount. When the
// runtime's /info handshake has not registered the agent yet that is zero, and nothing
// retries — so reload on the registry's own signal, and immediately for agents that
// beat the mount.
const { copilotkit } = useCopilotKit()
const reloadRegistered = () => {
  for (const agentId of Object.keys(copilotkit.value.agents ?? {})) {
    copilotkit.value.reloadSuggestions(agentId)
  }
}
const subscription = copilotkit.value.subscribe({ onAgentsChanged: reloadRegistered })
onScopeDispose(() => subscription.unsubscribe())
reloadRegistered()
</script>

<template>
  <span hidden />
</template>
