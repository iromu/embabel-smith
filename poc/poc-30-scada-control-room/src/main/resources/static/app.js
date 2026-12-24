// The panel renders the served snapshot and nothing else; every string is a runtime-supplied
// value, so the DOM is built with textContent and never innerHTML.
const SVG_NS = 'http://www.w3.org/2000/svg'
const tilesHost = document.getElementById('tiles')
const alarmsHost = document.getElementById('alarms')
const runtimesHost = document.getElementById('runtimes')
const topoStage = document.getElementById('topo-stage')
const topoBody = document.getElementById('topo-body')
const topoDetail = document.getElementById('topo-detail')
const topoRtChips = document.getElementById('topo-rt-chips')
const topoStatus = document.getElementById('topo-status')
const topoClear = document.getElementById('topo-clear')
const topoGoal = document.getElementById('topo-goal')
const topoGoalTitle = document.getElementById('topo-goal-title')
const topoGoalCanvas = document.getElementById('topo-goal-canvas')

// The selection is the Kiali drill-down: one node at a time, null for the full picture. The
// graph rebuilds only when the served data changes, so a poll never restarts a particle or
// drops a selection mid-click. agentView holds the drilled agent pair whose detail replaced
// the sidebar; detailToken invalidates an in-flight agent fetch when the view moves on.
let selected = { kind: null, id: null }
let agentView = null
let detailToken = 0
// The goal view replaces the map while open: one goal at a time, its providers' step plans
// drawn as chains; goalToken invalidates an in-flight fetch when the view moves on.
let goalView = null
let goalToken = 0
let current = { agents: [], strips: [] }
let graphKey = ''
let chipKey = ''
let topoSvg = null
let baseHeight = 0
let zoom = 1

function el(tag, className, text) {
  const node = document.createElement(tag)
  if (className) node.className = className
  if (text != null) node.textContent = text
  return node
}

function tile(value, label) {
  const node = el('div', 'tile')
  node.append(el('div', 'v', value == null ? '—' : String(value)), el('div', 'k', label))
  return node
}

function ago(iso) {
  if (!iso) return ''
  const seconds = Math.max(0, Math.round((Date.now() - Date.parse(iso)) / 1000))
  return seconds < 60 ? seconds + 's ago' : Math.round(seconds / 60) + 'm ago'
}

function plural(count, word) {
  return count + ' ' + word + (count === 1 ? '' : 's')
}

function renderTiles(view) {
  tilesHost.replaceChildren()
  const tiles = view.tiles
  if (!tiles) {
    tilesHost.append(tile(null, 'feed degraded'))
    return
  }
  tilesHost.append(
    tile(tiles.eventsPerMinute, 'events / min'),
    tile(tiles.activeRuns, 'active runs'),
    tile(tiles.runtimesUp + ' / ' + tiles.runtimesTotal, 'runtimes up'),
    tile(tiles.failedLastHour, 'failed · 1h'))
}

function renderAlarms(alarms) {
  alarmsHost.replaceChildren()
  if (!alarms.length) {
    alarmsHost.append(el('div', 'empty', 'no alarms'))
    return
  }
  for (const alarm of alarms) {
    const row = el('div', 'alarm')
    row.append(
      el('span', 'sev sev-' + alarm.severity, alarm.severity),
      el('span', 'd', alarm.kind + ' — ' + alarm.detail),
      el('span', 'm', [alarm.runtime, alarm.runId].filter(Boolean).join(' · ')))
    alarmsHost.append(row)
  }
}

function renderRuntimes(runtimes) {
  runtimesHost.replaceChildren()
  if (!runtimes.length) {
    runtimesHost.append(el('div', 'empty', 'no runtimes registered'))
    return
  }
  for (const runtime of runtimes) {
    const dot = runtime.reachable == null ? 'dot-unknown' : runtime.reachable ? 'dot-up' : 'dot-down'
    const row = el('div', 'rt')
    row.append(
      el('span', 'dot ' + dot),
      el('span', null, runtime.identity),
      el('span', 'u', runtime.url + ' · ' + ago(runtime.probedAt)))
    runtimesHost.append(row)
  }
}

// --- the topology graph ------------------------------------------------------

