<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The studio's boot curtain: while the shell loads its data, the splash checks what the user is
  about to rely on — the model endpoint enabled, the database answering — and counts what the store
  holds. It never waits for a click: once the checks settle and a minimum display beat has passed,
  it fades into the welcome screen. A failed check does not block the door; the shell's own reporting
  carries the reason forward.
-->
<template>
  <div class="splash" data-test="splash-screen">
    <!-- The welcome hero as the curtain's own backdrop: dimmed under a scrim, so the hand-off lands
         on the image the splash already showed and the curtain reads as the welcome room's overture.
         The graph is decorative — hidden from assistive tech; the words carry the meaning. -->
    <img class="splash__bg" src="/welcome-screen.webp" alt="" aria-hidden="true" draggable="false" />
    <div class="splash__scrim" aria-hidden="true"></div>

    <div class="splash__center" :class="{ 'splash__center--out': leaving }">
      <div class="splash__brand">
        <span class="brand__mark splash__mark"></span>
        <span class="splash__name">Embabel studio</span>
      </div>

      <div class="splash__bar" aria-hidden="true"><i></i></div>

      <ul class="splash__checks">
        <li
          v-for="c in checks"
          :key="c.key"
          class="splash__check"
          :class="{ 'splash__check--visible': c.revealed }"
          :data-test="`splash-${c.key}`"
          :data-state="c.state"
        >
          <i class="material-icons splash__icon" :class="`splash__icon--${c.state}`">{{ GLYPH[c.state] }}</i>
          <span class="splash__label">{{ c.label }}</span>
          <span class="splash__detail">{{ c.detail }}</span>
        </li>
      </ul>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'

import { getStorageStatus, getStatus, listStoredMultiAgentSpecs, listStoredAgentSpecs } from '../api/client'
import { state } from '../composables/useWorkspace'

type CheckState = 'pending' | 'ok' | 'fail'
const GLYPH: Record<CheckState, string> = { pending: 'progress_activity', ok: 'check_circle', fail: 'error' }

/** How long the curtain stays up even when every check answers instantly, and the fade-out it leaves on. */
const MIN_DISPLAY_MS = 700
const FADE_MS = 280
/** The stagger between check reveals, so the three lines do not pop up all at once. */
const REVEAL_MS = 180

const checks = reactive([
  { key: 'model', label: 'Model', state: 'pending' as CheckState, detail: 'checking…', revealed: false },
  { key: 'database', label: 'Database', state: 'pending' as CheckState, detail: 'checking…', revealed: false },
  { key: 'agents', label: 'Agents', state: 'pending' as CheckState, detail: 'loading…', revealed: false },
])

const leaving = ref(false)
let disposed = false
let specCount = 0
let storedAgentCount = 0

function settle(key: string, result: CheckState, detail: string): void {
  const c = checks.find((x) => x.key === key)
  if (c) {
    c.state = result
    c.detail = detail
    c.revealed = true
  }
}

const delay = (ms: number): Promise<void> => new Promise((resolve) => setTimeout(resolve, ms))

onBeforeUnmount(() => {
  disposed = true
})

onMounted(async () => {
  const startedAt = Date.now()

  // Fire all three checks in parallel, but reveal each line only after its check settles.
  const modelP = getStatus().then(async (s) => {
    await delay(REVEAL_MS)
    if (!disposed) settle('model', s.configured ? 'ok' : 'fail', s.configured ? s.model ?? 'configured' : s.error ?? 'not configured')
  }, async () => {
    await delay(REVEAL_MS)
    if (!disposed) settle('model', 'fail', 'unreachable')
  })

  const dbP = listStoredAgentSpecs().then(async (ps) => {
    await delay(REVEAL_MS * 2)
    if (!disposed) {
      specCount = ps.length
      // The line says which database answered: "connected" alone would hide the fallback.
      const status = await getStorageStatus().catch(() => null)
      settle('database', 'ok', status?.mode === 'fallback-h2' ? 'H2 fallback — configured database unreachable' : 'connected')
    }
  }, async () => {
    await delay(REVEAL_MS * 2)
    if (!disposed) settle('database', 'fail', 'unreachable')
  })

  const agentsP = listStoredMultiAgentSpecs().then(async (aps) => {
    await delay(REVEAL_MS * 3)
    if (!disposed) storedAgentCount = aps.reduce((n, p) => n + p.agentCount, 0)
  }, async () => {
    await delay(REVEAL_MS * 3)
  })

  await Promise.all([modelP, dbP, agentsP])

  // The agents line settles after the database line is already visible.
  if (!disposed) {
    const total = specCount + storedAgentCount
    if (byState('database') === 'ok') {
      settle('agents', 'ok', total ? `${total} ${total === 1 ? 'agent' : 'agents'}` : 'none yet')
    } else {
      settle('agents', 'fail', 'unknown')
    }
  }

  await delay(Math.max(0, MIN_DISPLAY_MS - (Date.now() - startedAt)))
  if (disposed) return
  leaving.value = true
  await delay(FADE_MS)
  if (!disposed) state.view = 'welcome'
})

