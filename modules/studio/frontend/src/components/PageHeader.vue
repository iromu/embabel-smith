<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <!-- Nothing. The active pane is already named twice by window chrome — the header crumb and the
       status bar — so a title-and-description band above the content repeated the window and cost the
       region its first hundred pixels. The component stays because thirteen panes call it: emptying it
       is one edit rather than thirteen. -->
</template>

<script setup lang="ts">
// Retired by studio-as-workspace-shell. The props stay so the call sites are untouched.
defineProps<{
  icon: string
  title: string
  description: string
}>()
</script>