const VB_W = 960
const TOP = 40
const RT_CX = 78
const GOAL_CX = 852
const R = 24
const CURVE = 160
const RT_GAP = 80
const GOAL_GAP = 68

const GV_ROW_H = 92
const GV_TOP = 30
const GV_LEFT_CX = 64
const GV_RT_CX = 190
const GV_CHAIN_X = 250
const GV_STEP_W = 132
const GV_STEP_H = 34
const GV_STEP_GAP = 44

function svgEl(tag, attrs) {
  const node = document.createElementNS(SVG_NS, tag)
  for (const [key, value] of Object.entries(attrs || {})) node.setAttribute(key, value)
  return node
}

function svgText(x, y, className, text, anchor) {
  const attrs = { x: x, y: y, class: className }
  if (anchor) attrs['text-anchor'] = anchor
  const node = svgEl('text', attrs)
  node.textContent = text
  return node
}

function short(text, max) {
  return text.length > max ? text.slice(0, max - 1) + '…' : text
}

function edgeState(agent) {
  if (!agent.reachable) return 'dead'
  if (agent.failed > 0) return 'failed'
  if (agent.running > 0) return 'flow'
  return 'idle'
}

function renderTopology(view) {
  const agents = view.agents || []
  const strips = view.runtimes || []
  current = { agents, strips }
  if (!agents.length) {
    topoStage.replaceChildren(el('div', 'empty',
      view.degraded ? 'the dashboard feed is degraded — no agent graph' : 'the dashboard carries no agents'))
    topoRtChips.replaceChildren()
    topoStatus.textContent = view.degraded ? 'feed degraded' : ''
    topoClear.hidden = true
    topoBody.classList.remove('open')
    topoDetail.replaceChildren()
    topoSvg = null
    graphKey = ''
    chipKey = ''
    return
  }
  const key = JSON.stringify([agents, strips])
  if (key !== graphKey) {
    buildGraph(agents, strips)
    graphKey = key
    const ids = strips.map((strip) => strip.identity)
    for (const agent of agents) {
      if (!ids.includes(agent.runtime)) ids.push(agent.runtime)
    }
    buildChips(ids)
    chipKey = ids.join('\n')
  }
  applySelection()
}

