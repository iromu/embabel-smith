// The page's goal flow, driven through app.js itself with the network and the renderer stubbed:
// boot offers the goals the module would accept — one button each, or the single goal run
// directly — and every generation of the surface dispatches its actions carrying the current
// goal. The re-subscription case is the regression the page once carried: the old page
// subscribed once at boot, so the surface a run replaced was never subscribed and chained
// actions were silently dropped.
import { afterEach, describe, expect, it, vi } from 'vitest'

const APP_URL = new URL('../../src/main/resources/static/app.js', import.meta.url).href

// A fake surface: the page only ever calls onAction.subscribe, so the fake hands its handlers
// back for the test to dispatch through.
function fakeSurface() {
  const handlers = []
  return {
    onAction: {
      subscribe(callback) {
        handlers.push(callback)
        return { unsubscribe() {} }
      },
    },
    dispatch: (action) => Promise.all(handlers.map((handler) => handler(action))),
  }
}

// Installs the stubbed fetch and renderer around one page load. Every renderA2ui call pushes a
// fresh fake surface, so the test can dispatch through each generation in turn.
function installPage(goals) {
  const fetchCalls = []
  const surfaces = []
  vi.stubGlobal('fetch', (url, options) => {
    fetchCalls.push({ url, options })
    const payload = url === '/api/goals' ? goals : { served: url }
    return Promise.resolve({ ok: true, json: () => Promise.resolve(payload) })
  })
  window.renderA2ui = async (container) => {
    const surface = fakeSurface()
    surfaces.push(surface)
    const marker = document.createElement('div')
    marker.className = 'fake-surface'
    container.appendChild(marker)
    return { surface }
  }
  return { fetchCalls, surfaces }
}

// app.js is a classic script, so each load re-evaluates it as a fresh module: resetModules
// clears the registry, and the dynamic import runs boot() against the stubs above.
async function loadPage() {
  vi.resetModules()
  await import(APP_URL)
}

async function waitFor(predicate, what) {
  for (let attempt = 0; attempt < 100; attempt += 1) {
    if (predicate()) return
    await new Promise((resolve) => setTimeout(resolve, 5))
  }
  throw new Error(`timed out waiting for ${what}`)
}

function postedBodies(fetchCalls) {
  return fetchCalls
    .filter((call) => call.options && call.options.method === 'POST')
    .map((call) => JSON.parse(call.options.body))
}

describe('the page offers the goals and carries them through actions', () => {
  afterEach(() => {
    document.body.innerHTML = ''
    delete window.renderA2ui
    vi.unstubAllGlobals()
  })

  it('offers a button per goal and runs only the chosen one', async () => {
    document.body.innerHTML = '<div id="surface"></div>'
    const { fetchCalls } = installPage(['alphaGoal', 'betaGoal'])
    await loadPage()
    await waitFor(() => document.querySelectorAll('#surface button').length === 2, 'the goals to be offered')
    // Offering is not running: the only request so far is the offering itself.
    expect(fetchCalls.map((call) => call.url)).toEqual(['/api/goals'])
    const beta = [...document.querySelectorAll('#surface button')].find((b) => b.textContent === 'betaGoal')
    beta.click()
    await waitFor(() => fetchCalls.length === 2, 'the chosen goal to run')
    expect(fetchCalls[1].url).toBe('/api/run?goal=betaGoal')
  })

  it('runs a single offered goal without any interaction', async () => {
    document.body.innerHTML = '<div id="surface"></div>'
    const { fetchCalls, surfaces } = installPage(['soloGoal'])
    await loadPage()
    await waitFor(() => fetchCalls.length === 2, 'the single goal to run')
    expect(fetchCalls[1].url).toBe('/api/run?goal=soloGoal')
    await waitFor(() => surfaces.length === 1, 'the surface to mount')
    expect(document.querySelectorAll('#surface button')).toHaveLength(0)
  })

  it('a dispatched action posts the current goal in its metadata', async () => {
    document.body.innerHTML = '<div id="surface"></div>'
    const { fetchCalls, surfaces } = installPage(['soloGoal'])
    await loadPage()
    await waitFor(() => surfaces.length === 1, 'the surface to mount')
    await surfaces[0].dispatch({ userMessage: 'go' })
    await waitFor(() => postedBodies(fetchCalls).length === 1, 'the action to be posted')
    const body = postedBodies(fetchCalls)[0]
    expect(body.userMessage).toBe('go')
    expect(body.metadata.goal).toBe('soloGoal')
  })

  it('a second-generation surface still dispatches, carrying the same goal', async () => {
    // The regression: the old page subscribed the boot surface's actions once, so the
    // surface the first action's run replaced was never subscribed and its actions went
    // nowhere. Here the second dispatch must post too.
    document.body.innerHTML = '<div id="surface"></div>'
    const { fetchCalls, surfaces } = installPage(['alphaGoal', 'betaGoal'])
    await loadPage()
    await waitFor(() => document.querySelectorAll('#surface button').length === 2, 'the goals to be offered')
    const alpha = [...document.querySelectorAll('#surface button')].find((b) => b.textContent === 'alphaGoal')
    alpha.click()
    await waitFor(() => surfaces.length === 1, 'the first surface to mount')
    await surfaces[0].dispatch({ userMessage: 'first' })
    await waitFor(() => surfaces.length === 2, 'the replaced surface to mount')
    await surfaces[1].dispatch({ userMessage: 'second' })
    await waitFor(() => postedBodies(fetchCalls).length === 2, 'the second action to be posted')
    const bodies = postedBodies(fetchCalls)
    expect(bodies.map((body) => body.userMessage)).toEqual(['first', 'second'])
    expect(bodies.map((body) => body.metadata.goal)).toEqual(['alphaGoal', 'alphaGoal'])
  })
})
