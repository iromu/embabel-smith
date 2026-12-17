<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <q-page class="page--surface">
    <div class="pane-stack pane--surface">
      <PageHeader
        icon="account_tree"
        title="Author a process"
        description="Describe a business process (or point at its documents), generate the GOAP flow, edit it, simulate a run, and publish a pack."
      />

      <!-- The flow graph is the surface: it fills this region and everything else opens over it,
           so reaching an input never moves the work. -->
      <div class="studio-region" data-test="pw-region">
      <!-- 1. Blueprint input -->
      <SectionCard
        v-show="panel === 'blueprint'"
        class="studio-panel"
        title="Blueprint"
        icon="description"
        data-test="pw-panel-blueprint"
      >
        <template #actions>
          <q-btn
            dense
            flat
            round
            size="sm"
            icon="close"
            aria-label="Close the blueprint panel"
            @click="panel = null"
            data-test="pw-panel-blueprint-close"
          />
        </template>
        <div class="row q-col-gutter-md items-start">
          <div class="col-auto">
            <q-select
              v-model="sourceKind"
              :options="sourceKinds"
              label="Source"
              outlined
              style="width: 180px"
              data-test="pw-source-kind"
            />
          </div>
          <div class="col-auto">
            <q-select
              v-model="technique"
              :options="techniqueOptions"
              label="Generation technique"
              outlined
              style="width: 210px"
              data-test="pw-technique"
            />
          </div>
          <div class="col-auto">
            <ModelSelect v-model="selectedModel" data-test="pw-model" />
          </div>
          <div class="col" style="min-width: 280px">
            <q-input
              v-if="sourceKind === 'path'"
              v-model="pathInput"
              label="Business-process docs (server path)"
              placeholder="/path/to/docs"
              outlined
              data-test="pw-path"
            />
            <q-input
              v-else-if="sourceKind === 'url'"
              v-model="urlInput"
              label="Repository URL"
              outlined
              data-test="pw-url"
            />
            <div v-else-if="sourceKind === 'upload'" data-test="pw-upload-zone">
              <div class="row q-gutter-sm items-center">
                <q-btn
                  label="Pick files"
                  icon="attach_file"
                  outline
                  :loading="uploading"
                  @click="filesRef?.click()"
                  data-test="pw-upload-files"
                />
                <q-btn
                  label="Pick folder"
                  icon="folder_open"
                  outline
                  :loading="uploading"
                  @click="folderRef?.click()"
                  data-test="pw-upload-folder"
                />
              </div>
              <!-- The browser owns the pickers: `webkitdirectory` is what makes a folder pick arrive
                   with its files' paths, so a nested document keeps its place in the upload. -->
              <input
                ref="filesRef"
                type="file"
                multiple
                accept=".md,.markdown,.txt"
                class="pw-upload-input"
                data-test="pw-upload-files-input"
                @change="onDocsPicked"
              />
              <input
                ref="folderRef"
                type="file"
                webkitdirectory
                class="pw-upload-input"
                data-test="pw-upload-folder-input"
                @change="onDocsPicked"
              />
              <div
                v-if="rejectedDocs.length > 0"
                class="text-negative text-caption q-mt-xs"
                data-test="pw-upload-rejected"
              >
                Set aside:
                <span v-for="r in rejectedDocs" :key="r.name">{{ r.name }} ({{ r.reason }}) </span>
              </div>
            </div>
            <q-input
              v-else
              v-model="textInput"
              label="Process description"
              type="textarea"
              autogrow
              outlined
              data-test="pw-text"
            />
          </div>
          <div class="col-auto">
            <div class="row q-gutter-sm items-center">
              <q-checkbox v-model="autoGenerate" label="Auto" dense data-test="pw-auto" />
              <q-btn
                label="Load docs"
                icon="folder_open"
                outline
                :disable="!sourceReady"
                :loading="loading"
                @click="doLoad"
                data-test="pw-load"
              />
              <q-btn
                label="Extract process"
                icon="summarize"
                outline
                :disable="!sourceReady"
                :loading="extracting"
                @click="doExtract"
                data-test="pw-extract"
              />
              <q-btn
                label="Generate flow"
                icon="auto_awesome"
                color="primary"
                :loading="generating"
                @click="doGenerate"
                data-test="pw-generate"
              />
            </div>
          </div>
        </div>

        <div v-if="loadError" class="text-negative text-caption q-mt-sm" data-test="pw-load-error">
          {{ loadError }}
        </div>
        <q-expansion-item
          v-if="discovered && discovered.docs"
          class="q-mt-sm"
          icon="description"
          label="Loaded documents"
          expanded
          dense
          data-test="pw-docs"
        >
          <div class="row q-gutter-xs q-wrap">
            <q-badge v-for="(body, name) in discovered.docs" :key="name" color="primary" class="q-mb-xs">
              {{ name }} ({{ body.length }} chars)
            </q-badge>
          </div>
          <div class="text-caption text-grey-6 q-mt-xs">
            from {{ discovered.sourceType }}: {{ discovered.location }}
          </div>
        </q-expansion-item>

        <div v-if="extractError" class="text-negative text-caption q-mt-sm" data-test="pw-extract-error">
          {{ extractError }}
        </div>
        <q-expansion-item
          v-if="extracted"
          class="q-mt-sm"
          icon="summarize"
          label="Extracted process (used as the generation blueprint)"
          expanded
          dense
          data-test="pw-extracted"
        >
          <div class="text-caption" style="white-space: pre-wrap; max-height: 320px; overflow: auto" data-test="pw-extracted-body">
            {{ extracted }}
          </div>
        </q-expansion-item>
      </SectionCard>

      <!-- 2. Progress -->
      <div class="pw-progress studio-strip row q-gutter-sm items-center no-wrap">
        <template v-for="(stage, i) in stages" :key="stage.key">
          <q-badge
            :color="stage.color"
            :label="stage.label"
            :outline="stage.state === 'pending'"
          />
          <q-icon
            v-if="i < stages.length - 1"
            name="chevron_right"
            size="14px"
            class="text-grey-5"
          />
        </template>
        <span class="pw-progress-spacer" />
        <ModelRunTimer />
      </div>

      <WorkspaceShell
        ref="shell"
        :rail="shellRail"
        :open="shellOpen"
        @update:rail="setRail"
        @update:open="setShellOpen"
      >
        <template #stage>
          <!-- 3. Flow graph — the surface -->
          <SectionCard class="studio-surface" title="Flow graph" icon="account_tree">
            <template #actions>
              <div class="row items-center q-gutter-sm">
                <q-btn
                  v-if="nodes.length"
                  label="Fit view"
                  outline
                  icon="fit_screen"
                  @click="doFitView"
                  data-test="pw-fit"
                />
                <q-btn
                  v-if="nodes.length"
                  label="Rearrange view"
                  outline
                  icon="grid_view"
                  @click="doRearrange"
                  data-test="pw-rearrange"
                />
              </div>
            </template>
            <div class="pw-canvas-host" ref="canvasHost" tabindex="-1" data-test="pw-canvas">
              <div
                class="pw-canvas"
                :class="{ 'studio-canvas--max': maximised }"
                @dragover.prevent="onDragOver"
                @drop="onDrop"
              >
                <!-- The ground is a layer under the flow, not a background on it: it pans with the
                     viewport and scales with the zoom, so the surface reads as infinite rather than as a
                     tile that runs out. -->
                <div
                  class="studio-grid"
                  :data-grain="grain ? '1' : '0'"
                  :style="groundStyle"
                  data-test="pw-ground"
                ></div>
                <div class="studio-canvas-tools">
                  <q-btn
                    dense
                    flat
                    round
                    size="sm"
                    :icon="grain ? 'grid_on' : 'grid_4x4'"
                    aria-label="Toggle grid"
                    :aria-pressed="grain"
                    @click="grain = !grain"
                    data-test="pw-grid"
                  />
                  <q-btn
                    dense
                    flat
                    round
                    size="sm"
                    :icon="maximised ? 'fullscreen_exit' : 'fullscreen'"
                    :aria-label="maximised ? 'Restore canvas size' : 'Maximise canvas'"
                    :aria-pressed="maximised"
                    @click="setMaximised(!maximised)"
                    data-test="pw-maximise"
                  />
                </div>
                <VueFlow
                    v-model:nodes="nodes"
                    :edges="renderedEdges"
                    :is-valid-connection="onValidConnection"
                    :nodes-draggable="true"
                    :delete-key-code="null"
                    :min-zoom="0.2"
                    :max-zoom="2"
                    @connect="onConnect"
                    @node-click="onNodeClick"
                    @pane-click="clearFocus"
                  >
                    <template #node-step="props">
                      <div
                        class="compose-node node compose-node--step"
                        :class="{ 'compose-node--sim': simStatus((props.data as ComposeStep).name) }"
                        :data-state="simStatus((props.data as ComposeStep).name) || null"
                        data-kind="step"
                        :style="{
                          ...stepBoxStyle(props.id),
                          '--cat': stepCategory(props.id),
                          '--prog': progWidth(simStatus((props.data as ComposeStep).name)),
                        }"
                      >
                        <span
                          v-if="badgeText(simStatus((props.data as ComposeStep).name))"
                          class="node__badge"
                          >{{ badgeText(simStatus((props.data as ComposeStep).name)) }}</span
                        >
                        <div class="clip">
                          <div class="node__top"></div>
                          <div class="node__head">
                            <span class="node__glyph"><i class="material-icons">bolt</i></span>
                            <b>{{ (props.data as ComposeStep).name }}</b>
                            <span class="node__kind">Step</span>
                          </div>
                          <div class="node__body">
                            <div
                              v-for="(t, i) in (props.data as ComposeStep).inputTypeNames"
                              :key="'in-' + t"
                              class="node__row"
                            >
                              <Handle
                                type="target"
                                :position="Position.Left"
                                :id="'in:' + t"
                                :style="handleSlot(i, (props.data as ComposeStep).inputTypeNames)"
                              />
                              <label>{{ t }}</label>
                            </div>
                            <div class="node__out">
                              <Handle
                                type="source"
                                :position="Position.Right"
                                :id="'out:' + (props.data as ComposeStep).outputTypeName"
                              />
                              <span>{{ (props.data as ComposeStep).outputTypeName }}</span>
                            </div>
                          </div>
                          <div class="node__prog"><i></i></div>
                        </div>
                      </div>
                    </template>
                    <template #node-goal="props">
                      <div
                        class="compose-node node compose-node--goal"
                        data-kind="goal"
                        style="--cat: var(--k-goal)"
                      >
                        <div class="clip">
                          <div class="node__top"></div>
                          <div class="node__head">
                            <span class="node__glyph"><i class="material-icons">flag</i></span>
                            <b>{{ (props.data as ComposeGoal).name }}</b>
                            <span class="node__kind">Goal</span>
                          </div>
                          <div class="node__body">
                            <div class="node__row">
                              <Handle
                                type="target"
                                :position="Position.Left"
                                :id="'in:' + (props.data as ComposeGoal).outputTypeName"
                              />
                              <label>{{ (props.data as ComposeGoal).outputTypeName }}</label>
                            </div>
                          </div>
                        </div>
                      </div>
                    </template>
                  </VueFlow>

                <!-- Zoom lives on the surface, not in the card head: the control belongs with the thing it
                     moves. The readout is the viewport's own zoom, so it says what the canvas is at. -->
                <div class="studio-zoom studio-canvas-tools" data-test="pw-zoom">
                  <button class="cbtn cbtn--sq" aria-label="Zoom out" @click="doZoomOut">
                    <i class="material-icons">remove</i>
                  </button>
                  <b>{{ zoomPct }}%</b>
                  <button class="cbtn cbtn--sq" aria-label="Zoom in" @click="doZoomIn">
                    <i class="material-icons">add</i>
                  </button>
                </div>

                <div v-if="selected" class="studio-legend" data-test="pw-legend">
                  <span
                    v-for="l in LEGEND"
                    :key="l.kind"
                    class="studio-legend__i"
                    :style="{ color: l.color }"
                  >
                    <i :style="{ background: l.color }"></i>{{ l.label }}
                  </span>
                </div>
                </div>
                <EmptyState
                  v-if="nodes.length === 0"
                  icon="account_tree"
                  title="No flow yet"
                  hint="Generate a flow from your blueprint to see the GOAP graph here."
                  data-test="pw-empty"
                />

                <!-- The inspector floats over the flow rather than under it, so selecting a box never moves
                     the work; the canvas clips it, and its own body scrolls when it outgrows the room. -->
                <aside
                  v-if="selected"
                  class="pw-inspector"
                  :class="{ 'pw-inspector--wide': panel !== null }"
                  data-test="pw-inspector"
                >
                  <div class="pw-inspector__head row items-center no-wrap">
                    <span class="pw-inspector__kind">{{ kindLabel }}</span>
                    <span class="pw-inspector__title ellipsis">{{ selectedName }}</span>
                    <q-space />
                    <q-btn
                      dense
                      flat
                      round
                      size="sm"
                      icon="close"
                      aria-label="Close the inspector"
                      @click="clearFocus"
                      data-test="pw-inspector-close"
                    />
                  </div>
                  <q-separator />
                  <q-scroll-area class="pw-inspector__body">
                    <div class="pw-insp-section">
                      <div class="section-label">Detail</div>
                      <q-input
                        v-model="detailName"
                        label="Name"
                        dense
                        filled
                        dark
                        data-test="pw-step-name"
                      />
                      <q-input
                        v-model="detailDescription"
                        label="Description"
                        dense
                        filled
                        dark
                        class="q-mt-xs"
                        data-test="pw-step-description"
                      />
                      <q-input
                        v-model="detailOutputType"
                        label="Output type"
                        dense
                        filled
                        dark
                        class="q-mt-xs"
                        data-test="pw-step-output"
                      />
                    </div>

                    <q-separator class="pw-insp-rule" />

                    <div class="pw-insp-section">
                      <div class="section-label">Wiring</div>
                      <div class="row q-col-gutter-md">
                        <div class="col-6">
                          <div class="pw-insp-eyebrow">Consumes</div>
                          <div class="q-mt-xs">
                            <div v-for="w in inputWiring" :key="'c-' + w.type">
                              <q-chip
                                dense
                                :outline="!w.produced"
                                :color="w.produced ? undefined : 'negative'"
                                :removable="isStep"
                                :aria-label="`Remove the ${w.type} input`"
                                class="pw-insp-chip"
                                @remove="removeInputType(w.type)"
                                @click.stop
                              >
                                {{ w.type }}
                              </q-chip>
                              <div v-for="src in w.producers" :key="src" class="pw-insp-ref text-grey-6">
                                ← {{ src }}
                              </div>
                              <div v-if="!w.produced" class="pw-insp-ref text-negative">← nothing</div>
                            </div>
                            <div v-if="inputWiring.length === 0" class="pw-insp-none">no inputs</div>
                          </div>
                          <div class="row q-gutter-xs q-mt-xs">
                            <q-input
                              v-model="newInputType"
                              label="Add input type"
                              dense
                              filled
                              dark
                              style="flex: 1"
                              data-test="pw-step-input"
                            />
                            <q-btn
                              label="Add"
                              dense
                              flat
                              icon="add"
                              @click="addInputType"
                              data-test="pw-step-input-add"
                            />
                          </div>
                        </div>
                        <div class="col-6">
                          <div class="pw-insp-eyebrow">Produces</div>
                          <div class="q-mt-xs">
                            <q-chip dense color="primary" class="pw-insp-chip">{{ outputType }}</q-chip>
                            <div v-for="dst in consumers" :key="'x-' + dst" class="pw-insp-ref text-grey-6">
                              → {{ dst }}
                            </div>
                            <div v-if="consumers.length === 0" class="pw-insp-ref text-grey-6">→ nothing</div>
                          </div>
                        </div>
                      </div>
                    </div>

                    <template v-if="isStep">
                      <q-separator class="pw-insp-rule" />

                      <div class="pw-insp-section">
                        <div class="section-label">Edit</div>
                        <q-input
                          v-model="stepData!.prompt"
                          label="Prompt (Jinja2)"
                          type="textarea"
                          autogrow
                          dense
                          filled
                          dark
                          data-test="pw-step-prompt"
                        />
                        <div class="pw-insp-eyebrow q-mt-sm">Tool groups</div>
                        <div class="row items-center q-gutter-x-xs q-gutter-y-xs q-mt-xs">
                          <q-chip
                            v-for="(g, i) in stepData!.toolGroups"
                            :key="g + i"
                            dense
                            removable
                            :aria-label="`Remove the ${g} tool group`"
                            class="pw-insp-chip"
                            @remove="removeToolGroup(i)"
                            @click.stop
                          >
                            {{ g }}
                          </q-chip>
                          <span v-if="stepData!.toolGroups.length === 0" class="pw-insp-none">none</span>
                          <q-input
                            v-model="newToolGroup"
                            label="Add"
                            dense
                            filled
                            dark
                            style="width: 96px"
                            data-test="pw-step-toolgroup"
                            @keyup.enter="addToolGroup"
                          />
                          <q-btn
                            dense
                            flat
                            round
                            size="sm"
                            icon="add"
                            aria-label="Add tool group"
                            @click="addToolGroup"
                            data-test="pw-step-toolgroup-add"
                          />
                        </div>
                      </div>

                      <q-separator class="pw-insp-rule" />

                      <div class="pw-insp-section">
                        <div class="section-label">Run</div>
                        <div class="row items-center q-gutter-sm">
                          <q-btn
                            label="Simulate run"
                            icon="play_arrow"
                            dense
                            flat
                            :loading="simulating"
                            @click="doSimulate"
                            data-test="pw-inspector-simulate"
                          />
                          <q-badge
                            v-if="selectedSimStatus"
                            :color="selectedSimStatus === 'completed' ? 'positive' : 'negative'"
                            :label="selectedSimStatus"
                          />
                          <span
                            v-if="selectedSimDuration !== null"
                            class="text-caption text-grey-5"
                            style="font-variant-numeric: tabular-nums"
                            >{{ selectedSimDuration }}ms</span
                          >
                          <span v-if="!selectedSimStatus" class="pw-insp-none">not run yet</span>
                        </div>
                      </div>
                    </template>
                  </q-scroll-area>
                </aside>
                <div v-else class="pw-no-selection" data-test="pw-no-selection">
                  Select a step or the goal to edit it.
                </div>
                <div v-if="dropNote" class="pw-drop-note" data-test="pw-drop-note">{{ dropNote }}</div>
              </div>

          </SectionCard>
        </template>

        <!-- The rail's panel is the workspace view of this route: what is loaded here, what has run,
             and where the model and trust settings live. The pane's own forms stay mounted beside the
             shell and keep their hooks, so nothing reachable before is unreachable now. -->
        <div class="pw-rail-body">
          <template v-if="shellRail === 'pack'">
            <div class="grp">
              <div class="grp__h">Source</div>
              <div class="kv">
                <span>{{ sourceKindLabel }}</span>
                <b>{{ sourceLocation || 'not set' }}</b>
              </div>
              <div v-if="discovered" class="kv">
                <span>documents</span>
                <b>{{ discoveredCount }} · {{ discovered.sourceType }}</b>
              </div>
              <div v-if="extracted" class="kv">
                <span>extracted process</span>
                <b>{{ extracted.length }} chars</b>
              </div>
            </div>

            <div class="grp">
              <div class="grp__h">Flow model</div>
              <div class="kv"><span>steps</span><b>{{ steps.length }}</b></div>
              <div class="kv"><span>goal</span><b>{{ goal ? goal.name : 'none yet' }}</b></div>
              <div data-test="pw-rail-steps">
                <div v-for="s in steps" :key="s.name" class="entry">
                  <span class="entry__sw entry__sw--step"><i class="material-icons">bolt</i></span>
                  <span class="entry__t">
                    <b>{{ s.name }}</b>
                    <span>{{ s.inputTypeNames.join(', ') || 'no inputs' }} → {{ s.outputTypeName }}</span>
                  </span>
                </div>
                <div v-if="steps.length === 0" class="note">
                  No steps yet. Generate a flow from the blueprint to populate the graph.
                </div>
              </div>
            </div>

            <div class="grp">
              <div class="grp__h">Published skills</div>
              <div v-for="s in skills" :key="s.name" class="entry">
                <span class="entry__sw entry__sw--skill"><i class="material-icons">menu_book</i></span>
                <span class="entry__t">
                  <b>{{ s.name }}</b>
                  <span>{{ s.scripts }} scripts · {{ s.description || 'no description' }}</span>
                </span>
              </div>
              <div v-if="skills.length === 0" class="note">
                No published skills to list. Set EMBABEL_SMITH_STUDIO_SKILLS_DIR to a directory of published
                skills.
              </div>
            </div>
          </template>

          <template v-else-if="shellRail === 'runs'">
            <div class="grp">
              <div class="grp__h">Simulated runs</div>
              <div v-if="!simResult" class="note" data-test="pw-rail-no-runs">
                No run recorded in this session. A simulated run reports its plan, per-step duration and
                the goal output here.
              </div>
              <div v-else data-test="pw-rail-run">
                <div class="hist">
                  <span
                    class="hist__i"
                    :style="{ background: simResult.success ? 'var(--p-go-soft)' : 'var(--p-hot-soft)' }"
                  >
                    <q-icon
                      :name="simResult.success ? 'task_alt' : 'report'"
                      size="20px"
                      :color="simResult.success ? 'positive' : 'negative'"
                      style="margin-top: 13px"
                    />
                  </span>
                  <span class="hist__m">
                    <p>{{ simResult.success ? 'Run succeeded' : 'Run failed' }}</p>
                    <span>{{ simResult.steps.length }} steps</span>
                  </span>
                </div>
                <div v-if="simResult.error" class="text-negative text-caption q-mt-xs">
                  {{ simResult.error }}
                </div>
                <div class="grp grp--nested">
                  <div class="grp__h">Steps</div>
                  <div
                    v-for="(s, i) in simResult.steps"
                    :key="i"
                    class="kv"
                    :class="s.status === 'failed' ? 'text-negative' : ''"
                  >
                    <span>{{ s.name }}</span>
                    <b>{{ s.durationMs }}ms · {{ s.status }}</b>
                  </div>
                </div>
              </div>
            </div>

            <div class="grp">
              <div class="grp__h">Document discoveries</div>
              <div v-for="(d, i) in discoveries" :key="i" class="entry">
                <span class="entry__sw entry__sw--doc"><i class="material-icons">folder_open</i></span>
                <span class="entry__t">
                  <b class="ellipsis">{{ d.location }}</b>
                  <span>{{ d.sourceType }} · {{ d.docCount }} docs</span>
                </span>
              </div>
              <div v-if="discoveries.length === 0" class="note">No discoveries recorded yet.</div>
            </div>
          </template>

          <template v-else>
            <div class="grp">
              <div class="grp__h">Model layer</div>
              <div class="kv"><span>generation</span><b>{{ techniqueLabel }}</b></div>
              <div class="kv"><span>model</span><b>{{ selectedModel || 'endpoint default' }}</b></div>
              <div class="note">
                The endpoint, its roles and the storage settings live under the studio's Settings
                rail button, configured once for every pane.
              </div>
            </div>

            <div class="grp">
              <div class="grp__h">Trust</div>
              <div class="note">
                Which tool groups a run may call is set by the trust tier, shared with the other panes.
              </div>
              <router-link to="/trust" class="pw-rail-link" data-test="pw-rail-trust">
                <span class="entry__sw entry__sw--link"><i class="material-icons">shield</i></span>
                <span class="entry__t">
                  <b>Trust tier</b>
                  <span>which tool groups an agent may call</span>
                </span>
                <i class="material-icons entry__go">near_me</i>
              </router-link>
            </div>
          </template>
        </div>

        <template #footer>
          <div class="kv" data-test="pw-rail-foot">
            <span>graph</span>
            <b>{{ nodes.length }} nodes · {{ edges.length }} links</b>
          </div>
        </template>

        <template #rail-foot>
          <button
            class="studio-rail__b"
            aria-label="Simulate and publish"
            data-test="pw-rail-publish"
            @click="openPanel('publish')"
          >
            <i class="material-icons">play_arrow</i>
            <q-tooltip anchor="center right" self="center left" :offset="[10, 0]">
              Simulate and publish
            </q-tooltip>
          </button>
        </template>
      </WorkspaceShell>

      <!-- 4. Simulate + Publish — a panel opened over the surface -->
      <SectionCard
        v-show="panel === 'publish'"
        class="studio-panel studio-panel--wide"
        title="Simulate &amp; publish"
        icon="play_arrow"
        data-test="pw-panel-publish"
      >
        <template #actions>
          <q-btn
            dense
            flat
            round
            size="sm"
            icon="close"
            aria-label="Close the publish panel"
            @click="panel = null"
            data-test="pw-panel-publish-close"
          />
        </template>
        <div class="row q-col-gutter-md items-center">
          <div class="col" style="min-width: 280px; flex: 1">
            <q-input
              v-model="simInput"
              label="Sample input (bound to UserInput)"
              :placeholder="simPlaceholder"
              outlined
              data-test="pw-sim-input"
            />
          </div>
          <div class="col-auto">
            <q-btn
              label="Simulate run"
              icon="play_arrow"
              outline
              :disable="nodes.length === 0"
              :loading="simulating"
              @click="doSimulate"
              data-test="pw-simulate"
            />
          </div>
        </div>

        <div v-if="simResult" class="q-mt-md" data-test="pw-sim-result">
          <div class="row q-gutter-sm items-center">
            <q-badge :color="simResult.success ? 'positive' : 'negative'" :label="simResult.success ? 'succeeded' : 'failed'" />
            <span v-if="simResult.error" class="text-negative text-caption">{{ simResult.error }}</span>
          </div>
          <div v-if="simResult.steps.length > 0" class="q-mt-sm">
            <div
              v-for="(s, i) in simResult.steps"
              :key="i"
              class="row items-center no-wrap q-py-xs"
              :class="s.status === 'failed' ? 'text-negative' : 'text-grey-7'"
            >
              <q-icon :name="s.status === 'completed' ? 'check_circle' : 'cancel'" size="16px" class="q-mr-sm" />
              <span class="text-caption" style="width: 220px">{{ s.name }}</span>
              <span class="text-caption text-grey-5 q-mr-sm">{{ s.durationMs }}ms</span>
              <span class="text-caption ellipsis" style="flex: 1">{{ s.outputExcerpt }}</span>
            </div>
          </div>
          <div v-if="simResult.output" class="q-mt-sm text-caption">
            <div class="text-grey-6">Goal output:</div>
            <div style="white-space: pre-wrap">{{ simResult.output }}</div>
          </div>
        </div>

        <div class="section-label q-mt-md">Publish</div>
        <div class="row q-col-gutter-md items-center no-wrap">
          <div class="col-auto">
            <q-select
              v-model="publishSource"
              label="Publish to (source)"
              outlined
              :options="sourceOptions"
              style="width: 280px"
              data-test="pw-source"
            />
          </div>
          <div class="col-auto">
            <q-checkbox v-model="overwrite" label="Overwrite" dense />
          </div>
          <div class="col-auto">
            <q-btn
              label="Save"
              icon="save"
              outline
              :disable="nodes.length === 0"
              @click="doSave"
              data-test="pw-save"
            />
          </div>
          <div class="col-auto">
            <q-btn
              label="Publish pack"
              icon="upload"
              color="primary"
              :disable="nodes.length === 0"
              @click="doPublish"
              data-test="pw-publish"
            />
          </div>
        </div>
        <div v-if="publishError" class="text-negative text-caption q-mt-sm" data-test="pw-publish-error">
          {{ publishError }}
        </div>
        <div v-else-if="publishResult" class="text-positive text-caption q-mt-sm" data-test="pw-published">
          Published pack '{{ publishResult.packName }}' (goal '{{ publishResult.goal }}') to
          {{ publishResult.published?.location }}
        </div>
        <div v-if="saveError" class="text-negative text-caption q-mt-sm" data-test="pw-save-error">
          {{ saveError }}
        </div>
        <div v-else-if="saveResult" class="text-positive text-caption q-mt-sm" data-test="pw-saved">
          Saved pack '{{ saveResult }}' to the studio library.
        </div>

        <div class="section-label q-mt-md">Library</div>
        <div class="row q-col-gutter-lg" data-test="pw-library">
          <div class="col">
            <div class="text-caption text-grey-7 q-mb-xs">Saved packs</div>
            <div v-if="storedPacks.length === 0" class="text-grey-6 text-caption">No saved packs yet.</div>
            <div
              v-for="p in storedPacks"
              :key="p.name"
              class="row items-center no-wrap q-py-xs pw-lib-row"
              data-test="pw-saved-pack"
            >
              <q-icon name="inventory_2" size="16px" class="q-mr-sm text-grey-6" />
              <div class="col">
                <div class="text-caption">{{ p.name }} <span class="text-grey-6">· {{ p.steps }} steps</span></div>
                <div class="text-caption text-grey-6 ellipsis">{{ p.goal }}</div>
              </div>
              <q-btn
                label="Load"
                dense
                size="sm"
                outline
                icon="input"
                @click="doLoadStored(p.name)"
                data-test="pw-load-stored"
              />
              <q-btn
                label="Download"
                dense
                size="sm"
                outline
                icon="download"
                @click="doDownload(p.name)"
                data-test="pw-download-stored"
              />
            </div>
          </div>
          <div class="col">
            <div class="text-caption text-grey-7 q-mb-xs">Recent discoveries</div>
            <div v-if="discoveries.length === 0" class="text-grey-6 text-caption">
              No discoveries recorded yet.
            </div>
            <div
              v-for="(d, i) in discoveries"
              :key="i"
              class="row items-center no-wrap q-py-xs pw-lib-row"
              data-test="pw-discovery"
            >
              <q-icon name="folder_open" size="16px" class="q-mr-sm text-grey-6" />
              <div class="col">
                <div class="text-caption ellipsis">{{ d.location }}</div>
                <div class="text-caption text-grey-6">{{ d.sourceType }} · {{ d.docCount }} docs</div>
              </div>
            </div>
          </div>
        </div>

        <div class="section-label q-mt-md">Skills</div>
        <div data-test="pw-skills">
          <div v-if="skills.length === 0" class="text-grey-6 text-caption">
            No published skills to list. Set EMBABEL_SMITH_STUDIO_SKILLS_DIR to a directory of published
            skills.
          </div>
          <div
            v-for="s in skills"
            :key="s.name"
            class="row items-center no-wrap q-py-xs pw-lib-row"
            data-test="pw-skill"
          >
            <q-icon name="auto_awesome" size="16px" class="q-mr-sm text-grey-6" />
            <div class="col">
              <div class="text-caption">
                {{ s.name }} <span class="text-grey-6">· {{ s.scripts }} scripts</span>
              </div>
              <div class="text-caption text-grey-6 ellipsis">{{ s.description }}</div>
            </div>
          </div>
        </div>

        <div class="section-label q-mt-md">Import</div>
        <div class="row q-col-gutter-md items-center">
          <div class="col" style="min-width: 280px; flex: 1">
            <q-input
              v-model="importPath"
              label="Pack directory path"
              outlined
              data-test="pw-import-path"
            />
          </div>
          <div class="col-auto">
            <q-btn
              label="Import"
              icon="input"
              outline
              :loading="importing"
              @click="doImport"
              data-test="pw-import"
            />
          </div>
        </div>
        <div v-if="importError" class="text-negative text-caption q-mt-sm" data-test="pw-import-error">
          {{ importError }}
        </div>
        <div v-else-if="importResult" class="text-positive text-caption q-mt-sm" data-test="pw-imported">
          Imported pack '{{ importResult }}'.
        </div>
      </SectionCard>

        <!-- What the surface keeps room for: the two panels, opened over the canvas rather than
             stacked above and below it. -->
        <div class="studio-tabs" data-test="pw-tabs">
          <q-btn
            v-for="t in surfacePanels"
            :key="t.key"
            size="sm"
            dense
            no-caps
            :outline="panel !== t.key"
            :color="panel === t.key ? 'primary' : undefined"
            :icon="t.icon"
            :label="t.label"
            :data-test="`pw-tab-${t.key}`"
            @click="openPanel(t.key)"
          />
        </div>
      </div>
    </div>
  </q-page>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, useTemplateRef, watch } from 'vue'
