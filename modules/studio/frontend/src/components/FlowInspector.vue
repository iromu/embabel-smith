<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  Selection detail for the node the canvas picked, as a floating surface so the graph keeps its
  exact position and zoom behind it. Edits write through setBind, so the same key edited here and
  in the simplified view is the same value.
-->
<template>
  <transition name="pop">
    <aside v-if="selected" class="insp">
      <div class="insp__h">
        <span class="node__glyph"><i class="material-icons">{{ NODE_GLYPH[selected.data.kind as Kind] }}</i></span>
        <b>{{ selected.data.title }}</b>
        <span class="node__kind">{{ selected.data.kind }}</span>
        <button class="ib" aria-label="Close" @click="state.selected = null"><i class="material-icons">close</i></button>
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
                :model-value="f.bind ? bindValue(f.bind) : String(f.value ?? '')"
                :options="f.options ?? []"
                :label="f.label"
                dense
                filled
                dark
                emit-value
                map-options
                @update:model-value="writeField(f, String($event))"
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
                <q-toggle :model-value="Boolean(f.value)" color="positive" dense @update:model-value="f.value = Boolean($event)" />
              </div>
              <q-input
                v-else-if="f.kind === 'area'"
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
          <div class="kv"><span>plan</span><b>{{ planFor(selected.data.title).map(stepName).join(' → ') }}</b></div>
          <button class="cbtn cbtn--go" style="width: 100%; justify-content: center; margin-top: 7px" :disabled="state.running" @click="runAgent(selected.data.title)">
            <i class="material-icons">play_arrow</i> Run {{ selected.data.title }}
          </button>
        </div>

        <div v-if="selected.data.kind === 'skill'" class="insp__sec">
          <span class="eyebrow">Read by</span>
          <div class="insp__list">
            <div v-for="s in readersOf(selected.id)" :key="s" class="kv kv--link"><span>step</span><b>{{ s }}</b></div>
          </div>
          <button class="cbtn" style="width: 100%; justify-content: center; margin-top: 7px" aria-label="Edit this skill's files" @click="skillEditorOpen = true">
            <i class="material-icons">edit_note</i> Edit skill files
          </button>
        </div>

        <div v-if="selected.data.kind === 'type' || selected.data.kind === 'entry'" class="insp__sec">
          <span class="eyebrow">Fields</span>
          <div class="insp__list">
            <div v-for="f in fieldsOf(selected.id)" :key="f.name" class="kv"><span>{{ f.name }}</span><b>{{ f.type }}</b></div>
          </div>
        </div>
      </div>

      <SkillFileEditor
        v-if="selected.data.kind === 'skill'"
        v-model="skillEditorOpen"
        :pack="state.pack"
        :skill="selected.data.title"
      />
    </aside>
  </transition>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { NODE_GLYPH, SKILLS, shortTypeName, TOOL_GROUPS, TYPES } from '../workspace/model'
import { bindValue, edges, findNode, planFor, setBind, state } from '../composables/useWorkspace'
import type { Field, Kind } from '../workspace/model'
import SkillFileEditor from './SkillFileEditor.vue'

const emit = defineEmits<{ run: [] }>()

const selected = computed(() => findNode(state.selected))
// The skill-file editor opens from the skill section; it edits the selected skill's stored files.
const skillEditorOpen = ref(false)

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
function fieldsOf(typeId: string): Array<{ name: string; type: string }> {
  // The id can carry an FQN — the entry node keeps the name the pack wrote — so look up by short name.
  const info = TYPES[shortTypeName(typeId.replace('type:', ''))]
  return info ? info.fields.map((f) => ({ name: f.split(':')[0], type: f.split(':')[1].trim() })) : []
}

function writeField(f: Field, value: string): void {
  if (f.bind) setBind(f.bind, value)
  else f.value = value
  state.dirty = true
}

function chipsOf(f: Field): string[] {
  return String(f.value ?? '')
    .split(',')
    .map((c) => c.trim())
    .filter(Boolean)
}
function addable(f: Field): string[] {
  const pool = f.resolvesTo === 'skills' ? Object.keys(SKILLS) : TOOL_GROUPS
  return pool.filter((o) => !chipsOf(f).includes(o))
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

function stepName(id: string): string {
  return id.replace('step:', '')
}

function runAgent(agent: string): void {
  state.agent = agent
  emit('run')
}
</script>
