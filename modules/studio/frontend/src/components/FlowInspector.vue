<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  Selection detail for the node the canvas picked, as a floating surface so the graph keeps its
  exact position and zoom behind it. Bound keys write through setBind, so the same run setting
  edited here and in the simplified view is the same value; spec-data fields write onto the node
  and a save syncs them into the spec.
-->
<template>
  <transition name="pop">
    <aside v-if="selected" class="insp">
      <div class="insp__h">
        <span class="node__glyph"><i class="material-icons">{{ NODE_GLYPH[selected.data.kind as Kind] }}</i></span>
        <b>{{ selected.data.title }}</b>
        <span class="node__kind">{{ selected.data.kind }}</span>
        <q-btn flat dense round icon="close" color="negative" aria-label="Close" @click="state.selected = null" />
      </div>
      <div class="insp__b">
        <div v-if="selected.data.warn" class="insp__warn">
          <i class="material-icons">warning_amber</i>
          <span>{{ selected.data.warn }} — the name is carried through to deploy time, where it is first looked up.</span>
        </div>

        <div class="insp__sec">
          <span class="eyebrow">Detail</span>
          <div class="note" style="margin-bottom: 7px">{{ selected.data.desc }}</div>
          <div class="insp__list">
            <div class="kv"><span>node id</span><b>{{ selected.id }}</b></div>
            <div v-for="[k, v] in selected.data.meta" :key="k" class="kv"><span>{{ k }}</span><b>{{ v }}</b></div>
          </div>
        </div>

        <div class="insp__sec">
          <span class="eyebrow">Wiring</span>
          <div class="insp__list">
            <div v-for="p in selected.data.in" :key="p.id" class="kv kv--link">
              <span>{{ p.label }}</span><b>{{ upstream(selected.id, p.id) }}</b>
            </div>
            <div v-for="p in selected.data.out" :key="p.id" class="kv kv--link">
              <span>{{ p.label }}</span><b>{{ downstream(selected.id, p.id) }}</b>
            </div>
          </div>
        </div>

        <div v-if="selected.data.fields.length" class="insp__sec">
          <span class="eyebrow">Edit</span>
          <div style="display: grid; gap: 10px; margin-top: 3px">
            <template v-for="f in selected.data.fields" :key="f.key">
              <q-select
                v-if="f.kind === 'select'"
                :model-value="(f.bind ? bindValue(f.bind) : String(f.value ?? '')) || null"
                :options="optionsOf(f)"
                :label="f.label"
                dense
                filled
                dark
                :use-input="f.freeText"
                :fill-input="f.freeText"
                :new-value-mode="f.freeText ? 'add' : undefined"
                :clearable="f.freeText"
                @update:model-value="writeField(f, String($event ?? ''))"
              />
              <div v-else-if="f.kind === 'chips'" class="chipset">
                <span v-for="c in chipsOf(f)" :key="c" class="chipset__c">
                  {{ c }}
                  <button :aria-label="'Remove ' + c" @click="removeChip(f, c)">
                    <i class="material-icons" style="font-size: 12px">close</i>
                  </button>
                </span>
                <q-btn flat dense class="chipset__add" :disable="!addable(f).length" aria-label="Add">
                  <i class="material-icons" style="font-size: 14px">add</i>
                  <q-menu v-if="addable(f).length" anchor="bottom left" self="top left" :offset="[0, 4]">
                    <q-list dense style="min-width: 150px">
                      <q-item v-for="o in addable(f)" :key="o" v-close-popup clickable @click="addChip(f, o)">
                        <q-item-section>{{ o }}</q-item-section>
                      </q-item>
                    </q-list>
                  </q-menu>
                </q-btn>
              </div>
              <div v-else-if="f.kind === 'toggle'" class="card__r">
                <div class="card__l"><b>{{ f.label }}</b></div>
                <q-toggle :model-value="Boolean(f.value)" dense @update:model-value="f.value = Boolean($event)" />
              </div>
              <div v-else-if="f.kind === 'slider'" class="insp__slider">
                <div class="card__r">
                  <div class="card__l"><b>{{ f.label }}</b></div>
                  <span class="card__x">{{ sliderText(f) }}</span>
                  <button
                    v-if="String(f.value ?? '') !== ''"
                    class="cbtn cbtn--sq"
                    :aria-label="'Clear ' + f.label"
                    title="Clear — back to the deployment default"
                    @click="writeField(f, '')"
                  >
                    <i class="material-icons" style="font-size: 12px">close</i>
                  </button>
                </div>
                <q-slider
                  :model-value="sliderValue(f)"
                  :min="0"
                  :max="2"
                  :step="0.05"
                  :label-value="String(sliderValue(f))"
                  label
                  dense
                  color="primary"
                  class="q-mt-xs"
                  @update:model-value="writeField(f, String(Math.round(Number($event) * 100) / 100))"
                />
                <p class="note" style="margin: 4px 0 0">{{ sliderTip(f) }}</p>
              </div>
              <div v-else-if="f.kind === 'area'" class="insp__area">
                <q-input
                  :model-value="f.bind ? bindValue(f.bind) : String(f.value ?? '')"
                  :label="f.label"
                  :placeholder="f.placeholder ?? f.label"
                  type="textarea"
                  autogrow
                  dense
                  filled
                  dark
                  input-aria-label="Prompt"
                  @update:model-value="writeField(f, String($event))"
                />
                <q-btn
                  v-if="f.improvable"
                  flat
                  dense
                  size="12px"
                  color="primary"
                  icon="auto_awesome"
                  label="Improve"
                  aria-label="Improve this prompt with a model"
                  data-test="flow-improve"
                  :disable="String(f.value ?? '').trim() === ''"
                  @click="openImprove(f)"
                />
              </div>
              <q-input
                v-else
                :model-value="f.bind ? bindValue(f.bind) : String(f.value ?? '')"
                :label="f.label"
                dense
                filled
                dark
                class="tabular"
                @update:model-value="writeField(f, String($event))"
              />
            </template>
          </div>
        </div>

        <div v-if="selected.data.kind === 'agent'" class="insp__sec">
          <span class="eyebrow">Run</span>
          <div class="kv"><span>plan</span><b>{{ planOf(selected.id).map(stepName).join(' → ') }}</b></div>
          <button class="cbtn cbtn--go" style="width: 100%; justify-content: center; margin-top: 7px" :disabled="state.running" @click="runAgent(selected.data.title)">
            <i class="material-icons">play_arrow</i> Run {{ selected.data.title }}
          </button>
        </div>

        <div v-if="selected.data.kind === 'skill'" class="insp__sec">
          <span class="eyebrow">Read by</span>
          <div class="insp__list">
            <div v-for="s in readersOf(selected.id)" :key="s" class="kv kv--link"><span>step</span><b>{{ s }}</b></div>
          </div>
          <button class="cbtn cbtn--accent" style="width: 100%; justify-content: center; margin-top: 7px" aria-label="Edit this skill's files" @click="skillEditorOpen = true">
            <i class="material-icons">edit_note</i> Edit skill files
          </button>
        </div>
      </div>

      <SkillFileEditor
        v-if="selected.data.kind === 'skill'"
        v-model="skillEditorOpen"
        :spec="state.spec"
        :skill="selected.data.title"
      />
    </aside>
  </transition>

  <ImproveDialog
    v-model="improveOpen"
    kind="prompt"
    :original="improveField === null ? '' : String(improveField.value ?? '')"
    :title="'Improve ' + (improveField?.label ?? 'prompt')"
    @accept="onImproveAccept"
  />
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { NODE_GLYPH, TOOL_GROUPS } from '../workspace/model'
import { bindValue, edges, findNode, planOf, setBind, state } from '../composables/useWorkspace'
import { skills } from '../composables/useStudioData'
import { useModelCatalog } from '../composables/useModelCatalog'
import type { Field, Kind } from '../workspace/model'
import ImproveDialog from './ImproveDialog.vue'
import SkillFileEditor from './SkillFileEditor.vue'