import { Handle, Position, useVueFlow, VueFlow } from '@vue-flow/core'

import EmptyState from '../components/EmptyState.vue'
import ModelRunTimer from '../components/ModelRunTimer.vue'
import ModelSelect from '../components/ModelSelect.vue'
import PageHeader from '../components/PageHeader.vue'
import SectionCard from '../components/SectionCard.vue'
import WorkspaceShell, { type RailId } from '../components/WorkspaceShell.vue'
import {
  compose,
  discover,
  downloadPackZip,
  extract,
  generate,
  importPack,
  listDiscoveries,
  listSkills,
  listSources,
  listStoredPacks,
  loadStoredPack,
  savePack,
  simulate,
  uploadDocs,
} from '../api/client'
import { isModelNotConfigured } from '../api/types'
import { useDropLoad } from '../composables/useDropLoad'
import type {
  ComposeResponse,
  DiscoveryRecord,
  DiscoverResponse,
  GenerateRequest,
  RejectedDoc,
  SimulateResponse,
  SkillInfo,
  SourceInfo,
  StoredPackInfo,
} from '../api/types'
import { buildDocsUploadForm } from '../workspace/docsUpload'
import {
  assemblePack,
  layoutFlow,
  packToNodes,
  type ComposeGoal,
  type ComposeStep,
} from '../compose/model'
import {
  useCanvasMaximise,
  useCanvasSurface,
  useComposeCanvas,
  useSurfacePanels,
} from '../composables/useComposeCanvas'
import { saveToDisk } from '../composables/usePackFiles'
import { errorMessage } from '../workspace/errors'

