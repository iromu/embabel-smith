// The page's logic: ask the module which goals it would accept, run the one the page chose, and
// hand each run's wire messages to the renderer's processor. The renderer bundle
// (renderer-bundle.js) provides window.renderA2ui, which processes the messages and mounts the
// surface; everything below only talks to the module that served the page, so the request is
// same-origin and needs no cross-origin grant.
const surfaceHost = document.getElementById('surface')

// The goal the current surface belongs to: a dispatched action names it, so the run an action
// starts is a run of the same goal.
let currentGoal = null

async function fetchJson(url, options) {
  const response = await fetch(url, options)
  if (!response.ok) {
    throw new Error(`${url} returned ${response.status}`)
  }
  return response.json()
}

function showError(error) {
  surfaceHost.innerHTML = `<p class="hint">The run could not be rendered: ${error.message}</p>`
}

// Renders one run's messages and subscribes to the NEW surface's actions. Every generation of
// the surface gets its own subscription: a run that follows an action renders its own surface,
// and that surface dispatches too.
async function render(messages) {
  surfaceHost.innerHTML = ''
  const { surface } = await window.renderA2ui(surfaceHost, messages)
  // A dispatched action is a new run, never a resume: the page posts the action's message, its
  // resolved context and the goal the surface belongs to, and the run's messages replace the
  // surface.
  surface.onAction.subscribe(async (action) => {
    try {
      const response = await fetchJson('/api/action', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          userMessage: action.userMessage,
          context: action.context,
          metadata: { goal: currentGoal },
        }),
      })
      await render(response)
    }
    catch (error) {
      showError(error)
    }
  })
}

async function runGoal(goal) {
  // The page renders one run: the module composes the messages from the run's trace record and
  // the pack's declaration, and the array comes back whole (D10 — one response, not a stream).
  currentGoal = goal
  const messages = await fetchJson(`/api/run?goal=${encodeURIComponent(goal)}`)
  await render(messages)
}

async function boot() {
  const goals = await fetchJson('/api/goals')
  if (goals.length === 1) {
    await runGoal(goals[0])
    return
  }
  // The source exports several goals, and a goal-less run is refused: the page offers one
  // button per goal and runs the one the person chose.
  for (const goal of goals) {
    const button = document.createElement('button')
    button.textContent = goal
    button.addEventListener('click', () => {
      runGoal(goal).catch(showError)
    })
    surfaceHost.appendChild(button)
  }
}

boot().catch(showError)
