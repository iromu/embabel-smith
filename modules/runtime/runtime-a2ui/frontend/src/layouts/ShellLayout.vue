<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useAgent, useCopilotKit, UseAgentUpdate } from '@copilotkit/vue/v2'
import WritesPane from './WritesPane.vue'
import { componentMap, operationsOf, startersOf, textOf } from './layoutDocument.js'

const { copilotkit } = useCopilotKit()
// The updates are named explicitly so state changes re-render the ref: the run's progress
// lines arrive as STATE_SNAPSHOT events applied to agent.state while the run is in flight.
const { agent } = useAgent({
  updates: [UseAgentUpdate.OnMessagesChanged, UseAgentUpdate.OnStateChanged, UseAgentUpdate.OnRunStatusChanged],
})

// The shell the runtime serves: its content, labels, and starter prompts are read from the
// layout document, while each reserved role's behavior is bound here. The shape is data;
// the renderer stays thin.
const components = ref({})

// The agent the person picked for the next run; empty means the runtime selects — a
// single-goal source runs its one goal, a multi-goal source answers with what to name.
const goals = ref([])
const chosenGoal = ref('')
const draft = ref('')
const error = ref(null)
const running = ref(false)
const draftInput = ref(null)

// The renderer the provider registered for the a2ui catalog: it processes an activity's
// operations into a surface and dispatches the surface's actions as a new run on its own.
const surfaceRenderer = computed(
  () =>
    copilotkit.value.renderActivityMessages.find(
      renderer => renderer.activityType === 'a2ui-surface',
    )?.render,
)

// The thread: what the person sent, and what the run answered — a widget when the pack
// declared one, text when it did not. Everything else the protocol carries stays out.
const thread = computed(() =>
  (agent.value?.messages ?? []).filter(
    message =>
      message.role === 'user' ||
      message.role === 'assistant' ||
      (message.role === 'activity' && message.activityType === 'a2ui-surface'),
  ),
)

// An empty thread is a landing: the heading, the starters, and the composer, centered. The
// first prompt turns it into the conversation, and the composer never remounts, so the
// prompt keeps its focus across that turn.
const landing = computed(() => thread.value.length === 0)
const starters = computed(() => startersOf(components.value))

// The run's own progress lines, as the backend snapshots them while it runs.
const progress = computed(() => {
  const lines = agent.value?.state?.progress
  return Array.isArray(lines) ? lines : []
})

const title = computed(() => textOf(components.value, 'title') || 'Embabel Smith')
const description = computed(() => textOf(components.value, 'description'))
const placeholder = computed(() => textOf(components.value, 'draft', 'placeholder') || 'Write to the runtime…')
const sendLabel = computed(() => textOf(components.value, 'sendLabel') || 'Send')

// The writes pane, mirroring the playground's workbench: the selected surface's operations
// beside the conversation from 900px, collapsed to a rail, opened over the conversation on
// a phone. The selection is the newest surface unless one was picked in the thread, and a
// new answer takes the selection back.
const PANE_KEY = 'smith-writes-pane'
const picked = ref(null)
const pane = ref('open')
const codeOpen = ref(false)
const narrow = ref(false)
let narrowMql = null
let narrowListener = null

const surfaces = computed(() => thread.value.filter(message => message.role === 'activity'))
const selectedSurface = computed(
  () =>
    surfaces.value.find(message => message.id === picked.value)
    ?? surfaces.value[surfaces.value.length - 1]
    ?? null,
)
const selectedOps = computed(() => operationsOf(selectedSurface.value))
const paneTitle = computed(() => (running.value ? 'The runtime is writing' : 'The runtime wrote'))
const paneStatus = computed(() =>
  running.value
    ? 'The run is in flight; its operations arrive when it answers.'
    : 'The operations show here once a run answers with an interface.',
)
const railLabel = computed(() =>
  selectedOps.value.length ? `The runtime wrote · ${selectedOps.value.length} operations` : 'The runtime wrote',
)

watch(
  () => thread.value.length,
  () => {
    picked.value = null
  },
)

function openPane() {
  if (narrow.value) {
    codeOpen.value = true
  }
  else {
    pane.value = 'open'
  }
}