const sourceKinds = [
  { label: 'Docs path', value: 'path' },
  { label: 'Repo URL', value: 'url' },
  { label: 'Upload docs', value: 'upload' },
  { label: 'Text', value: 'text' },
]
const sourceKind = ref<'path' | 'url' | 'upload' | 'text'>('path')
const techniqueOptions = [
  { label: 'Single-shot', value: 'single-shot' },
  { label: 'Embabel NL compiler', value: 'embabel' },
]
const technique = ref<'single-shot' | 'embabel'>('single-shot')
const selectedModel = ref<string>()
const pathInput = ref('')
const urlInput = ref('')
const textInput = ref('')
const uploading = ref(false)
const uploadedDocsPath = ref<string | null>(null)
const rejectedDocs = ref<RejectedDoc[]>([])
const filesRef = useTemplateRef<HTMLInputElement>('filesRef')
const folderRef = useTemplateRef<HTMLInputElement>('folderRef')
const autoGenerate = ref(false)
const loading = ref(false)
const discovered = ref<DiscoverResponse | null>(null)
const loadError = ref<string | null>(null)
const extracting = ref(false)
const extractError = ref<string | null>(null)
const extracted = ref<string | null>(null)

const generating = ref(false)
const genError = ref<string | null>(null)

const nodes = ref<any[]>([])
const edges = ref<any[]>([])
const selected = ref<any>(null)
const { fitView, nodes: flowNodes, viewport, zoomIn, zoomOut } = useVueFlow()

