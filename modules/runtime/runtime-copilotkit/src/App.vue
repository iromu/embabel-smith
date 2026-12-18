<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { CopilotChat, CopilotKitProvider } from '@copilotkit/vue/v2'

// The runtime is a separate Node process on 8200; it allows this origin via cors.
const runtimeUrl = 'http://localhost:8200/api/copilotkit'

const goals = ref<string[]>([])
const pickedGoal = ref('')

onMounted(async () => {
  try {
    const response = await fetch('http://localhost:8200/api/goals')
    if (response.ok) {
      const body: unknown = await response.json()
      if (Array.isArray(body)) {
        goals.value = body.filter((goal): goal is string => typeof goal === 'string')
      }
    }
  }
  catch {
    // No list: the selector keeps only its default and runs behave as before.
  }
})

// The provider's properties ride every run as forwardedProps. With nothing
// picked the goal key is absent entirely, so the engine ranks the goals itself.
const runProperties = computed(() => (pickedGoal.value ? { goal: pickedGoal.value } : {}))
</script>

<template>
  <CopilotKitProvider :runtime-url="runtimeUrl" :properties="runProperties">
    <div style="height: 100vh; display: flex; flex-direction: column">
      <div style="padding: 8px 12px">
        <label>
          Goal
          <select v-model="pickedGoal">
            <option value="">Auto — engine picks</option>
            <option v-for="goal in goals" :key="goal" :value="goal">{{ goal }}</option>
          </select>
        </label>
      </div>
      <div style="flex: 1">
        <CopilotChat />
      </div>
    </div>
  </CopilotKitProvider>
</template>