function buildGraph(agents, strips) {
  const runtimeIds = strips.map((strip) => strip.identity)
  for (const agent of agents) {
    if (!runtimeIds.includes(agent.runtime)) runtimeIds.push(agent.runtime)
  }
  const goals = [...new Set(agents.map((agent) => agent.goal))].sort()
  baseHeight = TOP + Math.max(runtimeIds.length * RT_GAP, goals.length * GOAL_GAP) + 46
  const svg = svgEl('svg', { role: 'img', 'aria-label': 'Runtime and goal topology' })
  topoSvg = svg
  svg.append(svgText(RT_CX, TOP - 16, 'topo-col', 'RUNTIMES', 'middle'))
  svg.append(svgText(GOAL_CX, TOP - 16, 'topo-col', 'GOALS SERVED', 'middle'))

  const rtCy = new Map(runtimeIds.map((id, index) => [id, TOP + index * RT_GAP + R]))
  const goalCy = new Map(goals.map((goal, index) => [goal, TOP + index * GOAL_GAP + R]))

  // Edges first, then their traffic particles and labels, so the nodes draw above all.
  for (const agent of agents) {
    const y1 = rtCy.get(agent.runtime)
    const y2 = goalCy.get(agent.goal)
    if (y1 == null || y2 == null) continue
    const x1 = RT_CX + R
    const x2 = GOAL_CX - R
    const volume = agent.running + agent.completed + agent.failed
    const d = `M ${x1} ${y1} C ${x1 + CURVE} ${y1}, ${x2 - CURVE} ${y2}, ${x2} ${y2}`
    const edge = svgEl('path', { class: 'topo-edge topo-edge--' + edgeState(agent), d: d,
      'stroke-width': (1 + Math.min(3.5, volume / 8)).toFixed(1) })
    edge.dataset.runtime = agent.runtime
    edge.dataset.goal = agent.goal
    svg.append(edge)
    // The edge is the agent, so it carries the drill-down: a wide invisible twin gives the
    // one-to-four-pixel stroke a clickable hit area.
    const hit = svgEl('path', { class: 'topo-edge-hit', d: d })
    hit.dataset.runtime = agent.runtime
    hit.dataset.goal = agent.goal
    const title = svgEl('title')
    title.textContent = `${agent.runtime} → ${agent.goal}: ${agent.running} running ·` +
      ` ${agent.completed} completed · ${agent.failed} failed`
    hit.append(title)
    hit.addEventListener('click', () => showAgent(agent.runtime, agent.goal))
    svg.append(hit)
    if (agent.running > 0) {
      const particle = svgEl('circle', { class: 'topo-particle', r: 3.5 })
      particle.append(svgEl('animateMotion', { dur: '1.8s', repeatCount: 'indefinite', path: d }))
      svg.append(particle)
    }
    const label = svgText((x1 + x2) / 2, (y1 + y2) / 2 - 6, 'topo-edge-label',
      `${agent.running} run · ${agent.completed} done · ${agent.failed} fail`, 'middle')
    label.dataset.runtime = agent.runtime
    label.dataset.goal = agent.goal
    svg.append(label)
  }

  for (const id of runtimeIds) {
    const strip = strips.find((entry) => entry.identity === id)
    const served = agents.filter((agent) => agent.runtime === id)
    const cy = rtCy.get(id)
    const health = strip == null || strip.reachable == null ? 'ring-unknown'
      : strip.reachable ? 'ring-up' : 'ring-down'
    const node = svgEl('g', { class: 'topo-node' })
    node.dataset.kind = 'rt'
    node.dataset.id = id
    node.append(svgEl('circle', { class: 'topo-ring ' + health, cx: RT_CX, cy: cy, r: R }))
    node.append(serverGlyph(RT_CX, cy))
    node.append(badge(RT_CX, cy, served.length))
    node.append(svgText(RT_CX, cy + R + 16, 'topo-name', short(id, 20), 'middle'))
    node.append(svgText(RT_CX, cy + R + 29, 'topo-sub', plural(served.length, 'goal'), 'middle'))
    const title = svgEl('title')
    title.textContent = id + (strip && strip.url ? '\n' + strip.url : '\nnot in the registry')
    node.append(title)
    wire(node, 'rt', id)
    svg.append(node)
  }

  for (const goal of goals) {
    const served = agents.filter((agent) => agent.goal === goal)
    const running = served.reduce((sum, agent) => sum + agent.running, 0)
    const failed = served.reduce((sum, agent) => sum + agent.failed, 0)
    const cy = goalCy.get(goal)
    const health = running > 0 ? 'ring-run' : failed > 0 ? 'ring-failed' : 'ring-idle'
    const node = svgEl('g', { class: 'topo-node' })
    node.dataset.kind = 'goal'
    node.dataset.id = goal
    node.append(svgEl('circle', { class: 'topo-ring ' + health, cx: GOAL_CX, cy: cy, r: R }))
    node.append(targetGlyph(GOAL_CX, cy))
    node.append(badge(GOAL_CX, cy, served.reduce((sum, agent) => sum + agent.running + agent.completed
      + agent.failed, 0)))
    node.append(svgText(GOAL_CX, cy + R + 16, 'topo-name', short(goal, 22), 'middle'))
    const title = svgEl('title')
    title.textContent = goal + '\nserved by ' + served.length + ' runtimes'
    node.append(title)
    node.addEventListener('click', () => openGoalView(goal))
    node.addEventListener('mouseenter', () => lightNeighbourhood('goal', goal))
    node.addEventListener('mouseleave', applySelection)
    svg.append(node)
  }

  topoStage.replaceChildren(svg)
  applyViewBox()
}

function serverGlyph(cx, cy) {
  const glyph = svgEl('g', { class: 'topo-glyph' })
  glyph.append(svgEl('rect', { x: cx - 9, y: cy - 8, width: 18, height: 7, rx: 2 }))
  glyph.append(svgEl('rect', { x: cx - 9, y: cy + 1, width: 18, height: 7, rx: 2 }))
  glyph.append(svgEl('circle', { cx: cx + 5, cy: cy - 4.5, r: 1.3 }))
  glyph.append(svgEl('circle', { cx: cx + 5, cy: cy + 4.5, r: 1.3 }))
  return glyph
}