async function doFitView(): Promise<void> {
  await fitView({ padding: 0.12, duration: 300 })
}

/** The readout is the live zoom, so it says what the canvas is at rather than what was last clicked. */
const zoomPct = computed(() => Math.round((viewport.value?.zoom ?? 1) * 100))

function doZoomIn(): void {
  void zoomIn()
}

function doZoomOut(): void {
  void zoomOut()
}

const { panel, openPanel } = useSurfacePanels()
const surfacePanels = [
  { key: 'blueprint', label: 'Blueprint', icon: 'description' },
  { key: 'publish', label: 'Simulate & publish', icon: 'play_arrow' },
]

/**
 * The shell's rail state, owned here rather than inside the component so the pane keeps deciding what
 * its own Escape closes. The shell answers an Escape that reaches its root; a focused node is the
 * innermost thing and answers the key first, which is why the pane keeps its own listener too.
 */
const shellRail = ref<RailId>('pack')
const shellOpen = ref(false)

function setRail(rail: RailId): void {
  shellRail.value = rail
}

function setShellOpen(open: boolean): void {
  shellOpen.value = open
}

// The shell closes only on an Escape whose focus sits on its own root, so opening a panel moves focus there.
const shell = ref<{ $el: HTMLElement } | null>(null)

watch(shellOpen, (open) => {
  const el = shell.value?.$el
  if (open && el && typeof el.focus === 'function') el.focus({ preventScroll: true })
})

