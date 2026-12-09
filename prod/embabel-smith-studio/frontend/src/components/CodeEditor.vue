<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  A thin CodeMirror 6 wrapper: the one editor surface the skill-file editor drops in, carrying the
  studio's dark theme and the language that matches the file being edited. It owns nothing else —
  the file list, dirty state, and saving live in the caller — so the CodeMirror lifecycle is the
  only thing here that has to be right.
-->
<template>
  <div ref="host" class="code-editor" :data-test="dataTest || undefined" />
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

import { Compartment, EditorState } from '@codemirror/state'
import type { Extension } from '@codemirror/state'
import { javascript } from '@codemirror/lang-javascript'
import { markdown } from '@codemirror/lang-markdown'
import { oneDark } from '@codemirror/theme-one-dark'
import { basicSetup, EditorView } from 'codemirror'

/** The syntaxes a skill file can ask for; anything else falls back to plain text. */
export type EditorLang = 'markdown' | 'javascript' | 'text'

const props = withDefaults(
  defineProps<{
    content: string
    lang: EditorLang
    dataTest?: string
  }>(),
  { dataTest: '' },
)

const emit = defineEmits<{ 'update:content': [value: string] }>()

const host = ref<HTMLElement | null>(null)
let view: EditorView | null = null
// The language sits in its own compartment so switching files re-parses without rebuilding the editor.
const langBox = new Compartment()

function languageFor(lang: EditorLang): Extension {
  if (lang === 'markdown') return markdown()
  if (lang === 'javascript') return javascript()
  return []
}

onMounted(() => {
  if (!host.value) return
  view = new EditorView({
    state: EditorState.create({
      doc: props.content,
      extensions: [
        basicSetup,
        oneDark,
        EditorView.lineWrapping,
        langBox.of(languageFor(props.lang)),
        EditorView.updateListener.of((update) => {
          if (update.docChanged) emit('update:content', update.state.doc.toString())
        }),
      ],
    }),
    parent: host.value,
  })
})

onBeforeUnmount(() => {
  view?.destroy()
  view = null
})

// A file switch replaces the document; typing does not, because the editor's own doc already equals
// the value just emitted, so the guard keeps a keystroke from re-dispatching itself.
watch(
  () => props.content,
  (next) => {
    if (!view) return
    const current = view.state.doc.toString()
    if (next !== current) {
      view.dispatch({ changes: { from: 0, to: current.length, insert: next } })
    }
  },
)

watch(
  () => props.lang,
  (next) => {
    view?.dispatch({ effects: langBox.reconfigure(languageFor(next)) })
  },
)
</script>

<style scoped>
.code-editor {
  height: 100%;
  min-height: 0;
}

.code-editor :deep(.cm-editor) {
  height: 100%;
}

.code-editor :deep(.cm-scroller) {
  font-family: var(--p-mono, ui-monospace, 'SF Mono', 'JetBrains Mono', monospace);
  line-height: 1.55;
}
</style>
