<script setup lang="ts">
import { CopilotChat, CopilotKitProvider } from '@copilotkit/vue/v2'
</script>

<template>
  <!-- The runtime is a separate Node process on 8200; it allows this origin via cors. -->
  <CopilotKitProvider runtime-url="http://localhost:8200/api/copilotkit">
    <div style="height: 100vh">
      <CopilotChat />
    </div>
  </CopilotKitProvider>
</template>