function targetGlyph(cx, cy) {
  const glyph = svgEl('g')
  glyph.append(svgEl('circle', { class: 'topo-target', cx: cx, cy: cy, r: 9 }))
  glyph.append(svgEl('circle', { class: 'topo-target-core', cx: cx, cy: cy, r: 3 }))
  return glyph
}

function badge(cx, cy, count) {
  const group = svgEl('g')
  group.append(svgEl('circle', { class: 'topo-badge', cx: cx + R * 0.72, cy: cy - R * 0.72, r: 9 }))
  group.append(svgText(cx + R * 0.72, cy - R * 0.72 + 3, 'topo-badge-t', String(count), 'middle'))
  return group
}

function buildChips(runtimeIds) {
  topoRtChips.replaceChildren()
  for (const id of runtimeIds) {
    const chip = el('button', 'chip', short(id, 26))
    chip.dataset.id = id
    chip.title = id
    chip.addEventListener('click', () => selectNode('rt', id))
    topoRtChips.append(chip)
  }
}

function wire(node, kind, id) {
  node.addEventListener('click', () => selectNode(kind, id))
  node.addEventListener('mouseenter', () => lightNeighbourhood(kind, id))
  node.addEventListener('mouseleave', applySelection)
}

function selectNode(kind, id) {
  agentView = null
  const selecting = !(selected.kind === kind && selected.id === id)
  selected = selecting ? { kind, id } : { kind: null, id: null }
  applySelection()
  if (selecting) scrollNodeIntoView(kind, id)
}

// The stage scrolls inside its 460px window, so a selection made from a chip or a sidebar
// connection can name a node that is out of sight; the stage alone scrolls, never the page.
function scrollNodeIntoView(kind, id) {
  const node = topoStage.querySelector(`.topo-node[data-kind='${kind}'][data-id='${CSS.escape(id)}']`)
  if (!node) return
  const box = node.getBoundingClientRect()
  const stageBox = topoStage.getBoundingClientRect()
  if (box.top < stageBox.top || box.bottom > stageBox.bottom) {
    topoStage.scrollTop += box.top - stageBox.top - (stageBox.height - box.height) / 2
  }
}

function clearSelection() {
  agentView = null
  selected = { kind: null, id: null }
  applySelection()
}

function applySelection() {
  if (!topoSvg) return
  const filtering = selected.kind != null
  const liveRuntimes = new Set()
  const liveGoals = new Set()
  let shown = 0
  for (const edge of topoStage.querySelectorAll('.topo-edge')) {
    const on = !filtering || (selected.kind === 'rt'
      ? edge.dataset.runtime === selected.id
      : edge.dataset.goal === selected.id)
    edge.classList.toggle('topo-dim', !on)
    edge.classList.toggle('topo-edge--selected', agentView != null
      && edge.dataset.runtime === agentView.runtime && edge.dataset.goal === agentView.goal)
    if (on) {
      shown++
      liveRuntimes.add(edge.dataset.runtime)
      liveGoals.add(edge.dataset.goal)
    }
  }
  for (const hit of topoStage.querySelectorAll('.topo-edge-hit')) {
    const on = !filtering || (selected.kind === 'rt'
      ? hit.dataset.runtime === selected.id
      : hit.dataset.goal === selected.id)
    hit.classList.toggle('topo-dim', !on)
  }
  for (const label of topoStage.querySelectorAll('.topo-edge-label')) {
    label.classList.toggle('shown', filtering && (selected.kind === 'rt'
      ? label.dataset.runtime === selected.id
      : label.dataset.goal === selected.id))
  }
  for (const node of topoStage.querySelectorAll('.topo-node')) {
    const live = node.dataset.kind === 'rt' ? liveRuntimes.has(node.dataset.id)
      : liveGoals.has(node.dataset.id)
    node.classList.toggle('topo-dim', filtering && !live)
  }
  for (const chip of topoRtChips.querySelectorAll('.chip')) {
    chip.classList.toggle('chip-active', selected.kind === 'rt' && chip.dataset.id === selected.id)
  }
  topoClear.hidden = !filtering
  topoStatus.textContent = [plural(shown, 'edge'), plural(liveRuntimes.size, 'runtime'),
    plural(liveGoals.size, 'goal')].join(' · ') + (filtering ? ' · selected ' + selected.id : '')
  renderDetail()
}

