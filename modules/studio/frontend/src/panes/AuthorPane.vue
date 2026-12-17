<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <q-page>
    <div class="pane-stack">
      <PageHeader
        icon="edit"
        title="Build"
        description="Describe a spec or point at its documents, and publish an agent spec or a skill to a source through the builder (compile → eval → security → lifecycle)."
      />

      <SectionCard title="Describe &amp; publish" icon="edit">
        <div class="row q-col-gutter-md items-start">
          <div class="col" style="min-width: 320px; flex: 1">
            <q-input
              v-model="description"
              label="Describe the spec"
              outlined
              type="textarea"
              autogrow
              rows="2"
              data-test="build-description"
            />
            <div class="row q-col-gutter-sm items-center q-mt-sm" data-test="build-docs-row">
              <div class="col" style="min-width: 240px">
                <q-input
                  v-model="docsPath"
                  label="Docs directory (server path, or upload)"
                  outlined
                  dense
                  clearable
                  data-test="build-docs-path"
                />
              </div>
              <div class="col-auto">
                <q-btn
                  label="Files"
                  icon="attach_file"
                  outline
                  dense
                  :loading="uploading"
                  @click="filesRef?.click()"
                  data-test="build-upload-files"
                />
              </div>
              <div class="col-auto">
                <q-btn
                  label="Folder"
                  icon="folder_open"
                  outline
                  dense
                  :loading="uploading"
                  @click="folderRef?.click()"
                  data-test="build-upload-folder"
                />
              </div>
              <div class="col-auto">
                <q-checkbox v-model="extract" label="Extract first" dense data-test="build-extract" />
              </div>
            </div>
            <div
              v-if="rejectedDocs.length > 0"
              class="text-negative text-caption q-mt-xs"
              data-test="build-upload-rejected"
            >
              Set aside:
              <span v-for="r in rejectedDocs" :key="r.name">{{ r.name }} ({{ r.reason }}) </span>
            </div>
            <!-- The browser owns the pickers: `webkitdirectory` is what makes a folder pick arrive
                 with its files' paths, so a nested document keeps its place in the upload. -->
            <input
              ref="filesRef"
              type="file"
              multiple
              accept=".md,.markdown,.txt"
              class="build-upload-input"
              data-test="build-files-input"
              @change="onDocsPicked"
            />
            <input
              ref="folderRef"
              type="file"
              webkitdirectory
              class="build-upload-input"
              data-test="build-folder-input"
              @change="onDocsPicked"
            />
          </div>
          <div class="col-auto">
            <q-select
              v-model="outputSource"
              label="Publish to (source)"
              outlined
              :options="sources"
              style="width: 280px"
              data-test="build-output"
            />
          </div>
          <div class="col-auto">
            <q-select
              v-model="target"
              :options="targetOptions"
              label="Target"
              outlined
              style="width: 170px"
              data-test="build-target"
            />
          </div>
          <div class="col-auto">
            <ModelSelect v-model="selectedModel" data-test="build-model" />
          </div>
          <div class="col-auto">
            <q-btn
              label="Build"
              color="primary"
              icon="edit"
              :disable="!canBuild"
              @click="doBuild"
              data-test="build-btn"
            />
          </div>
        </div>
        <div v-if="!canBuild" class="text-caption text-grey-6 q-mt-xs" data-test="build-input-hint">
          {{ inputHint }}
        </div>
      </SectionCard>

      <SectionCard title="Result" icon="terminal">
        <template #actions>
          <ModelRunTimer />
        </template>
        <div v-if="noEndpoint" class="text-warning" data-test="build-no-endpoint">
          <q-badge color="warning" label="model not configured" />
          <div class="q-mt-sm text-grey-7">{{ error }}</div>
        </div>
        <div v-else-if="error && !report" class="text-negative" data-test="build-error">{{ error }}</div>
        <div v-else-if="report" data-test="build-result">
          <div class="row q-gutter-sm items-center">
            <q-badge :color="report.status === 'BUILT' ? 'positive' : 'negative'" :label="report.status" />
            <q-badge v-if="report.packName" color="secondary" :label="`pack: ${report.packName}`" />
            <q-badge v-if="report.stage && report.status === 'BLOCKED'" color="warning" :label="`blocked at ${report.stage}`" />
            <q-badge v-if="report.score !== null" color="primary" :label="`score: ${report.score.toFixed(3)}`" />
          </div>
          <div v-if="report.lift !== null" class="q-mt-sm" data-test="build-lift">
            <q-badge color="primary" :label="`lift: ${signed(report.lift)}`" />
            <span class="q-ml-sm text-grey-7"
              >with-skill {{ fixed(report.withPassRate) }} vs no-skill {{ fixed(report.withoutPassRate) }}</span
            >
          </div>
          <div v-if="report.issues.length > 0" class="text-negative q-mt-sm" data-test="build-issues">
            <div v-for="(issue, i) in report.issues" :key="i">{{ issue }}</div>
          </div>
          <div v-if="report.scan" class="q-mt-sm">
            <q-badge :color="verdictColor(report.scan.verdict)" :label="`security: ${report.scan.verdict}`" />
            <span class="text-grey-7 q-ml-sm">{{ report.scan.summary }}</span>
          </div>
          <div v-if="report.lifecycle" class="q-mt-sm">
            <q-badge :color="lifecycleColor(report.lifecycle.state)" :label="`lifecycle: ${report.lifecycle.state}`" />
            <q-badge color="secondary" :label="`baseline: ${report.lifecycle.baselinePassRate.toFixed(3)}`" />
          </div>
          <div v-if="report.published" class="text-positive q-mt-sm">
            published: {{ report.published.location }}{{ report.published.pushed ? ' (pushed)' : '' }}
          </div>
        </div>
        <EmptyState
          v-else
          icon="construction"
          title="Nothing built yet"
          hint="Describe a spec or point at its documents, pick a target and a source, then build."
          data-test="build-empty"
        />
      </SectionCard>
    </div>
  </q-page>