const emit = defineEmits<{ run: [] }>()

const { models: catalogModels } = useModelCatalog()
const selected = computed(() => findNode(state.selected))

/** A model field's options arrive with the catalog, which loads after the graph is drawn. */
function optionsOf(f: Field): string[] {
  return f.optionsFrom === 'models' ? catalogModels.value : f.options ?? []
}

// A slider must sit somewhere even when the field carries no value; the "default" readout and the
// tip below say the position is not a pinned value.
const SLIDER_UNSET_POSITION = 0.7

function sliderValue(f: Field): number {
  const v = Number(f.value)
  return String(f.value ?? '') === '' || !Number.isFinite(v) ? SLIDER_UNSET_POSITION : v
}

function sliderText(f: Field): string {
  return String(f.value ?? '') === '' ? 'default' : String(f.value)
}

/** The guidance band the value falls in, so the operator reads what the knob does while moving it. */
function sliderTip(f: Field): string {
  if (String(f.value ?? '') === '') return 'Not set — the step takes the deployment default. Move the slider to pin a value.'
  const t = sliderValue(f)
  if (t <= 0.3) return '0–0.3: extraction, classification, rigid formatting, and factual Q&A where consistency matters most (watch for looping on long free-form text).'
  if (t < 0.7) return '0.3–0.7: between the bands — no fixed guidance, tune to the task.'
  if (t <= 1) return '0.7–1.0: everyday chat, drafting, and balanced brainstorming.'
  return '1.0+: experimental creative writing or divergent ideation.'
}
// The skill-file editor opens from the skill section; it edits the selected skill's stored files.
const skillEditorOpen = ref(false)
// The field the Improve dialog is revising; null while it is closed.
const improveField = ref<Field | null>(null)
const improveOpen = ref(false)