/** Focus returns here once the panel is gone — the surface the user was working on. */
const canvasHost = ref<HTMLElement | null>(null)

/** Labels for the rail's readouts, taken from the option lists the blueprint form already offers. */
const sourceKindLabel = computed(
  () => sourceKinds.find((k) => k.value === sourceKind.value)?.label ?? sourceKind.value,
)
const techniqueLabel = computed(
  () => techniqueOptions.find((t) => t.value === technique.value)?.label ?? technique.value,
)
/** Where this workspace reads its documents from — whichever source mode is selected. */
const sourceLocation = computed(() =>
  sourceKind.value === 'path'
    ? pathInput.value
    : sourceKind.value === 'url'
      ? urlInput.value
      : sourceKind.value === 'upload'
        ? (uploadedDocsPath.value ?? '')
        : textInput.value,
)
/** Whether the selected source can be read yet: an upload waits for its files to arrive. */
const sourceReady = computed(() =>
  sourceKind.value === 'text' ? false : sourceKind.value === 'upload' ? !!uploadedDocsPath.value : true,
)
const discoveredCount = computed(() => Object.keys(discovered.value?.docs ?? {}).length)

const { maximised, refit: refitAfterResize, setMaximised } = useCanvasMaximise()

// A dragged window fires a resize per frame; one fit when the drag settles beats an animation per frame.
let refitTimer: ReturnType<typeof setTimeout> | undefined
function onRegionResize(): void {
  clearTimeout(refitTimer)
  refitTimer = setTimeout(refitAfterResize, 120)
}

// Escape is the dismissal a floating surface is expected to answer to; the buttons stay for pointer
// users and for the case where focus sits inside the canvas. It closes the innermost thing first —
// the inspector while a node is focused, otherwise the panel it was opened from. The listener
// registration itself is shared with the compose pane (useCanvasSurface); its meaning stays here.
useCanvasSurface({ onEscape, onResize: onRegionResize })
onUnmounted(() => {
  clearTimeout(refitTimer)
  clearTimeout(dropNoteTimer)
})
function onEscape(e: KeyboardEvent): void {
  if (e.key !== 'Escape') return
  if (selected.value) {
    selected.value = null
    return
  }
  panel.value = null
  setMaximised(false)
}

function doRearrange(): void {
  const positions = layoutFlow(nodes.value, edges.value)
  nodes.value = nodes.value.map((n: any) => ({ ...n, position: positions[n.id] ?? n.position }))
  void doFitView()
}

/**
 * Vue Flow measures node dimensions asynchronously after mount; fitting before that is a no-op.
 * Poll the flow's nodes until every one is measured, then fit (with a bounded fallback).
 */
function fitWhenMeasured(): void {
  let tries = 0
  const check = (): void => {
    const ns = (flowNodes.value ?? []) as { measured?: { width?: number } }[]
    const ready = ns.length > 0 && ns.every((n) => (n.measured?.width ?? 0) > 0)
    if (ready || ++tries > 60) {
      void doFitView()
      return
    }
    requestAnimationFrame(check)
  }
  requestAnimationFrame(check)
}

/**
 * The ground under the flow. Vue Flow's own viewport transform is what moves the nodes, so reading it
 * back and folding it into the wash's background-position makes the two move together; scaling the dot
 * pitch with the zoom keeps the grain at one apparent size however far out the graph is viewed.
 */
const GROUND_PITCH = 28
const groundStyle = computed(() => {
  const z = viewport.value?.zoom ?? 1
  return {
    backgroundPosition: `0 0, ${viewport.value?.x ?? 0}px ${viewport.value?.y ?? 0}px`,
    backgroundSize: `100% 100%, ${Math.round(GROUND_PITCH * z)}px ${Math.round(GROUND_PITCH * z)}px`,
  }
})

/** Which of the two grounds is showing: dots, or the ruled grid the toggle swaps to. */
const grain = ref(false)

