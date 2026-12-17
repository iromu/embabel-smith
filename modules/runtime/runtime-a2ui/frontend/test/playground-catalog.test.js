// The copied playground catalog through the shipped surface: the Q3 sales dashboard the
// a2ui-playground generates is fed the way the runtime would serve it — the surface names the
// basic catalog the shipped catalog extends — and the ported components must carry the
// dashboard's content. The processing mirrors the headless renderer test in
// surface-flows.test.js: one MessageProcessor over the shipped catalog, mounted through the
// same child walk the renderer performs.
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import { ComponentContext, MessageProcessor } from '@a2ui/web_core/v1_0'
import { createApp, h, nextTick } from 'vue'
import { surfaceCatalog } from '../src/catalog.js'

function dashboardOperations() {
  // Vitest runs in the frontend dir the Maven build works in, so the fixture resolves from the
  // process's working directory.
  const path = resolve(process.cwd(), 'test/fixtures/q3-dashboard.json')
  return JSON.parse(readFileSync(path, 'utf8'))
}

// The shipped A2UIDeferredChild walk, headless: look each component up in the surface's model,
// render it through the catalog's Vue implementation, and hand that implementation a
// ComponentContext plus a buildChild that inherits this child's basePath.
function SurfaceView(surface) {
  return {
    setup() {
      const makeBuildChild = (basePath) => (id, childBasePath) => {
        const effective = childBasePath ?? basePath
        const component = surface.componentsModel.get(id)
        if (!component) {
          return h('div', '…')
        }
        const implementation = surface.catalog.components.get(component.type)
        if (!implementation?.render) {
          return h('div', { style: { color: 'red' } }, `Unknown component: ${component.type}`)
        }
        return h(implementation.render, {
          context: new ComponentContext(surface, id, effective),
          buildChild: makeBuildChild(effective),
        })
      }
      return () => makeBuildChild('/')('root', '/')
    },
  }
}

let app = null

async function renderDashboard() {
  const operations = dashboardOperations()
  const processor = new MessageProcessor([surfaceCatalog])
  processor.processMessages(operations)
  const surfaceId = operations.find((operation) => operation.createSurface).createSurface.surfaceId
  const surface = processor.model.getSurface(surfaceId)
  const container = document.createElement('div')
  document.body.appendChild(container)
  app = createApp(SurfaceView(surface))
  app.mount(container)
  await nextTick()
  await nextTick()
  return container
}

afterEach(() => {
  app?.unmount()
  app = null
  document.body.innerHTML = ''
})

describe('the copied playground catalog', () => {
  it('carries the dashboard heading, KPIs, chart, table and profile cards', async () => {
    const el = await renderDashboard()
    const text = el.textContent
    // The heading carries the title, the eyebrow and the subtitle.
    expect(text).toContain('Q3 Global Regional Sales Performance')
    expect(text).toContain('Executive Dashboard')
    expect(text).toContain('Consolidated performance across North America')
    // The KPI grid: every stat's label, value and caption.
    expect(text).toContain('Total Q3 Revenue')
    expect(text).toContain('$24.8M')
    expect(text).toContain('+12.4%')
    expect(text).toContain('Target Attainment')
    expect(text).toContain('104.2%')
    expect(text).toContain('Top Region')
    expect(text).toContain('North America')
    expect(text).toContain('45% of total sales')
    expect(text).toContain('Fastest Growing')
    expect(text).toContain('Asia-Pacific')
    // The chart section carries the BarChart's own title and subtitle.
    expect(text).toContain('Revenue & Target Comparison')
    expect(text).toContain('Regional Revenue vs Target (USD Millions)')
    expect(text).toContain('Q3 2024 Actual vs Quota')
    // The table formats revenue as currency and quota as percent.
    expect(text).toContain('Regional Performance Detail')
    expect(text).toContain('4 rows')
    expect(text).toContain('$11,200,000')
    expect(text).toContain('106.7%')
    expect(text).toContain('24.8%')
    // The profile cards.
    expect(text).toContain('Regional Sales Leads')
    expect(text).toContain('Marcus Vance')
    expect(text).toContain('VP Sales, North America')
    expect(text).toContain('Enterprise Accounts')
    expect(text).toContain('Closed $4.2M key financial services renewal')
    expect(text).toContain('Li Wei')
    expect(text).toContain('Sofia Ortiz')
    expect(text).toContain('118%')
    // The caption.
    expect(text).toContain('Illustrative data')
    // No component the catalog does not carry may slip through the walk.
    expect(text).not.toContain('Unknown component')
  })

  it('sorts the table by a column when its header is clicked', async () => {
    const el = await renderDashboard()
    // The chart falls back to a table of its data when chart.js has not loaded (jsdom), so the
    // sort test scopes to the table whose headers are buttons — the DataTable's.
    const table = [...el.querySelectorAll('table')].find((candidate) => candidate.querySelector('th button'))
    expect(table).toBeDefined()
    const revenueHeader = [...table.querySelectorAll('th button')].find((button) =>
      button.textContent.includes('Revenue'),
    )
    expect(revenueHeader).toBeDefined()
    revenueHeader.click()
    await nextTick()
    let rows = [...table.querySelectorAll('tbody tr')]
    // Ascending: the smallest revenue first.
    expect(rows[0].textContent).toContain('Latin America')
    revenueHeader.click()
    await nextTick()
    rows = [...table.querySelectorAll('tbody tr')]
    expect(rows[0].textContent).toContain('North America')
  })
})