function upstream(nodeId: string, handle: string): string {
  const hits = edges.value.filter((e) => e.target === nodeId && e.targetHandle === handle)
  return hits.length ? hits.map((e) => shortName(e.source)).join(', ') : 'unconnected'
}
function downstream(nodeId: string, handle: string): string {
  const hits = edges.value.filter((e) => e.source === nodeId && e.sourceHandle === handle)
  return hits.length ? hits.map((e) => shortName(e.target)).join(', ') : '—'
}
function shortName(id: string): string {
  for (const prefix of ['skill:', 'agent:', 'goal:', 'type:', 'step:'] as const) {
    if (id.startsWith(prefix)) return id.slice(prefix.length)
  }
  return id
}

function readersOf(skillId: string): string[] {
  return edges.value.filter((e) => e.source === skillId).map((e) => shortName(e.target))
}
function writeField(f: Field, value: string): void {
  if (f.bind) setBind(f.bind, value)
  else f.value = value
  // The agent node's planner badge is a snapshot taken when the spec was drawn; keep it in step so an
  // edit shows on the node itself, not only in the inspector.
  if (f.key === 'planner' && selected.value) {
    const planner = value.trim()
    selected.value.data.chips = planner ? [planner] : ['agent']
  }
  state.dirty = true
}

function openImprove(f: Field): void {
  improveField.value = f
  improveOpen.value = true
}

// Accepting fills the field in place; the sync on save carries the edit into the spec.
function onImproveAccept(text: string): void {
  const f = improveField.value
  if (f === null) return
  writeField(f, text)
  improveField.value = null
}

function chipsOf(f: Field): string[] {
  return String(f.value ?? '')
    .split(',')
    .map((c) => c.trim())
    .filter(Boolean)
}
function addable(f: Field): string[] {
  const pool = f.resolvesTo === 'skills' ? skills.value.map((s) => s.name) : TOOL_GROUPS
  return pool.filter((o) => !chipsOf(f).includes(o)).sort((a, b) => a.localeCompare(b))
}
function addChip(f: Field, value: string): void {
  f.value = [...chipsOf(f), value].join(', ')
  state.dirty = true
}
function removeChip(f: Field, value: string): void {
  f.value = chipsOf(f)
    .filter((c) => c !== value)
    .join(', ')
  state.dirty = true
}

/** A step's name for the plan row: the id's last segment, which drops both the prefix and an agent namespace. */
function stepName(id: string): string {
  return id.slice(id.lastIndexOf(':') + 1)
}

function runAgent(agent: string): void {
  state.agent = agent
  emit('run')
}
</script>