/**
 * What each port colour on this canvas means. Both ends of every edge are a domain type here — the
 * handles carry the type name — so the legend names the one kind the surface actually draws rather
 * than inventing kinds it does not have.
 */
const LEGEND = [{ label: 'Domain type', kind: 'type', color: 'var(--t-any)' }]

const goalNode = computed(() => (nodes.value as any[]).find((n) => n.type === 'goal') ?? null)
const goal = computed<ComposeGoal | null>(() =>
  goalNode.value ? (goalNode.value.data as ComposeGoal) : null,
)
const steps = computed<ComposeStep[]>(() =>
  (nodes.value as any[]).filter((n) => n.type === 'step').map((n) => n.data as ComposeStep),
)
const stepData = computed<ComposeStep | null>(() =>
  selected.value?.type === 'step' ? (selected.value.data as ComposeStep) : null,
)
const goalData = computed<ComposeGoal | null>(() =>
  selected.value?.type === 'goal' ? (selected.value.data as ComposeGoal) : null,
)

// The inspector edits whichever node is focused. Both node kinds carry name/description/output type,
// so the Detail section binds three write-through props rather than one record: a computed object
// would be re-derived on every keystroke, and Vue's template narrowing does not reach through it.
const isStep = computed(() => stepData.value !== null)
const detailModel = computed<ComposeStep | ComposeGoal | null>(() => stepData.value ?? goalData.value)
const kindLabel = computed(() => (isStep.value ? 'Step' : 'Goal'))
const selectedName = computed(() => detailModel.value?.name ?? '')
const outputType = computed(() => detailModel.value?.outputTypeName ?? '')

function field<K extends keyof ComposeStep & keyof ComposeGoal>(key: K) {
  return computed({
    get: () => detailModel.value?.[key] ?? '',
    set: (value: string) => {
      const data = detailModel.value
      if (data) (data[key] as string) = value
    },
  })
}
const detailName = field('name')
const detailDescription = field('description')
const detailOutputType = field('outputTypeName')

/**
 * Who feeds each of the focused node's inputs, read off the drawn edges where they exist and off the
 * type names otherwise. Edges are only a visual aid here — the type names are what GOAP plans with —
 * so an input with no edge still reports its producer rather than reading as unwired.
 */
const inputWiring = computed<{ type: string; produced: boolean; producers: string[] }[]>(() => {
  const data = detailModel.value
  if (!data) return []
  const ins = isStep.value ? (data as ComposeStep).inputTypeNames : []
  const id = selected.value?.id
  return ins.map((type) => {
    const viaEdges = nodes.value
      .filter(
        (n: any) =>
          n.id !== id &&
          edges.value.some(
            (e: any) => e.target === id && e.targetHandle === `in:${type}` && e.source === n.id,
          ),
      )
      .map(labelOf)
    const byType = nodes.value
      .filter((n: any) => n.id !== id && n.data?.outputTypeName === type)
      .map(labelOf)
    const producers = viaEdges.length > 0 ? viaEdges : byType
    return { type, produced: producers.length > 0, producers }
  })
})

/** Which steps take the focused node's output, including the goal. */
const consumers = computed<string[]>(() => {
  const data = detailModel.value
  if (!data || !outputType.value) return []
  const id = selected.value?.id
  return nodes.value
    .filter(
      (n: any) =>
        n.id !== id &&
        (n.type === 'goal'
          ? n.data?.outputTypeName === outputType.value
          : (n.data?.inputTypeNames ?? []).includes(outputType.value)),
    )
    .map(labelOf)
})

function labelOf(n: any): string {
  return n.type === 'goal' ? `${n.data?.name ?? n.id} (goal)` : n.data?.name ?? n.id
}

const newToolGroup = ref('')
function addToolGroup() {
  const g = newToolGroup.value.trim()
  const data = stepData.value
  if (!g || !data) return
  if (!data.toolGroups.includes(g)) data.toolGroups.push(g)
  newToolGroup.value = ''
}
function removeToolGroup(index: number) {
  stepData.value?.toolGroups.splice(index, 1)
}

// ---- Shared canvas mechanics (edge coloring, card styles, focus, type-checked edges) ----
const {
  renderedEdges,
  stepBoxStyle,
  handleSlot,
  stepCategory,
  onValidConnection,
  onConnect,
  onNodeClick,
  clearFocus,
} = useComposeCanvas(nodes, edges, selected)

const newInputType = ref('')
function addInputType() {
  const t = newInputType.value.trim()
  const data = stepData.value
  if (!t || !data) return
  if (!data.inputTypeNames.includes(t)) data.inputTypeNames.push(t)
  newInputType.value = ''
}
function removeInputType(t: string) {
  if (stepData.value) stepData.value.inputTypeNames = stepData.value.inputTypeNames.filter((x) => x !== t)
}

const simulating = ref(false)
const simResult = ref<SimulateResponse | null>(null)
const simInput = ref('')
/** The ghost for the sim input: the loaded or generated pack's declared sample UserInput, when it has one. */
const simPlaceholder = ref<string | undefined>(undefined)
function simStatus(name: string): string {
  if (!simResult.value) return ''
  const s = simResult.value.steps.find((x) => x.name === name)
  return s ? s.status : ''
}

/**
 * The card's state pill. The status is whatever the simulate endpoint reported for this step, so the
 * only reading done here is which word fits in a nine-pixel space; an unrecognised status still shows
 * itself rather than being dropped, because inventing a name for it would hide what the run said.
 */
function badgeText(status: string): string {
  if (!status) return ''
  return status === 'completed' ? 'done' : status
}

/**
 * The progress rail's fill. A simulated run reports a terminal status and a duration per step and no
 * partial progress at all, so the honest reading is binary: a step the run finished is full, anything
 * else is empty. A live per-step fraction would need a progress source this pane does not have.
 */
function progWidth(status: string): string {
  return status === 'completed' ? '100%' : '0%'
}

/** The focused step's own line in the last simulated run, for the inspector's Run section. */
const selectedSimStep = computed(() => {
  const name = stepData.value?.name
  if (!name || !simResult.value) return null
  return simResult.value.steps.find((x) => x.name === name) ?? null
})
const selectedSimStatus = computed(() => selectedSimStep.value?.status ?? '')
const selectedSimDuration = computed<number | null>(() => selectedSimStep.value?.durationMs ?? null)

const sources = ref<SourceInfo[]>([])
const publishSource = ref('')
const sourceOptions = computed(() => sources.value.map((s) => s.uri))
const overwrite = ref(false)
const publishResult = ref<ComposeResponse | null>(null)
const publishError = ref<string | null>(null)
const saveError = ref<string | null>(null)
const saveResult = ref<string | null>(null)
const storedPacks = ref<StoredPackInfo[]>([])
const discoveries = ref<DiscoveryRecord[]>([])
const skills = ref<SkillInfo[]>([])
const importPath = ref('')
const importing = ref(false)
const importResult = ref<string | null>(null)
const importError = ref<string | null>(null)

type StageState = 'pending' | 'active' | 'done'
const stages = computed(() => {
  const s: { key: string; label: string; state: StageState }[] = [
    { key: 'load', label: 'Load docs', state: discovered.value ? 'done' : loading.value ? 'active' : 'pending' },
    { key: 'generate', label: 'Generate flow', state: nodes.value.length ? 'done' : generating.value ? 'active' : 'pending' },
    { key: 'simulate', label: 'Simulate', state: simResult.value ? 'done' : simulating.value ? 'active' : 'pending' },
    { key: 'publish', label: 'Publish', state: publishResult.value ? 'done' : 'pending' },
  ]
  return s.map((st) => ({
    key: st.key,
    label: st.label,
    state: st.state,
    color: st.state === 'done' ? 'positive' : st.state === 'active' ? 'primary' : 'grey-6',
  }))
})

/** The docs path the selected source reads from; an upload's is the path its upload returned. */
function docsPath(): string {
  return sourceKind.value === 'upload' ? (uploadedDocsPath.value ?? '') : pathInput.value.trim()
}

/** The browser's pickers hand the files over; the upload turns them into a server-side docs dir. */
async function onDocsPicked(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  // Clearing the field makes re-picking the same files still fire a change event.
  input.value = ''
  if (files.length === 0) return
  await doDocsUpload(files)
}