// Hover is transient: it lights the node's neighbourhood and then hands the dimming back to
// the standing selection.
function lightNeighbourhood(kind, id) {
  if (!topoSvg) return
  const near = new Set([kind + ':' + id])
  for (const edge of topoStage.querySelectorAll('.topo-edge')) {
    const touches = kind === 'rt' ? edge.dataset.runtime === id : edge.dataset.goal === id
    edge.classList.toggle('topo-dim', !touches)
    if (touches) {
      near.add(kind === 'rt' ? 'goal:' + edge.dataset.goal : 'rt:' + edge.dataset.runtime)
    }
  }
  for (const node of topoStage.querySelectorAll('.topo-node')) {
    node.classList.toggle('topo-dim', !near.has(node.dataset.kind + ':' + node.dataset.id))
  }
}

function renderDetail() {
  if (agentView) return
  topoDetail.replaceChildren()
  if (selected.kind == null) {
    topoBody.classList.remove('open')
    return
  }
  topoBody.classList.add('open')
  const { agents, strips } = current
  const head = el('div', 'detail-head')
  head.append(el('span', 'detail-kind', 'RUNTIME'))
  const close = el('button', 'detail-close', '✕')
  close.addEventListener('click', clearSelection)
  head.append(close)
  topoDetail.append(head)
  topoDetail.append(el('div', 'detail-name', selected.id))

  if (selected.kind === 'rt') {
    const strip = strips.find((entry) => entry.identity === selected.id)
    const served = agents.filter((agent) => agent.runtime === selected.id)
    topoDetail.append(el('div', 'detail-status',
      strip == null ? 'not in the registry'
        : strip.reachable == null ? 'probing…'
          : strip.reachable ? 'reachable · probed ' + ago(strip.probedAt) : 'unreachable'))
    topoDetail.append(detailRow('url', strip ? strip.url : null))
    topoDetail.append(detailRow('goals served', served.length))
    topoDetail.append(detailRow('runs in flight', served.reduce((sum, agent) => sum + agent.running, 0)))
    topoDetail.append(detailRow('completed', served.reduce((sum, agent) => sum + agent.completed, 0)))
    topoDetail.append(detailRow('failed', served.reduce((sum, agent) => sum + agent.failed, 0)))
    topoDetail.append(el('div', 'detail-sec', 'SERVES · click to inspect the agent'))
    for (const agent of served) {
      topoDetail.append(connRow(agent.goal,
        `${agent.running} run · ${agent.completed} done · ${agent.failed} fail`,
        'inspect ' + selected.id + ' → ' + agent.goal,
        () => showAgent(selected.id, agent.goal)))
    }
  }
}

function detailRow(key, value) {
  const row = el('div', 'detail-row')
  row.append(el('span', 'k', key), el('span', 'v', value == null ? '—' : String(value)))
  return row
}

function connRow(name, counts, title, onClick) {
  const row = el('div', 'detail-conn')
  row.append(el('span', 'n', name), el('span', 'c', counts))
  row.title = title
  row.addEventListener('click', onClick)
  return row
}

async function showAgent(runtime, goal) {
  agentView = { runtime, goal }
  applySelection()
  const token = ++detailToken
  topoBody.classList.add('open')
  topoDetail.replaceChildren(el('div', 'detail-load', 'reading the agent…'))
  try {
    const response = await fetch('/api/control-room/agent?runtime=' + encodeURIComponent(runtime)
      + '&goal=' + encodeURIComponent(goal))
    if (!response.ok) throw new Error('HTTP ' + response.status)
    const detail = await response.json()
    if (token === detailToken) renderAgentDetail(detail)
  }
  catch (error) {
    if (token === detailToken) {
      topoDetail.replaceChildren(el('div', 'detail-load', 'the agent detail failed: ' + error.message))
    }
  }
}

