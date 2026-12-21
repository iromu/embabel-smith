<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { MessageProcessor } from '@a2ui/web_core'
import { draftTextOf, streamRun } from '../a2a-client.js'
import { rendererCapabilities, surfaceCatalog } from '../catalog.js'
import WritesPane from './WritesPane.vue'
import { componentMap, operationsOf, startersOf, textOf } from './layoutDocument.js'

// The card's well-known path, with the 0.3 alias behind it: the goals the composer offers
// are the card's skill list — one skill per goal the source exports.
const CARD_PATHS = ['/a2a/.well-known/agent-card.json', '/a2a/.well-known/agent.json']

// The shell the runtime serves: its content, labels, and starter prompts are read from the
// layout document, while each reserved role's behavior is bound here. The shape is data;
// the renderer stays thin.
const components = ref({})

// One processor for the page: every run's A2UI messages — the draft as it types and the
// answer when it lands — go through it, and each surface turn binds the official renderer
// to the surface model that comes out.
const processor = new MessageProcessor([surfaceCatalog])

// The goals the agent card offers for the next run; empty means the runtime selects — a
// single-goal source runs its one goal, a multi-goal source answers with what to name.
const goals = ref([])
// The landing's greeting: one of the runtime's configured sentences, served per page load.
const greeting = ref('')
const chosenGoal = ref('')
const draft = ref('')
const error = ref(null)
const running = ref(false)
const draftInput = ref(null)

// The thread: what the person sent, and what the run answered — a surface when the pack
// declared one, text when it did not. Everything else the protocol carries stays out.
const thread = ref([])

// The run's own progress lines, as the stream carries them while it runs.
const progressLines = ref([])

// The reply as the model is producing it: the stream types the draft into the smith-draft
// surface as it arrives, and the bubble shows it with a caret. The run's answer replaces
// the draft when it lands, so the draft shows only in flight.
const draftText = ref('')

const landing = computed(() => thread.value.length === 0)
const starters = computed(() => startersOf(components.value))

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
let actionUnsubscribe = null