async function doDocsUpload(files: File[]): Promise<void> {
  uploading.value = true
  loadError.value = null
  try {
    const res = await uploadDocs(buildDocsUploadForm(files))
    rejectedDocs.value = res.rejected
    if (res.error || !res.ok || !res.path) {
      loadError.value = res.error ?? 'The upload brought no documents.'
      return
    }
    uploadedDocsPath.value = res.path
    // The docs are on the server now: load them, so the badges and the extraction see them.
    await doLoad()
  } catch (e) {
    loadError.value = errorMessage(e)
  } finally {
    uploading.value = false
  }
}

async function doLoad() {
  loadError.value = null
  discovered.value = null
  loading.value = true
  try {
    const req = sourceKind.value === 'url' ? { url: urlInput.value.trim() } : { path: docsPath() }
    const res = await discover(req)
    if (res.error) {
      loadError.value = res.error
    } else {
      discovered.value = res
      void refreshLibrary()
      if (autoGenerate.value) {
        await doGenerate()
      }
    }
  } catch (e) {
    loadError.value = errorMessage(e)
  } finally {
    loading.value = false
  }
}

async function doExtract() {
  extractError.value = null
  extracted.value = null
  extracting.value = true
  try {
    const req =
      sourceKind.value === 'url' ? { url: urlInput.value.trim() } : { path: docsPath() }
    const res = await extract({ ...req, model: selectedModel.value })
    if (res.errorCode === 'MODEL_NOT_CONFIGURED') {
      extractError.value = 'Model not configured: ' + res.error
    } else if (res.error || !res.description) {
      extractError.value = res.error ?? 'Extraction returned no description.'
    } else {
      extracted.value = res.description
    }
  } catch (e) {
    extractError.value = errorMessage(e)
  } finally {
    extracting.value = false
  }
}

async function doGenerate() {
  genError.value = null
  simResult.value = null
  generating.value = true
  try {
    // A previously extracted process is the generation blueprint; otherwise the raw source is.
    const source = extracted.value
      ? { blueprint: extracted.value }
      : sourceKind.value === 'url'
        ? { url: urlInput.value.trim() }
        : sourceKind.value === 'text'
          ? { blueprint: textInput.value.trim() }
          : { path: docsPath() }
    const res = await generate({
      ...source,
      technique: technique.value,
      model: selectedModel.value,
    } as GenerateRequest)
    if (res.errorCode === 'MODEL_NOT_CONFIGURED') {
      genError.value = 'Model not configured: ' + res.error
    } else if (res.error || !res.pack) {
      genError.value = res.error ?? 'Generation returned no pack.'
    } else {
      const { nodes: n, edges: e } = packToNodes(res.pack)
      nodes.value = n
      edges.value = e
      selected.value = null
      simPlaceholder.value = res.pack.manifest?.sampleInput
      fitWhenMeasured()
    }
  } catch (e) {
    genError.value = errorMessage(e)
  } finally {
    generating.value = false
  }
}

async function doSimulate() {
  if (!goal.value || steps.value.length === 0) return
  simResult.value = null
  simulating.value = true
  try {
    const res = await simulate({
      pack: assemblePack(goal.value, steps.value),
      input: simInput.value,
      model: selectedModel.value,
    })
    simResult.value = res
    if (isModelNotConfigured(res)) {
      simResult.value = { success: false, output: null, error: res.error, errorCode: res.errorCode, steps: [] }
    }
  } catch (e) {
    simResult.value = { success: false, output: null, error: errorMessage(e), errorCode: null, steps: [] }
  } finally {
    simulating.value = false
  }
}

async function doPublish() {
  if (!goal.value || steps.value.length === 0 || publishSource.value === '') {
    publishError.value = 'Add a flow and pick a source to publish to.'
    return
  }
  publishError.value = null
  publishResult.value = null
  try {
    const res = await compose({
      source: publishSource.value,
      pack: assemblePack(goal.value, steps.value),
      overwrite: overwrite.value,
    })
    if (res.error) {
      publishError.value = res.error
    } else {
      publishResult.value = res
    }
  } catch (e) {
    publishError.value = errorMessage(e)
  }
}

async function doSave() {
  if (!goal.value || steps.value.length === 0) return
  saveError.value = null
  saveResult.value = null
  try {
    const res = await savePack({ pack: assemblePack(goal.value, steps.value) })
    if (res.error) {
      saveError.value = res.error
    } else {
      saveResult.value = res.name ?? ''
      await refreshLibrary()
    }
  } catch (e) {
    saveError.value = errorMessage(e)
  }
}

async function doLoadStored(name: string) {
  saveError.value = null
  try {
    const res = await loadStoredPack(name)
    if (res.error || !res.pack) {
      saveError.value = res.error ?? 'Failed to load pack.'
      return
    }
    const { nodes: n, edges: e } = packToNodes(res.pack)
    nodes.value = n
    edges.value = e
    selected.value = null
    simPlaceholder.value = res.pack.manifest?.sampleInput
    fitWhenMeasured()
  } catch (e) {
    saveError.value = errorMessage(e)
  }
}

/** Fetches the stored pack as a zip and triggers a browser download. */
async function doDownload(name: string) {
  saveError.value = null
  try {
    const blob = await downloadPackZip(name)
    saveToDisk(`${name}.zip`, blob)
  } catch (e) {
    saveError.value = errorMessage(e)
  }
}

// The document extensions the upload reads — the same set the backend's loaders read.
const UPLOAD_DOC = /\.(md|markdown|txt)$/i
const dropNote = ref<string | null>(null)
let dropNoteTimer: ReturnType<typeof setTimeout> | undefined

function noteDrop(text: string): void {
  dropNote.value = text
  clearTimeout(dropNoteTimer)
  dropNoteTimer = setTimeout(() => (dropNote.value = null), 2500)
}

function droppedPath(event: DragEvent): string | null {
  const file = event.dataTransfer?.files?.[0]
  if (file) return file.name
  // A directory arrives as one entry with no name, so it is read from the URI list instead.
  const uri = (event.dataTransfer?.getData('text/uri-list') || event.dataTransfer?.getData('text/plain') || '')
    .split(/\r?\n/)
    .map((line) => line.trim())
    .find((line) => line.startsWith('file:') || line.startsWith('/'))
  if (!uri) return null
  return uri.startsWith('file:') ? decodeURIComponent(uri.slice('file:///'.length).replace(/^\/?/, '/')) : uri
}

function onCanvasDrop(at: { x: number; y: number }, event: DragEvent): void {
  void at
  const file = event.dataTransfer?.files?.[0]
  // A dropped document is uploaded: the browser hands the bytes over, and a dropped file's name
  // alone would only ever be a lie in a server-path field.
  if (file && UPLOAD_DOC.test(file.name)) {
    sourceKind.value = 'upload'
    noteDrop(`Uploading ${file.name}…`)
    void doDocsUpload([file])
    return
  }
  const path = droppedPath(event)
  if (!path) return
  importPath.value = path
  noteDrop(`Pack directory set to ${path}`)
}

const { onDragOver, onDrop } = useDropLoad(onCanvasDrop)

async function doImport() {
  importError.value = null
  importResult.value = null
  const path = importPath.value.trim()
  if (!path) return
  importing.value = true
  try {
    const res = await importPack({ path })
    if (res.error || !res.name) {
      importError.value = res.error ?? 'Import failed.'
    } else {
      importResult.value = res.name
      await refreshLibrary()
    }
  } catch (e) {
    importError.value = errorMessage(e)
  } finally {
    importing.value = false
  }
}

async function refreshLibrary() {
  try {
    storedPacks.value = await listStoredPacks()
  } catch {
    storedPacks.value = []
  }
  try {
    discoveries.value = await listDiscoveries()
  } catch {
    discoveries.value = []
  }
  try {
    skills.value = await listSkills()
  } catch {
    skills.value = []
  }
}

onMounted(async () => {
  try {
    sources.value = await listSources()
    if (sources.value.length > 0) publishSource.value = sources.value[0].uri
  } catch {
    sources.value = []
  }
  await refreshLibrary()
})
</script>

<style scoped>
/* The pickers the browser owns: hidden, clicked by the upload buttons. */
.pw-upload-input {
  display: none;
}