function renderAgentDetail(detail) {
  topoDetail.replaceChildren()
  const back = el('button', 'detail-back', '← back')
  back.addEventListener('click', () => {
    agentView = null
    detailToken++
    applySelection()
  })
  topoDetail.append(back)
  const head = el('div', 'detail-head')
  head.append(el('span', 'detail-kind', 'AGENT'))
  const close = el('button', 'detail-close', '✕')
  close.addEventListener('click', clearSelection)
  head.append(close)
  topoDetail.append(head)
  topoDetail.append(el('div', 'detail-name', detail.goal))
  const executedBy = el('div', 'agent-line')
  executedBy.append(document.createTextNode('executed by '), el('b', null, detail.runtime))
  topoDetail.append(executedBy)
  topoDetail.append(el('div', 'detail-status',
    (detail.reachable ? 'reachable' : 'unreachable') + (detail.platform ? ' · ' + detail.platform : '')))

  topoDetail.append(el('div', 'detail-sec', 'LAST RUN'))
  const run = detail.lastRun
  if (run) {
    const done = run.steps.filter((step) => step.state === 'completed').length
    topoDetail.append(el('div', 'detail-status',
      run.runId + ' · ' + (run.status || '?') + ' · ' + done + '/' + run.steps.length + ' steps'))
    for (const step of run.steps) {
      const row = el('div', 'step step-' + step.state)
      row.append(el('span', 'st', step.state), el('span', 'nm', step.name))
      topoDetail.append(row)
    }
  }
  else {
    topoDetail.append(el('div', 'detail-status', 'no run recorded'))
  }

  topoDetail.append(el('div', 'detail-sec', 'ACTIONS'))
  topoDetail.append(tagList(detail.actions))
  topoDetail.append(el('div', 'detail-sec', 'TOOL GROUPS'))
  topoDetail.append(tagList(detail.toolGroups))
  topoDetail.append(el('div', 'detail-sec', 'SKILLS'))
  topoDetail.append(tagList(detail.skills))
  topoDetail.append(el('div', 'detail-sec', 'MODELS · ' + detail.models.length))
  topoDetail.append(tagList(detail.models, true))
  if (detail.degradedReason) {
    topoDetail.append(el('div', 'detail-note', 'partially degraded: ' + detail.degradedReason))
  }
}

function tagList(values, scroll) {
  if (!values.length) return el('div', 'detail-status', 'none')
  const wrap = el('div', 'tagwrap' + (scroll ? ' tagwrap-scroll' : ''))
  for (const value of values) wrap.append(el('span', 'tag', value))
  return wrap
}

function applyViewBox() {
  if (!topoSvg) return
  const w = VB_W / zoom
  const h = baseHeight / zoom
  topoSvg.setAttribute('viewBox', `${(VB_W - w) / 2} ${(baseHeight - h) / 2} ${w} ${h}`)
}

document.getElementById('topo-zoom-in').addEventListener('click', () => {
  zoom = Math.min(3, zoom * 1.25)
  applyViewBox()
})
document.getElementById('topo-zoom-out').addEventListener('click', () => {
  zoom = Math.max(0.5, zoom / 1.25)
  applyViewBox()
})
document.getElementById('topo-zoom-fit').addEventListener('click', () => {
  zoom = 1
  applyViewBox()
})
topoClear.addEventListener('click', clearSelection)
document.getElementById('topo-goal-back').addEventListener('click', closeGoalView)
document.addEventListener('keydown', (event) => {
  if (event.key !== 'Escape') return
  if (goalView != null) closeGoalView()
  else if (selected.kind != null) clearSelection()
})

async function openGoalView(goal) {
  goalView = goal
  agentView = null
  const token = ++goalToken
  document.getElementById('topo-bar').hidden = true
  document.getElementById('topo-chips').hidden = true
  topoBody.hidden = true
  document.getElementById('topo-legend').hidden = true
  topoGoal.hidden = false
  topoGoalTitle.textContent = goal + ' · reading the providers…'
  topoGoalCanvas.replaceChildren(el('div', 'detail-load', 'reading the providers…'))
  try {
    const response = await fetch('/api/control-room/goal?goal=' + encodeURIComponent(goal))
    if (!response.ok) throw new Error('HTTP ' + response.status)
    const detail = await response.json()
    if (token === goalToken) renderGoalCanvas(detail)
  }
  catch (error) {
    if (token === goalToken) {
      topoGoalCanvas.replaceChildren(el('div', 'detail-load', 'the goal detail failed: ' + error.message))
    }
  }
}