// The stored choice survives the visit; the first prompt of an empty chat opens the panel
// without overwriting it, so the operations can be watched arriving.
function collapsePane() {
  pane.value = 'collapsed'
  try {
    localStorage.setItem(PANE_KEY, 'collapsed')
  }
  catch {
    // Storage blocked: the choice lasts until the page reloads.
  }
}

function expandPane() {
  pane.value = 'open'
  try {
    localStorage.setItem(PANE_KEY, 'open')
  }
  catch {
    // Storage blocked: the choice lasts until the page reloads.
  }
}

function closeSheet() {
  codeOpen.value = false
}

// The chip under a surface opens the panel on its operations; a click anywhere on the
// surface only selects it.
function selectSurface(message) {
  picked.value = message.id
  openPane()
}

async function send() {
  const text = draft.value.trim()
  if (!text || !agent.value || running.value) {
    return
  }
  const firstPrompt = thread.value.length === 0
  error.value = null
  draft.value = ''
  running.value = true
  if (firstPrompt && !narrow.value) {
    pane.value = 'open'
  }
  try {
    agent.value.addMessage({ id: crypto.randomUUID(), role: 'user', content: text })
    const properties = { ...copilotkit.value.properties }
    if (chosenGoal.value) {
      properties.goal = chosenGoal.value
    }
    else {
      delete properties.goal
    }
    copilotkit.value.setProperties(properties)
    await copilotkit.value.runAgent({ agent: agent.value })
  }
  catch (exception) {
    error.value = exception?.message ?? String(exception)
  }
  finally {
    running.value = false
  }
}

// A starter fills the composer and hands it the focus, so the person can send it as it stands
// or edit it first.
async function pickStarter(text) {
  draft.value = text
  await nextTick()
  draftInput.value?.focus()
}

onMounted(async () => {
  try {
    const stored = localStorage.getItem(PANE_KEY)
    pane.value = stored === 'collapsed' ? 'collapsed' : 'open'
  }
  catch {
    // Storage blocked: the panel starts open.
  }
  narrowMql = matchMedia('(max-width: 899px)')
  narrow.value = narrowMql.matches
  narrowListener = event => {
    narrow.value = event.matches
    if (!event.matches) {
      codeOpen.value = false
    }
  }
  narrowMql.addEventListener('change', narrowListener)
  try {
    const [layoutResponse, goalsResponse] = await Promise.all([fetch('/api/layout'), fetch('/api/goals')])
    if (layoutResponse.ok) {
      const body = await layoutResponse.json()
      components.value = componentMap(body.surface)
    }
    if (goalsResponse.ok) {
      goals.value = await goalsResponse.json()
    }
  }
  catch (exception) {
    error.value = exception.message
  }
})

onUnmounted(() => {
  if (narrowMql && narrowListener) {
    narrowMql.removeEventListener('change', narrowListener)
  }
})
</script>

<template>
  <main
    class="workbench"
    :class="{ 'workbench--landing': landing, 'workbench--collapsed': pane === 'collapsed' }"
  >
    <section class="conversation">
      <div class="conversation-scroll">
        <div v-if="landing" class="landing">
          <header class="landing-head">
            <h1 class="landing-title">{{ title }}</h1>
            <p v-if="description" class="landing-description">{{ description }}</p>
          </header>
          <div v-if="starters.length" class="starters">
            <button
              v-for="starter in starters"
              :key="starter.id"
              type="button"
              class="starter"
              @click="pickStarter(starter.text)"
            >
              {{ starter.text }}
            </button>
          </div>
        </div>

        <div v-else class="thread">
          <div v-for="message in thread" :key="message.id" class="turn" :class="'turn-' + message.role">
            <template v-if="message.role === 'activity' && surfaceRenderer">
              <div class="surface-meta">
                <button
                  type="button"
                  class="surface-chip"
                  :class="{ 'surface-chip--selected': selectedSurface?.id === message.id }"
                  title="Show the operations that made this UI"
                  @click="selectSurface(message)"
                >
                  {{ operationsOf(message).length }} operations
                </button>
              </div>
              <div
                class="surface-floor"
                :class="{ 'surface-floor--selected': selectedSurface?.id === message.id }"
                @pointerdown.capture="picked = message.id"
              >
                <component
                  :is="surfaceRenderer"
                  :activity-type="message.activityType"
                  :content="message.content"
                  :message="message"
                  :agent="agent"
                />
              </div>
            </template>
            <div v-else class="bubble">{{ message.content }}</div>
          </div>
        </div>
      </div>

      <div v-if="running && progress.length" class="progress">
        <div v-for="(line, index) in progress.slice(-8)" :key="index" class="progress-line">{{ line }}</div>
      </div>

      <p v-if="error" class="shell-error">{{ error }}</p>

      <footer class="composer" :class="{ 'composer--running': running }">
        <select v-model="chosenGoal" :disabled="!agent" aria-label="Agent">
          <option value="">Any agent</option>
          <option v-for="goal in goals" :key="goal" :value="goal">{{ goal }}</option>
        </select>
        <textarea
          ref="draftInput"
          v-model="draft"
          rows="2"
          :placeholder="placeholder"
          :disabled="!agent"
          @keydown.enter.exact.prevent="send"
        />
        <button type="button" :disabled="!agent || !draft.trim() || running" @click="send">{{ sendLabel }}</button>
      </footer>
    </section>

    <WritesPane
      v-if="!landing && (pane === 'open' || codeOpen)"
      :title="paneTitle"
      :operations="selectedOps"
      :status="paneStatus"
      @collapse="collapsePane"
      @back="closeSheet"
    />

    <button v-if="!landing && pane === 'collapsed'" type="button" class="rail" title="Expand panel" @click="expandPane">
      <span class="rail-label">{{ railLabel }}</span>
    </button>
  </main>