/* The progress strip sits on its own subtle surface between the blueprint and the canvas. */
.pw-progress {
  padding: 10px 14px;
  border-radius: 10px;
  background: var(--surface-2, #172033);
  border: 1px solid var(--border, #2b3a4f);
}

/* Pushes the model timer to the right edge of the progress strip. */
.pw-progress-spacer {
  flex: 1 1 auto;
}

/* Library rows get a touch of hover affordance. */
.pw-lib-row:hover {
  background: rgba(148, 163, 184, 0.06);
  border-radius: 6px;
}

/* The inspector is dev-tool chrome: it floats over the flow inside the canvas's own clip, so opening
   it moves nothing and grows no document. It docks top-right beside the work rather than centred over
   it — centring put it across the middle row of cards. The top offset clears the corner tools that
   share that edge (the same clearance the compose pane's panels take), and the height leaves the same
   margin at the bottom, so its scroll ends above the zoom cluster. z-index sits above a panel (6)
   because a focused node outranks a supporting form, and the two are open at once. */
.pw-inspector {
  position: absolute;
  top: 52px;
  right: 10px;
  width: min(340px, 46%);
  max-height: calc(100% - 96px);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  z-index: 7;
  background: var(--surface-2, #172033);
  border: 1px solid var(--border, #2b3a4f);
  border-radius: 10px;
  box-shadow: 0 10px 26px rgba(2, 6, 23, 0.45);
  animation: pw-inslide 170ms var(--ease, ease);
}

@keyframes pw-inslide {
  from {
    opacity: 0;
    transform: translateX(12px);
  }
}

@media (prefers-reduced-motion: reduce) {
  .pw-inspector {
    animation: none;
  }
}

/* A panel already occupies this side, so the inspector takes the room left of it instead of covering
   it — both stay readable at the same time. */
.pw-inspector--wide {
  left: 10px;
  width: auto;
}

.pw-inspector__head {
  gap: 8px;
  padding: 6px 6px 6px 10px;
  border-bottom: 1px solid var(--border, #2b3a4f);
}

.pw-inspector__kind {
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 0.09em;
  text-transform: uppercase;
  color: var(--text-muted, #94a3b8);
  padding: 2px 5px;
  border: 1px solid var(--border, #2b3a4f);
  border-radius: 4px;
  flex: none;
}

.pw-inspector__title {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-strong, #e2e8f0);
  min-width: 0;
}

.pw-inspector__body {
  flex: 1 1 auto;
  min-height: 0;
}

.pw-insp-section {
  padding: 10px;
}

.pw-insp-rule {
  opacity: 1;
}

/* The eyebrow under a section heading — smaller and dimmer than .section-label, so the two read as a
   hierarchy rather than two headings. */
.pw-insp-eyebrow {
  font-size: 9px;
  font-weight: 600;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: var(--text-muted, #94a3b8);
}

.pw-insp-ref {
  font-size: 10px;
  line-height: 1.5;
  font-variant-numeric: tabular-nums;
  padding-left: 2px;
}

.pw-insp-none {
  font-size: 10px;
  color: var(--text-muted, #94a3b8);
}

.pw-insp-chip {
  margin: 0 4px 2px 0;
  font-variant-numeric: tabular-nums;
}

/* What to do next, parked above the zoom cluster in the canvas's bottom-left corner — where the
   inspector sits once a node is focused, so the hint yields the space to it. */
.pw-no-selection {
  position: absolute;
  left: 12px;
  bottom: 96px;
  z-index: 4;
  font-size: 11px;
  color: var(--text-muted, #94a3b8);
}

/* The drop confirmation takes the hint's corner for as long as it shows. */
.pw-drop-note {
  position: absolute;
  left: 12px;
  bottom: 96px;
  z-index: 5;
  padding: 3px 9px;
  border: 1px solid var(--border, rgba(148, 163, 184, 0.25));
  border-radius: 999px;
  background: color-mix(in srgb, var(--surface-2, #101826) 82%, transparent);
  backdrop-filter: blur(6px);
  font-family: var(--font-mono, ui-monospace);
  font-size: 10.5px;
  color: var(--text-secondary, #cbd5e1);
  opacity: 0.9;
}

/* The rail's panel body. shell.css owns the chrome (.grp, .entry, .hist); these are the rows this pane
   states inside that chrome — a key/value line, an empty-state note, and the links out to the panes
   that own settings. */
.pw-rail-body {
  font-size: 12px;
  color: var(--text-secondary, #cbd5e1);
}

.kv {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  font-size: 11.5px;
  padding: 2px 0;
}
.kv > span {
  color: var(--text-muted, #94a3b8);
}
.kv > b {
  font-family: var(--font-mono, ui-monospace);
  font-size: 11px;
  font-weight: 500;
  color: var(--text-strong, #e2e8f0);
  font-variant-numeric: tabular-nums;
  text-align: right;
  overflow-wrap: anywhere;
}

.note {
  font-size: 11.5px;
  color: var(--text-muted, #94a3b8);
  line-height: 1.5;
  border-left: 2px solid var(--border, #2b3a4f);
  padding-left: 9px;
  margin: 4px 0;
}

.grp--nested {
  margin-top: 8px;
}

.pw-rail-body .entry {
  cursor: default;
}

/* The settings links leave the route rather than duplicating its controls, so they read as navigation
   rather than as another entry in a list. */
.pw-rail-link {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 7px 8px;
  margin-top: 6px;
  border-radius: 9px;
  border: 1px solid var(--border, #2b3a4f);
  color: inherit;
  text-decoration: none;
  transition: all 120ms var(--ease, ease);
}
.pw-rail-link:hover {
  background: rgba(148, 163, 184, 0.08);
  border-color: rgba(148, 163, 184, 0.4);
}
.pw-rail-link .entry__go {
  opacity: 1;
}

.entry__sw--step {
  background: color-mix(in srgb, var(--q-primary) 18%, transparent);
  color: var(--q-primary);
}
.entry__sw--skill {
  background: color-mix(in srgb, var(--p-go, #4ade80) 18%, transparent);
  color: var(--p-go, #4ade80);
}
.entry__sw--doc,
.entry__sw--link {
  background: rgba(148, 163, 184, 0.14);
  color: var(--text-secondary, #cbd5e1);
}

/* A panel opens below the canvas's corner tools rather than over them. The card head and the body's
   padding put that tool cluster 107px into the region, and the restore control has to stay clickable
   while a panel is up — the same clearance the compose pane's panels take. */
.studio-region .studio-panel {
  top: 112px;
  max-height: calc(100% - 124px);
}

/* The canvas follows the window instead of pinning a height, so a taller browser is a taller flow. The
   host is the card body's only child and carries the grown height down to the canvas. */
.pw-canvas-host {
  height: 100%;
}

.pw-canvas {
  height: 100%;
  border: 1px solid var(--border, #2b3a4f);
  border-radius: 8px;
  overflow: hidden;
  background-color: var(--app-bg, #0f172a);
}

/* The ground wash (global.css `.studio-grid`) sits under the flow rather than as a background on it,
   so its position can track the viewport without fighting Vue Flow's own transform. */
.studio-grid {
  z-index: 0;
}

/* Bottom-left corner chrome: zoom readout above the legend, both quiet until touched. Placed here
   rather than in tokens.css because this pane owns where its own corners are spent — the legend takes
   bottom-left, which leaves bottom-right to the selection hint. */
.studio-zoom {
  bottom: 56px;
  right: auto;
  left: 12px;
  top: auto;
}
/* The card anatomy itself is in global.css, shared with the Compose pane so the two canvases cannot
   drift apart. Only what is this pane's own business is here. */

/* The step's border stays the color of the edges it produces -- that is what makes a fan-out readable
   -- and it has to win over the state colors global.css keys off data-state, hence the specificity.
   Declared before --sim so a simulated step's highlight still owns the border. */
.compose-node.node.compose-node--step {
  border-color: var(--step-color, var(--border));
}
.compose-node.node.compose-node--goal {
  border-color: var(--q-primary);
  background: color-mix(in srgb, var(--q-primary) 18%, var(--surface));
  box-shadow: 0 0 0 1px var(--q-primary);
}
.compose-node.node.compose-node--sim {
  border-color: var(--sim-highlight);
  box-shadow: 0 0 0 1px var(--sim-highlight);
}
</style>