const surfaces = computed(() => thread.value.filter((turn) => turn.role === 'surface'))
const selectedSurface = computed(
  () =>
    surfaces.value.find((turn) => turn.id === picked.value)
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
function selectSurface(turn) {
  picked.value = turn.id
  openPane()
}

// One stream event: the progress lines arrive cumulative, the draft types the reply into
// the smith-draft surface as the model produces it.
function handleStreamEvent(event) {
  if (event.kind === 'progress') {
    progressLines.value = event.text.split('\n')
  }
  else if (event.kind === 'draft') {
    processor.processMessages(event.messages)
    draftText.value = draftTextOf(event.messages)
  }
}

// The run's answer: the surface becomes a thread turn bound to its surface model, the text
// reply becomes a bubble, and the error rides the shell's error line.
function absorbOutcome(outcome) {
  if (outcome.error) {
    error.value = outcome.error
    return
  }
  if (outcome.a2uiMessages) {
    processor.processMessages(outcome.a2uiMessages)
    const create = outcome.a2uiMessages.find((message) => message.createSurface)
    const surfaceId = create?.createSurface?.surfaceId
    thread.value.push({
      id: crypto.randomUUID(),
      role: 'surface',
      operations: outcome.a2uiMessages,
      surface: surfaceId ? processor.model.getSurface(surfaceId) ?? null : null,
    })
    return
  }
  if (outcome.text) {
    thread.value.push({ id: crypto.randomUUID(), role: 'assistant', text: outcome.text })
  }
}

async function send() {
  const text = draft.value.trim()
  if (!text || running.value) {
    return
  }
  const firstPrompt = thread.value.length === 0
  error.value = null
  draft.value = ''
  running.value = true
  progressLines.value = []
  draftText.value = ''
  if (firstPrompt && !narrow.value) {
    pane.value = 'open'
  }
  thread.value.push({ id: crypto.randomUUID(), role: 'user', text })
  try {
    const outcome = await streamRun({
      text,
      goal: chosenGoal.value || null,
      capabilities: rendererCapabilities(),
      onEvent: handleStreamEvent,
    })
    absorbOutcome(outcome)
  }
  catch (exception) {
    error.value = exception?.message ?? String(exception)
  }
  finally {
    running.value = false
  }
}

// A dispatched action is a new run: its message carries the action as an A2UI DataPart, and
// the backend merges the context into the new run's input. One run crosses the wire at a
// time, so an action during a run waits for it to be dropped rather than interleaving.
async function dispatchAction(payload) {
  if (running.value) {
    return
  }
  error.value = null
  running.value = true
  progressLines.value = []
  draftText.value = ''
  try {
    const outcome = await streamRun({
      action: { name: payload.name, context: payload.context ?? {} },
      goal: chosenGoal.value || null,
      capabilities: rendererCapabilities(),
      onEvent: handleStreamEvent,
    })
    absorbOutcome(outcome)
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

async function readCard() {
  for (const path of CARD_PATHS) {
    try {
      const response = await fetch(path)
      if (!response.ok) {
        continue
      }
      const card = await response.json()
      const skills = Array.isArray(card.skills) ? card.skills : []
      goals.value = skills.map((skill) => skill.name ?? skill.id).filter((name) => typeof name === 'string' && name)
      return
    }
    catch {
      // Try the alias behind it.
    }
  }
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
  narrowListener = (event) => {
    narrow.value = event.matches
    if (!event.matches) {
      codeOpen.value = false
    }
  }
  narrowMql.addEventListener('change', narrowListener)
  actionUnsubscribe = processor.model.onAction.subscribe((payload) => {
    dispatchAction(payload)
  })
  try {
    const [layoutResponse] = await Promise.all([fetch('/api/layout'), readCard()])
    if (layoutResponse.ok) {
      const body = await layoutResponse.json()
      components.value = componentMap(body.surface)
      greeting.value = typeof body.greeting === 'string' ? body.greeting : ''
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
  actionUnsubscribe?.unsubscribe()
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
            <h1 class="landing-title">{{ greeting }}</h1>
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
          <div v-for="turn in thread" :key="turn.id" class="turn" :class="'turn-' + turn.role">
            <template v-if="turn.role === 'surface'">
              <div class="surface-meta">
                <button
                  type="button"
                  class="surface-chip"
                  :class="{ 'surface-chip--selected': selectedSurface?.id === turn.id }"
                  title="Show the operations that made this UI"
                  @click="selectSurface(turn)"
                >
                  {{ operationsOf(turn).length }} operations
                </button>
              </div>
              <div
                class="surface-floor"
                :class="{ 'surface-floor--selected': selectedSurface?.id === turn.id }"
                @pointerdown.capture="picked = turn.id"
              >
                <a2ui-surface .surface="turn.surface" />
              </div>
            </template>
            <div v-else class="bubble">{{ turn.text }}</div>
          </div>
          <div v-if="running && draftText" class="turn turn-assistant">
            <div class="bubble bubble--draft">{{ draftText }}<span class="caret" aria-hidden="true" /></div>
          </div>
        </div>
      </div>

      <div v-if="running && progressLines.length" class="progress">
        <div v-for="(line, index) in progressLines.slice(-8)" :key="index" class="progress-line">{{ line }}</div>
      </div>

      <p v-if="error" class="shell-error">{{ error }}</p>

      <footer class="composer" :class="{ 'composer--running': running }">
        <select v-model="chosenGoal" aria-label="Agent">
          <option value="">Any agent</option>
          <option v-for="goal in goals" :key="goal" :value="goal">{{ goal }}</option>
        </select>
        <textarea
          ref="draftInput"
          v-model="draft"
          rows="2"
          :placeholder="placeholder"
          @keydown.enter.exact.prevent="send"
        />
        <button type="button" :disabled="!draft.trim() || running" @click="send">{{ sendLabel }}</button>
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

  /* The reply as it types: the assistant card with a violet edge while the model is still
     producing it, and a caret at the text's end. The run's answer replaces the draft when
     it lands. */
  .bubble--draft {
    border-color: rgba(124, 58, 237, 0.35);
  }
  .caret {
    display: inline-block;
    width: 7px;
    height: 15px;
    margin-left: 2px;
    vertical-align: text-bottom;
    background: rgba(124, 58, 237, 0.75);
    animation: caret-blink 1s step-end infinite;
  }
  @keyframes caret-blink {
    50% {
      opacity: 0;
    }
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