</template>

<style scoped>
  /* The workbench fills the window: the conversation scrolls above its pinned composer, the
     writes pane sits beside it from 900px, and the landing takes the whole width until the
     first prompt. */
  .workbench {
    position: relative;
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    height: 100%;
    min-height: 0;
    overflow: hidden;
  }
  @media (min-width: 900px) {
    .workbench:not(.workbench--landing) {
      grid-template-columns: minmax(0, 1fr) 380px;
    }
    .workbench--collapsed:not(.workbench--landing) {
      grid-template-columns: minmax(0, 1fr) 44px;
    }
    .workbench--collapsed .writes-pane {
      display: none;
    }
    .workbench--collapsed .rail {
      display: flex;
    }
  }
  @media (min-width: 1280px) {
    .workbench:not(.workbench--landing):not(.workbench--collapsed) {
      grid-template-columns: minmax(0, 1fr) 460px;
    }
  }

  .conversation {
    display: flex;
    flex-direction: column;
    min-height: 0;
    min-width: 0;
  }
  .conversation-scroll {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    display: flex;
    flex-direction: column;
  }

  /* The landing: heading, description, and starters, centered above the composer. */
  .landing {
    margin: auto;
    width: 100%;
    max-width: 680px;
    padding: 40px 24px;
    text-align: center;
  }
  .landing-head {
    margin-bottom: 26px;
  }
  .landing-title {
    font-size: 26px;
    font-weight: 600;
    letter-spacing: -0.02em;
    margin: 0 0 10px;
    color: #18181b;
  }
  .landing-description {
    margin: 0 auto;
    max-width: 52ch;
    color: #52525b;
    font-size: 14.5px;
    line-height: 1.55;
  }
  .starters {
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .starter {
    font: inherit;
    font-size: 13.5px;
    text-align: left;
    padding: 10px 14px;
    border-radius: 10px;
    border: 1px solid rgba(24, 24, 27, 0.1);
    background: #fff;
    color: #3f3f46;
    cursor: pointer;
    transition: border-color 120ms, background 120ms;
  }
  .starter:hover {
    border-color: rgba(124, 58, 237, 0.45);
    background: rgba(124, 58, 237, 0.05);
  }

  /* The thread: the person's turns right-aligned in ink, the runtime's in white cards. */
  .thread {
    display: flex;
    flex-direction: column;
    gap: 16px;
    padding: 18px 24px;
  }
  .turn {
    display: flex;
  }
  .turn-user {
    justify-content: flex-end;
  }
  .bubble {
    max-width: 80%;
    padding: 10px 14px;
    border-radius: 12px;
    font-size: 14px;
    line-height: 1.55;
    white-space: pre-wrap;
  }
  .turn-user .bubble {
    background: #18181b;
    color: #fff;
    border-bottom-right-radius: 4px;
  }
  .turn-assistant .bubble {
    background: #fff;
    border: 1px solid rgba(24, 24, 27, 0.08);
    border-bottom-left-radius: 4px;
  }

  /* A surface of the conversation: the chip that shows its operations, then the floor the
     surface is drawn on. Any click on the floor selects it; the chip opens the panel. */
  .surface-meta {
    margin-bottom: 6px;
  }
  .surface-chip {
    font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
    font-size: 12px;
    padding: 4px 10px;
    border-radius: 999px;
    border: 1px solid rgba(24, 24, 27, 0.09);
    background: none;
    color: #71717a;
    cursor: pointer;
    transition: border-color 120ms, background 120ms, color 120ms;
  }
  .surface-chip:hover {
    border-color: rgba(24, 24, 27, 0.16);
    color: #18181b;
  }
  .surface-chip--selected {
    border-color: rgba(24, 24, 27, 0.16);
    background: rgba(24, 24, 27, 0.04);
    color: #18181b;
  }
  .surface-floor {
    background: #fff;
    border: 1px solid rgba(24, 24, 27, 0.09);
    border-radius: 14px;
    padding: 18px;
    box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
    transition: border-color 120ms;
  }
  .surface-floor--selected {
    border-color: rgba(24, 24, 27, 0.16);
  }

  .shell-error {
    flex: none;
    font-size: 13px;
    color: #b91c1c;
    margin: 0 24px 10px;
  }

  /* The run's live lines: machine text, so mono and muted — the only place mono appears. */
  .progress {
    flex: none;
    display: flex;
    flex-direction: column;
    gap: 2px;
    margin: 0 24px 10px;
    padding: 10px 14px;
    border: 1px solid rgba(24, 24, 27, 0.08);
    border-radius: 10px;
    background: #fff;
  }
  .progress-line {
    font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
    font-size: 12px;
    line-height: 1.5;
    color: #71717a;
    white-space: pre-wrap;
  }

  /* One composer for the landing and the conversation: violet means a run is in flight. */
  .composer {
    flex: none;
    display: flex;
    gap: 8px;
    align-items: flex-end;
    margin: 0 24px 16px;
    background: #fff;
    border: 1px solid rgba(24, 24, 27, 0.1);
    border-radius: 12px;
    padding: 10px;
    transition: border-color 150ms, box-shadow 150ms;
  }
  .composer--running {
    border-color: rgba(124, 58, 237, 0.5);
    box-shadow: 0 0 0 3px rgba(124, 58, 237, 0.12);
  }
  .composer select {
    font: inherit;
    font-size: 13px;
    padding: 8px;
    border-radius: 8px;
    border: 1px solid rgba(24, 24, 27, 0.14);
    background: #fff;
    color: #18181b;
  }
  .composer textarea {
    flex: 1;
    font: inherit;
    font-size: 14px;
    padding: 8px;
    border-radius: 8px;
    border: 1px solid rgba(24, 24, 27, 0.14);
    resize: vertical;
    color: #18181b;
  }
  .composer textarea:focus,
  .composer select:focus {
    outline: none;
    border-color: rgba(124, 58, 237, 0.5);
    box-shadow: 0 0 0 3px rgba(124, 58, 237, 0.12);
  }
  .composer button {
    font: inherit;
    font-size: 13px;
    padding: 8px 16px;
    border-radius: 8px;
    border: 1px solid #18181b;
    background: #18181b;
    color: #fff;
    cursor: pointer;
  }
  .composer button:disabled {
    opacity: 0.5;
    cursor: default;
  }

  /* The collapsed panel: a rail at the window's edge, the whole of it a button that opens
     the panel again. It exists only beside the conversation. */
  .rail {
    display: none;
    flex-direction: column;
    align-items: center;
    gap: 12px;
    min-height: 0;
    padding-top: 10px;
    background: #fff;
    border: none;
    border-left: 1px solid rgba(24, 24, 27, 0.09);
    color: #71717a;
    cursor: pointer;
    transition: background 120ms, color 120ms;
  }
  .rail:hover {
    background: rgba(24, 24, 27, 0.03);
    color: #18181b;
  }
  .rail-label {
    writing-mode: vertical-rl;
    white-space: nowrap;
    font-size: 13px;
    font-weight: 500;
  }
</style>
