<script setup>
import { CopilotKitProvider } from '@copilotkit/vue/v2'
import { surfaceCatalog } from './catalog.js'
import ShellLayout from './layouts/ShellLayout.vue'
</script>

<template>
  <div class="wrap">
    <CopilotKitProvider runtime-url="/api/agui" :a2ui="{ catalog: surfaceCatalog, includeSchema: false }">
      <ShellLayout />
    </CopilotKitProvider>
  </div>
</template>

<style>
  /* The page chrome: the workbench fills the window and scrolls inside itself, while the
     catalog's components style themselves. The emitter's catalog ships no font of its own,
     so the page sets the stack a bare surface would otherwise inherit as Times New Roman. */
  :root {
    --a2ui-font-family-title: system-ui, sans-serif;
  }
  * {
    box-sizing: border-box;
  }
  html,
  body {
    height: 100%;
  }
  body {
    font-family: system-ui, sans-serif;
    margin: 0;
    overflow: hidden;
    background: #fafafa;
    color: #18181b;
  }
  #app,
  .wrap {
    height: 100%;
  }
</style>