</template>

<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue'

import EmptyState from '../components/EmptyState.vue'
import ModelRunTimer from '../components/ModelRunTimer.vue'
import ModelSelect from '../components/ModelSelect.vue'
import PageHeader from '../components/PageHeader.vue'
import SectionCard from '../components/SectionCard.vue'
import { build, listSources, uploadDocs } from '../api/client'
import { isModelNotConfigured } from '../api/types'
import type { BuildResponse, BuildTargetKind, RejectedDoc } from '../api/types'
import { lifecycleColor } from '../improve/model'
import { buildDocsUploadForm } from '../workspace/docsUpload'

const sources = ref<string[]>([])
const description = ref('')
const docsPath = ref('')
const extract = ref(false)
const outputSource = ref('')
const targetOptions = [
  { label: 'Agent spec', value: 'agent-spec' },
  { label: 'Skill + scripts', value: 'skill' },
]
const target = ref<BuildTargetKind>('agent-spec')
const selectedModel = ref<string>()
const uploading = ref(false)
const rejectedDocs = ref<RejectedDoc[]>([])
const filesRef = useTemplateRef<HTMLInputElement>('filesRef')
const folderRef = useTemplateRef<HTMLInputElement>('folderRef')
const report = ref<BuildResponse | null>(null)
const error = ref<string | null>(null)
const last = ref<BuildResponse | null>(null)

const noEndpoint = computed(() => isModelNotConfigured(last.value))

/** Exactly one input, as the CLI demands: a description or a docs directory, never both. */
const canBuild = computed(
  () =>
    (description.value.trim() !== '' ? 1 : 0) + (docsPath.value.trim() !== '' ? 1 : 0) === 1 &&
    outputSource.value !== '',
)
const inputHint = computed(() => {
  if (description.value.trim() !== '' && docsPath.value.trim() !== '') {
    return 'Describe the spec or point at its documents — not both.'
  }
  if (outputSource.value === '') {
    return 'Pick where to publish the pack.'
  }
  return 'Describe the spec or point at its documents to build.'
})

function verdictColor(v: string): string {
  return v === 'SAFE' ? 'positive' : v === 'REVIEW' ? 'warning' : 'negative'
}

function signed(v: number): string {
  return `${v >= 0 ? '+' : ''}${v.toFixed(3)}`
}

function fixed(v: number | null): string {
  return v === null ? '—' : v.toFixed(3)
}

async function loadSources() {
  try {
    sources.value = (await listSources()).map((s) => s.uri)
    if (sources.value.length > 0 && outputSource.value === '') {
      outputSource.value = sources.value[0]
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e)
  }
}

/** The browser's pickers hand the files over; the upload turns them into a server-side docs dir. */
async function onDocsPicked(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  // Clearing the field makes re-picking the same files still fire a change event.
  input.value = ''
  if (files.length === 0) return
  uploading.value = true
  try {
    const res = await uploadDocs(buildDocsUploadForm(files))
    rejectedDocs.value = res.rejected
    if (res.ok && res.path) {
      docsPath.value = res.path
      error.value = null
    } else {
      error.value = res.error ?? 'The upload brought no documents.'
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e)
  } finally {
    uploading.value = false
  }
}

async function doBuild() {
  if (!canBuild.value || outputSource.value === '') {
    error.value = 'Describe the spec or point at its documents, and pick a source to publish to.'
    return
  }
  error.value = null
  report.value = null
  try {
    const res = await build({
      description: description.value.trim() || undefined,
      docsPath: docsPath.value.trim() || undefined,
      extract: extract.value,
      target: target.value,
      outputSource: outputSource.value,
      model: selectedModel.value,
    })
    last.value = res
    report.value = res
    if (res.error) {
      error.value = res.error
    }
  } catch (e) {
    last.value = null
    error.value = e instanceof Error ? e.message : String(e)
  }
}

void loadSources()
</script>

<style scoped>
/* The pickers the browser owns: hidden, clicked by the upload buttons. */
.build-upload-input {
  display: none;
}
</style>
