// The page's logic: load the showcase surface, turn a submitted action into the follow-up run it
// starts, and surface the platform facts the embabel-agent webmvc dependency exposes. The renderer
// bundle (renderer-bundle.js) provides window.renderA2ui; everything below only talks HTTP.
const surfaceHost = document.getElementById('surface')
const resultHost = document.getElementById('result')
const resultHint = document.querySelector('#result-panel .hint')
const platformHost = document.getElementById('platform')

async function fetchJson(url, options) {
  const response = await fetch(url, options)
  if (!response.ok) {
    throw new Error(`${url} returned ${response.status}`)
  }
  return response.json()
}

async function boot() {
  const messages = await fetchJson('/api/showcase')
  const { surface } = await window.renderA2ui(surfaceHost, messages)
  surface.onAction.subscribe(async (action) => {
    if (action.name !== 'submit') {
      return
    }
    // The run takes seconds, so the panel says so while the request is in flight.
    resultHost.innerHTML = ''
    resultHint.style.display = ''
    resultHint.textContent = 'Running the agent...'
    try {
      const followUp = await fetchJson('/api/action', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ action: action.name, context: action.context }),
      })
      resultHint.style.display = 'none'
      await window.renderA2ui(resultHost, followUp)
    } catch (error) {
      resultHint.textContent = `The run could not complete: ${error.message}`
    }
  })
}

async function loadPlatform() {
  let info
  try {
    info = await fetchJson('/api/v1/platform-info')
  } catch {
    platformHost.innerHTML =
      '<p class="hint">The platform endpoints come from the embabel-agent webmvc starter and answer only ' +
      'when the Spring Boot app is running (<code>mvn spring-boot:run</code>).</p>'
    return
  }
  const models = (info.models || []).map((m) => m.name).join(', ') || 'none configured'
  platformHost.innerHTML = `
    <div class="platform-grid">
      <div class="stat"><b>${info.name ?? '?'}</b><span>platform</span></div>
      <div class="stat"><b>${info.agentCount ?? 0}</b><span>agents</span></div>
      <div class="stat"><b>${info.actionCount ?? 0}</b><span>actions</span></div>
      <div class="stat"><b>${info.goalCount ?? 0}</b><span>goals</span></div>
    </div>
    <p class="models">Models: ${models}</p>`
}

boot()
loadPlatform()
