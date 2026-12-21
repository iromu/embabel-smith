// The surface's catalog: the v1.0 basic catalog — the one the emitter composes, under the id
// the emitter's createSurface names — carrying its 18 Lit-native components, extended with the
// two response widgets the format owns and the basic catalog lacks: Code and Chart. The custom
// entries are WebComponentImplementations — a custom element and a Zod schema — so the
// official <a2ui-surface> renderer draws them like any basic component, and web_core registers
// their tags through registerUniversalElement at render time.
import { DynamicStringSchema, DynamicValueSchema } from '@a2ui/web_core/v1_0'
import { basicCatalog } from '@a2ui/web_core/catalogs/basic/v1'
import { A2uiLitElement } from '@a2ui/web_core/universal'
import { Chart, registerables, type ChartConfiguration } from 'chart.js'
import { html, nothing } from 'lit'
import { z } from 'zod'

Chart.register(...registerables)

// The emitter's Code widget: the field's text and whether it starts folded.
const codeSchema = z.object({
  text: DynamicStringSchema,
  collapsible: z.boolean().optional(),
})

class A2uiCodeElement extends A2uiLitElement {
  static tagName = 'a2ui-code'

  render() {
    // The controller's props shape is inferred from a bare ComponentApi schema and carries
    // no keys, so the resolved props are read as the record the data model produces.
    const props = (this.controller?.props ?? {}) as Record<string, unknown>
    const text = typeof props.text === 'string' ? props.text : String(props.text ?? '')
    const block = html`<pre
      style="margin: 0; padding: 8px 10px; overflow-x: auto; border-radius: 6px; background: rgba(15, 23, 42, 0.06)"
    ><code style="font-family: ui-monospace, monospace; font-size: 0.85rem; white-space: pre-wrap">${text}</code></pre>`
    if (props.collapsible) {
      return html`<details style="margin: 0"><summary style="cursor: pointer; font-weight: 600; margin-bottom: 4px">Code</summary>${block}</details>`
    }
    return block
  }
}

// The emitter's Chart widget: the kind it decided, the title, the rows it points the data
// model at, and the label column and numeric series it read out of them.
const chartSchema = z.object({
  chartType: z.enum(['bar', 'line', 'pie']).optional(),
  title: DynamicStringSchema.optional(),
  data: DynamicValueSchema.optional(),
  xKey: DynamicStringSchema.optional(),
  series: z.array(z.string()).optional(),
})

const MUTED = '#71717a'

class A2uiChartElement extends A2uiLitElement {
  static tagName = 'a2ui-chart'

  chart: Chart | null = null
  chartFailed = false
  lastConfig: string | null = null

  // The canvas exists only once lit has rendered it, so the chart is (re)built in updated()
  // against the props the controller resolved.
  updated() {
    const props = (this.controller?.props ?? {}) as Record<string, unknown>
    const rows = (Array.isArray(props.data) ? props.data : []) as Array<Record<string, unknown>>
    const config = rows.length ? this.#configOf(props, rows) : null
    const serialized = JSON.stringify(config)
    if (serialized === this.lastConfig) {
      return
    }
    this.lastConfig = serialized
    this.chart?.destroy()
    this.chart = null
    if (!config) {
      return
    }
    const canvas = this.renderRoot.querySelector('canvas')
    if (!canvas) {
      return
    }
    try {
      this.chart = new Chart(canvas, config)
    }
    catch {
      // No 2D context (a headless environment): the widget degrades to its data as a table.
      this.chartFailed = true
      this.requestUpdate()
    }
  }

  disconnectedCallback() {
    super.disconnectedCallback()
    this.chart?.destroy()
    this.chart = null
  }

  #configOf(props: Record<string, unknown>, rows: Array<Record<string, unknown>>): ChartConfiguration {
    const chartType = props.chartType
    // The props arrive as an untyped record, so the kind is re-stated as literals rather
    // than narrowed from the record's unknown value.
    const type = chartType === 'line' ? 'line' : chartType === 'pie' ? 'pie' : 'bar'
    const xKey = typeof props.xKey === 'string' ? props.xKey : null
    const series = Array.isArray(props.series) ? (props.series as string[]) : []
    const labels = rows.map((row) => String(row[xKey ?? ''] ?? ''))
    return {
      type,
      data: {
        labels,
        datasets: series.map((name) => ({
          label: name,
          data: rows.map((row) => Number(row[name] ?? 0)),
        })),
      },
      options: { responsive: true, maintainAspectRatio: false },
    }
  }

  render() {
    const props = (this.controller?.props ?? {}) as Record<string, unknown>
    const rows = (Array.isArray(props.data) ? props.data : []) as Array<Record<string, unknown>>
    const title = typeof props.title === 'string' ? props.title : ''
    const figure = html`<figure
      data-a2ui-chart
      style="margin: 0; padding: 14px 16px; min-width: 0; background: #fff; border: 1px solid rgba(24, 24, 27, 0.08); border-radius: 12px; box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04)"
    >
      ${title
        ? html`<figcaption style="display: block; font-size: 13px; font-weight: 600; margin-bottom: 8px">${title}</figcaption>`
        : nothing}
      ${this.chartFailed
        ? chartTable(rows)
        : html`<div style="position: relative; height: 240px"><canvas></canvas></div>`}
    </figure>`
    return figure
  }
}

// The chart's fallback when no canvas can be drawn: its data as a plain table.
function chartTable(rows: Array<Record<string, unknown>>) {
  const columns = rows.length ? Object.keys(rows[0]) : []
  return html`<table style="width: 100%; border-collapse: collapse; font-size: 12.5px">
    <thead>
      <tr>
        ${columns.map(
          (column) => html`<th style="text-align: left; padding: 4px 8px; border-bottom: 1px solid rgba(24, 24, 27, 0.12); color: ${MUTED}">${column}</th>`,
        )}
      </tr>
    </thead>
    <tbody>
      ${rows.map(
        (row) => html`<tr>
          ${columns.map(
            (column) => html`<td style="padding: 4px 8px; border-bottom: 1px solid rgba(24, 24, 27, 0.06)">${String(row[column] ?? '')}</td>`,
          )}
        </tr>`,
      )}
    </tbody>
  </table>`
}

const codeEntry = { name: 'Code', schema: codeSchema, tagName: A2uiCodeElement.tagName, element: A2uiCodeElement }
const chartEntry = { name: 'Chart', schema: chartSchema, tagName: A2uiChartElement.tagName, element: A2uiChartElement }

// The extended catalog: the basic entries carry their id and version, so the emitter's
// messages resolve, with Code and Chart added on top.
export const surfaceCatalog = basicCatalog.withEntries(
  [...basicCatalog.components.values(), codeEntry, chartEntry],
  [...basicCatalog.functions.values()],
)

/**
 * The renderer capabilities the message metadata carries: this catalog's id under the
 * protocol version, which names the catalog set this page renders.
 */
export function rendererCapabilities() {
  return { '1.0': { supportedCatalogIds: [surfaceCatalog.id] } }
}