function byState(key: string): CheckState {
  return checks.find((x) => x.key === key)?.state ?? 'fail'
}
</script>

<style scoped>
.splash {
  position: absolute;
  inset: 0;
  overflow: hidden;
}
/* The welcome hero, full-bleed: the curtain shows the room's image before the room shows its doors. */
.splash__bg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center;
}
/* A deep navy scrim over the graph — deepest at the centre, where the checks sit, so the words read
   and the image still breathes at the edges. */
.splash__scrim {
  position: absolute;
  inset: 0;
  background: radial-gradient(
    72% 58% at 50% 52%,
    color-mix(in srgb, var(--p-bg) 82%, transparent) 0%,
    color-mix(in srgb, var(--p-bg) 68%, transparent) 55%,
    color-mix(in srgb, var(--p-bg) 55%, transparent) 100%
  );
}
.splash__center {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 26px;
  transition: opacity var(--dur) var(--ease);
}
.splash__center--out {
  opacity: 0;
}
.splash__brand {
  display: flex;
  align-items: center;
  gap: 11px;
}
.splash__mark {
  width: 32px;
  height: 32px;
  border-radius: 10px;
}
.splash__name {
  font-family: var(--mono);
  font-size: 14px;
  letter-spacing: 0.12em;
  text-transform: uppercase;
  color: var(--p-ink);
}
/* The brand's own spectrum as an indeterminate loader — the card's flourish, doing curtain work. */
.splash__bar {
  width: 300px;
  height: 3px;
  border-radius: 3px;
  background: var(--p-line);
  overflow: hidden;
}
.splash__bar i {
  display: block;
  width: 45%;
  height: 100%;
  background: linear-gradient(90deg, var(--brand-spectrum));
  /* 1.1s is the loader's cadence, not a UI transition — collapsing it to --dur would strobe */
  animation: splash-slide 1.1s var(--ease) infinite;
}
@keyframes splash-slide {
  from {
    transform: translateX(-110%);
  }
  to {
    transform: translateX(260%);
  }
}
.splash__checks {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 13px;
  /* Fixed height so revealing lines one at a time does not re-center the stack. */
  min-height: 90px;
}
.splash__check {
  display: flex;
  align-items: center;
  gap: 11px;
  opacity: 0;
  transform: translateY(8px);
  transition:
    opacity var(--dur) var(--ease),
    transform var(--dur) var(--ease);
}
.splash__check--visible {
  opacity: 1;
  transform: translateY(0);
}
.splash__icon {
  font-size: 18px;
  flex: none;
  width: 18px;
  height: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
}
.splash__icon--pending {
  color: var(--p-ink-3);
  animation: splash-spin 1.3s linear infinite;
}
.splash__icon--ok {
  color: var(--p-go);
}
.splash__icon--fail {
  color: var(--p-warn);
}
@keyframes splash-spin {
  to {
    transform: rotate(360deg);
  }
}
.splash__label {
  width: 98px;
  flex-shrink: 0;
  font-family: var(--mono);
  font-size: 13px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--p-ink-2);
  white-space: nowrap;
}
.splash__detail {
  font-size: 15px;
  color: var(--p-ink-2);
}

@media (prefers-reduced-motion: reduce) {
  .splash__center,
  .splash__check {
    transition-duration: 1ms !important;
  }
  /* none, not the sheets' 1ms collapse: these loop forever, and a 1ms infinite loop strobes */
  .splash__bar i,
  .splash__icon--pending {
    animation: none !important;
  }
}
</style>