function closeGoalView() {
  goalView = null
  goalToken++
  topoGoal.hidden = true
  document.getElementById('topo-bar').hidden = false
  document.getElementById('topo-chips').hidden = false
  topoBody.hidden = false
  document.getElementById('topo-legend').hidden = false
  applySelection()
}

function renderGoalCanvas(detail) {
  const providers = detail.providers
  const totals = providers.reduce((sum, provider) => ({
    running: sum.running + provider.running,
    completed: sum.completed + provider.completed,
    failed: sum.failed + provider.failed
  }), { running: 0, completed: 0, failed: 0 })
  topoGoalTitle.textContent = detail.goal + ' · ' + plural(providers.length, 'runtime') + ' · ' +
    totals.running + ' in flight · ' + totals.completed + ' done · ' + totals.failed + ' failed'
  topoGoalCanvas.replaceChildren()
  if (!providers.length) {
    topoGoalCanvas.append(el('div', 'empty', 'no runtime serves this goal'))
    return
  }
  topoGoalCanvas.append(buildGoalSvg(detail))
  if (detail.degradedReason) {
    topoGoalCanvas.append(el('div', 'detail-note', 'partially degraded: ' + detail.degradedReason))
  }
}

function buildGoalSvg(detail) {
  const providers = detail.providers
  const maxSteps = Math.max(1, ...providers.map((provider) => (provider.lastRun ? provider.lastRun.steps.length : 0)))
  const width = GV_CHAIN_X + maxSteps * (GV_STEP_W + GV_STEP_GAP) + 30
  const height = GV_TOP + providers.length * GV_ROW_H + 8
  // Natural pixel size, no width scaling: long chains scroll inside the stage instead of shrinking.
  const svg = svgEl('svg', { width: width, height: height, viewBox: `0 0 ${width} ${height}`, role: 'img',
    'aria-label': 'Step plans of the runtimes serving ' + detail.goal })
  const marker = svgEl('marker', { id: 'topo-arrow', viewBox: '0 0 10 10', refX: 9, refY: 5,
    markerWidth: 6, markerHeight: 6, orient: 'auto' })
  marker.append(svgEl('path', { d: 'M 0 0 L 10 5 L 0 10 z', class: 'topo-arrow' }))
  const defs = svgEl('defs')
  defs.append(marker)
  svg.append(defs)

  const goalCy = GV_TOP + providers.length * GV_ROW_H / 2
  const running = providers.reduce((sum, provider) => sum + provider.running, 0)
  const failed = providers.reduce((sum, provider) => sum + provider.failed, 0)
  const ring = running > 0 ? 'ring-run' : failed > 0 ? 'ring-failed' : 'ring-idle'
  const goalNode = svgEl('g', { class: 'topo-node' })
  goalNode.append(svgEl('circle', { class: 'topo-ring ' + ring, cx: GV_LEFT_CX, cy: goalCy, r: R }))
  goalNode.append(targetGlyph(GV_LEFT_CX, goalCy))
  goalNode.append(svgText(GV_LEFT_CX, goalCy + R + 16, 'topo-name', short(detail.goal, 18), 'middle'))
  svg.append(goalNode)

  providers.forEach((provider, index) => {
    const rowCy = GV_TOP + index * GV_ROW_H + GV_ROW_H / 2
    const state = providerState(provider)
    const x1 = GV_LEFT_CX + R
    const x2 = GV_RT_CX - 20
    const d = `M ${x1} ${goalCy} C ${x1 + 45} ${goalCy}, ${x2 - 45} ${rowCy}, ${x2} ${rowCy}`
    const volume = provider.running + provider.completed + provider.failed
    const edge = svgEl('path', { class: 'topo-edge topo-edge--' + state, d: d,
      'stroke-width': (1 + Math.min(3.5, volume / 8)).toFixed(1) })
    const title = svgEl('title')
    title.textContent = provider.runtime + (provider.platform ? ' · ' + provider.platform : '') +
      '\n' + provider.running + ' running · ' + provider.completed + ' completed · ' + provider.failed + ' failed'
    edge.append(title)
    svg.append(edge)
    if (provider.running > 0) {
      const particle = svgEl('circle', { class: 'topo-particle', r: 3.5 })
      particle.append(svgEl('animateMotion', { dur: '1.8s', repeatCount: 'indefinite', path: d }))
      svg.append(particle)
    }

    const health = provider.reachable == null ? 'ring-unknown' : provider.reachable ? 'ring-up' : 'ring-down'
    const rtNode = svgEl('g', { class: 'topo-node' })
    rtNode.append(svgEl('circle', { class: 'topo-ring ' + health, cx: GV_RT_CX, cy: rowCy, r: 20 }))
    rtNode.append(serverGlyph(GV_RT_CX, rowCy))
    rtNode.append(svgText(GV_RT_CX, rowCy + 34, 'topo-name', short(provider.runtime, 15), 'middle'))
    svg.append(rtNode)

    if (!provider.lastRun || !provider.lastRun.steps.length) {
      svg.append(svgText(GV_CHAIN_X, rowCy + 4, 'topo-sub', 'no run recorded'))
      return
    }
    provider.lastRun.steps.forEach((step, i) => {
      const x = GV_CHAIN_X + i * (GV_STEP_W + GV_STEP_GAP)
      const y = rowCy - GV_STEP_H / 2
      const rect = svgEl('rect', { x: x, y: y, width: GV_STEP_W, height: GV_STEP_H, rx: 8,
        class: 'topo-step topo-step--' + stepStateClass(step.state) })
      const dur = fmtDur(step.startMillis, step.endMillis)
      const stepTitle = svgEl('title')
      stepTitle.textContent = step.name + '\n' + step.state + (dur ? ' · ' + dur : '')
      rect.append(stepTitle)
      svg.append(rect)
      svg.append(svgText(x + 8, y + 14, 'topo-step-t', short(step.name, 16)))
      if (dur) svg.append(svgText(x + 8, y + 27, 'topo-step-d', dur))
    })
    svg.append(svgEl('line', { class: 'topo-step-edge', x1: GV_RT_CX + 20, y1: rowCy, x2: GV_CHAIN_X, y2: rowCy }))
    for (let i = 1; i < provider.lastRun.steps.length; i++) {
      const prev = GV_CHAIN_X + (i - 1) * (GV_STEP_W + GV_STEP_GAP) + GV_STEP_W
      const next = GV_CHAIN_X + i * (GV_STEP_W + GV_STEP_GAP)
      svg.append(svgEl('line', { class: 'topo-step-edge', x1: prev, y1: rowCy, x2: next, y2: rowCy }))
    }
  })
  return svg
}

function providerState(provider) {
  if (!provider.reachable) return 'dead'
  if (provider.failed > 0) return 'failed'
  if (provider.running > 0) return 'flow'
  return 'idle'
}

function stepStateClass(state) {
  return state === 'completed' || state === 'running' || state === 'failed' ? state : 'idle'
}

function fmtDur(start, end) {
  if (start == null || end == null) return ''
  const ms = end - start
  return ms < 1000 ? ms + 'ms' : ms < 60000 ? (ms / 1000).toFixed(1) + 's' : Math.round(ms / 60000) + 'm'
}

async function poll() {
  try {
    const response = await fetch('/api/control-room')
    if (!response.ok) throw new Error('HTTP ' + response.status)
    const view = await response.json()
    document.getElementById('asof').textContent =
      'as of ' + (view.asOf ? new Date(view.asOf).toLocaleTimeString() : '—')
    const degraded = document.getElementById('degraded')
    degraded.style.display = view.degraded ? 'inline-block' : 'none'
    degraded.title = view.degradedReason || ''
    renderTiles(view)
    renderAlarms(view.alarms || [])
    renderRuntimes(view.runtimes || [])
    renderTopology(view)
  } catch (error) {
    document.getElementById('asof').textContent = 'panel lost its feed: ' + error.message
  }
}

poll()
setInterval(poll, 2000)
