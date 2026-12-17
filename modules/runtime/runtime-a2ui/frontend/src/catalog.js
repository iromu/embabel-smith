// The emitter speaks A2UI v1.0: every surface it creates names the v1.0 basic catalog by id and
// binds with the v1.0 spellings (@path, @call, checks). CopilotKit's Vue renderer ships its
// implementations under the v0.9 catalog, so neither catalog alone both accepts the emitter's
// v1.0 envelopes and renders them with Vue: this catalog takes the v1.0 basic entries — ids,
// protocol version and schemas, so validation accepts the payloads — and carries vueBasicCatalog's
// Vue renders, the 18 components being the same set in both. On top of the basic set ride Code
// and Chart, which the response widgets need and the basic catalog lacks, and the playground's
// dashboard components, copied from the showcase's definitions and rendered in the page's
// styling; the emitter's gate names them as the format owns them.
import { basicCatalog, DynamicStringSchema, DynamicValueSchema } from '@a2ui/web_core/v1_0'
// The surface renderer hands each render a v0.9 ComponentContext, so the binder that reads state
// from it is the v0.9 one — the same pairing vueBasicCatalog's renders run on.
import { GenericBinder } from '@a2ui/web_core/v0_9'
import { standardUI } from '@copilotkit/vue/v2/generative-ui'
import { vueBasicCatalog } from '@copilotkit/vue/v2'
import { defineComponent, h, onScopeDispose, ref, watch } from 'vue'
import { z } from 'zod'

// The Vue equivalent of the renderer's createVueComponent, which the package does not export at
// runtime: build a component from a schema and a render function, resolving bound props through a
// GenericBinder over the context the surface passes, and tearing the binder down with the scope.
// The optional stateFn gives a component that interacts (sorting, searching, paging) state that
// outlives a render — the render function runs anew on every render.
function createVueComponent(name, schema, renderFn, stateFn) {
  return defineComponent({
    name,
    props: {
      context: { required: true },
      buildChild: { required: true },
    },
    setup(props) {
      const resolved = ref({})
      const state = stateFn ? stateFn() : undefined
      let binder = null
      function rebind(context) {
        if (binder) {
          binder.dispose()
        }
        binder = new GenericBinder(context, schema)
        resolved.value = binder.snapshot
        binder.subscribe((value) => {
          resolved.value = value
        })
      }
      rebind(props.context)
      watch(() => props.context, (context) => {
        rebind(context)
      })
      onScopeDispose(() => {
        if (binder) {
          binder.dispose()
          binder = null
        }
      })
      return () =>
        renderFn({
          props: resolved.value,
          buildChild: props.buildChild,
          context: props.context,
          state,
        })
    },
  })
}

const codeSchema = z.object({
  text: DynamicStringSchema,
  collapsible: z.boolean().optional(),
})

// The chart's data is the one bound prop — the emitter points it at the rows in the data model —
// while the kind, axis, series and title are static values the emitter already decided.
const chartSchema = z.object({
  chartType: z.enum(['bar', 'line', 'area', 'scatter', 'pie', 'donut']).optional(),
  data: DynamicValueSchema.optional(),
  xKey: DynamicStringSchema.optional(),
  series: z.array(z.string()).optional(),
  title: DynamicStringSchema.optional(),
})

const chartComponent = standardUI.components.get('Chart').component

function renderCode({ props }) {
  const block = h(
    'pre',
    {
      style: {
        margin: '0',
        padding: '8px 10px',
        overflowX: 'auto',
        borderRadius: '6px',
        background: 'rgba(15, 23, 42, 0.06)',
      },
    },
    h(
      'code',
      { style: { fontFamily: 'ui-monospace, monospace', fontSize: '0.85rem', whiteSpace: 'pre-wrap' } },
      props.text ?? '',
    ),
  )
  if (props.collapsible) {
    return h('details', { style: { margin: '0' } }, [
      h('summary', { style: { cursor: 'pointer', fontWeight: '600', marginBottom: '4px' } }, 'Code'),
      block,
    ])
  }
  return block
}

function renderChart({ props }) {
  return h(chartComponent, {
    chartType: props.chartType,
    data: props.data,
    xKey: props.xKey,
    series: props.series,
    title: props.title,
  })
}

const basicEntries = [...basicCatalog.components.values()].map((entry) => ({
  ...entry,
  render: vueBasicCatalog.components.get(entry.name)?.render,
}))

const responseEntries = [
  { name: 'Code', schema: codeSchema, render: createVueComponent('A2UI_Code', codeSchema, renderCode) },
  { name: 'Chart', schema: chartSchema, render: createVueComponent('A2UI_Chart', chartSchema, renderChart) },
]

// The a2ui-playground showcase's own components, copied for the layouts the surface is asked to
// carry: the showcase's definitions give the schemas, and its React renderers become Vue builds
// in the page's own styling the way Code and Chart are. The showcase's streaming word and digit
// animations are left out — the runtime answers with the whole surface at once, so there is
// nothing to stream over.

const MUTED = '#71717a'

const TONES = {
  default: { text: '#3f3f46', soft: 'rgba(24, 24, 27, 0.06)', border: 'rgba(24, 24, 27, 0.14)' },
  positive: { text: '#15803d', soft: 'rgba(21, 128, 61, 0.1)', border: 'rgba(21, 128, 61, 0.35)' },
  negative: { text: '#b91c1c', soft: 'rgba(185, 28, 28, 0.1)', border: 'rgba(185, 28, 28, 0.35)' },
  warning: { text: '#b45309', soft: 'rgba(180, 83, 9, 0.1)', border: 'rgba(180, 83, 9, 0.35)' },
  info: { text: '#0369a1', soft: 'rgba(3, 105, 161, 0.1)', border: 'rgba(3, 105, 161, 0.35)' },
  accent: { text: '#7c3aed', soft: 'rgba(124, 58, 237, 0.12)', border: 'rgba(124, 58, 237, 0.35)' },
}

const CARD = {
  background: '#fff',
  border: '1px solid rgba(24, 24, 27, 0.08)',
  borderRadius: '12px',
  boxShadow: '0 1px 2px rgba(0, 0, 0, 0.04)',
}

const EYEBROW = {
  fontSize: '10.5px',
  fontWeight: '600',
  letterSpacing: '0.05em',
  textTransform: 'uppercase',
  color: MUTED,
}

const TREND_GLYPH = { up: '↗', down: '↘', flat: '→' }

// The showcase's number formatting, kept whole: currency drops cents at four figures, percent
// keeps one decimal, compact abbreviates.
function formatNumber(value, format = 'number', unit) {
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    return value == null ? '' : String(value)
  }
  let out
  switch (format) {
    case 'currency':
      out = new Intl.NumberFormat('en-US', {
        style: 'currency',
        currency: 'USD',
        maximumFractionDigits: Math.abs(value) >= 1000 ? 0 : 2,
      }).format(value)
      break
    case 'percent':
      out = `${new Intl.NumberFormat('en-US', { maximumFractionDigits: 1 }).format(value)}%`
      break
    case 'compact':
      out = new Intl.NumberFormat('en-US', { notation: 'compact', maximumFractionDigits: 1 }).format(value)
      break
    default:
      out = new Intl.NumberFormat('en-US', { maximumFractionDigits: 2 }).format(value)
  }
  if (format === 'percent' && unit?.trim() === '%') {
    unit = undefined
  }
  return unit ? `${out}${unit.startsWith('%') || unit.startsWith('°') ? '' : ' '}${unit}` : out
}

// The basic catalog's children spelling: a list of component ids, or one template reference.
const childrenSchema = z.union([
  z.array(z.string()),
  z.object({ componentId: z.string(), path: z.string() }),
])

// The package's child walk, mirrored: the binder resolves each child, and this hands it to
// buildChild — a string is an id, an object carries the id and its own base path.
function renderChildren(children, buildChild) {
  const entries = Array.isArray(children) ? children : children ? [children] : []
  return entries
    .map((child) => {
      if (typeof child === 'string') {
        return buildChild(child)
      }
      if (child && typeof child === 'object') {
        return buildChild(child.id ?? child.componentId, child.basePath ?? child.path)
      }
      return null
    })
    .filter((node) => node !== null)
}

const toneSchema = z.enum(['default', 'positive', 'negative', 'warning', 'info', 'accent'])

// The basic catalog's Column carries no gap; the playground's standard set does, and the
// dashboard layout rides on it. The entry is overridden — the schema is the basic one plus gap,
// the render the package's plus the gap — because the surface ships the basic catalog's ids.
const columnSchema = z.object({
  ...basicCatalog.components.get('Column').schema.shape,
  gap: z.number().optional(),
})

function renderColumn({ props, buildChild }) {
  return h(
    'div',
    {
      style: {
        display: 'flex',
        flexDirection: 'column',
        justifyContent: props.justify,
        alignItems: props.align,
        width: '100%',
        margin: '0',
        padding: '0',
        gap: props.gap != null ? `${props.gap * 4}px` : undefined,
      },
    },
    renderChildren(props.children, buildChild),
  )
}

// Grid and Caption are the standard set's own components; they render directly because the
// package's renders need theme variables the page does not set.
const gridSchema = z.object({
  children: childrenSchema,
  columns: z.number().optional(),
  gap: z.number().optional(),
})

function renderGrid({ props, buildChild }) {
  // The standard Grid's spacing scale: one gap unit is 4px.
  const gap = `${(props.gap ?? 2) * 4}px`
  const template = props.columns
    ? `repeat(${Math.max(1, Math.floor(props.columns))}, minmax(0, 1fr))`
    : 'repeat(auto-fit, minmax(0, 1fr))'
  return h(
    'div',
    { style: { display: 'grid', gridTemplateColumns: template, gap, width: '100%', minWidth: '0' } },
    renderChildren(props.children, buildChild),
  )
}

const captionSchema = z.object({
  text: DynamicStringSchema,
  color: z.string().optional(),
  textAlign: z.string().optional(),
})

function renderCaption({ props }) {
  return h(
    'p',
    {
      style: {
        margin: '0',
        fontSize: '11.5px',
        lineHeight: '1.4',
        color: props.color === 'secondary' ? MUTED : undefined,
        textAlign: props.textAlign,
      },
    },
    props.text ?? '',
  )
}

const headingSchema = z.object({
  text: DynamicStringSchema,
  eyebrow: z.string().optional(),
  subtitle: DynamicStringSchema.optional(),
  level: z.enum(['1', '2', '3']).optional(),
})

function renderHeading({ props }) {
  const size = props.level === '1' ? '24px' : props.level === '3' ? '15.5px' : '19px'
  return h(
    'header',
    { style: { display: 'flex', flexDirection: 'column', gap: '4px', minWidth: '0' } },
    [
      h(
        'div',
        { style: { display: 'flex', flexWrap: 'wrap', alignItems: 'baseline', gap: '2px 10px' } },
        [
          h(
            'h2',
            { style: { margin: '0', fontSize: size, fontWeight: '600', letterSpacing: '-0.02em' } },
            props.text ?? '',
          ),
          props.eyebrow ? h('span', { style: EYEBROW }, props.eyebrow) : null,
        ],
      ),
      props.subtitle
        ? h(
            'p',
            { style: { margin: '0', fontSize: '13px', lineHeight: '1.55', color: MUTED } },
            props.subtitle,
          )
        : null,
    ],
  )
}

const sectionSchema = z.object({
  eyebrow: z.string().optional(),
  title: DynamicStringSchema,
  description: DynamicStringSchema.optional(),
  children: childrenSchema,
})

function renderSection({ props, buildChild }) {
  return h(
    'section',
    { style: { display: 'flex', flexDirection: 'column', gap: '12px', minWidth: '0' } },
    [
      h('header', { style: { display: 'flex', flexDirection: 'column', gap: '4px' } }, [
        h(
          'div',
          { style: { display: 'flex', flexWrap: 'wrap', alignItems: 'baseline', gap: '2px 10px' } },
          [
            h(
              'h3',
              { style: { margin: '0', fontSize: '15px', fontWeight: '600', letterSpacing: '-0.01em' } },
              props.title ?? '',
            ),
            props.eyebrow ? h('span', { style: EYEBROW }, props.eyebrow) : null,
          ],
        ),
        props.description
          ? h(
              'p',
              { style: { margin: '0', fontSize: '12.5px', lineHeight: '1.55', color: MUTED } },
              props.description,
            )
          : null,
      ]),
      h(
        'div',
        { style: { display: 'flex', flexDirection: 'column', gap: '12px', minWidth: '0' } },
        renderChildren(props.children, buildChild),
      ),
    ],
  )
}

const statSchema = z.object({
  label: DynamicStringSchema,
  value: z.union([DynamicStringSchema, z.number()]),
  delta: z.string().optional(),
  trend: z.enum(['up', 'down', 'flat']).optional(),
  caption: DynamicStringSchema.optional(),
  tone: toneSchema.optional(),
  // The showcase resolves this against its icon set; the page carries none, so it stays unrendered.
  icon: z.string().optional(),
})

function renderStat({ props }) {
  const toneKey = props.tone ?? 'default'
  const tone = TONES[toneKey] ?? TONES.default
  const value = typeof props.value === 'number' ? formatNumber(props.value) : String(props.value ?? '')
  const trend =
    props.trend ?? (props.delta?.trim().startsWith('-') ? 'down' : props.delta ? 'up' : undefined)
  const deltaColor =
    trend === 'down' ? TONES.negative.text : trend === 'flat' ? MUTED : TONES.positive.text
  return h(
    'div',
    {
      style: { ...CARD, display: 'flex', flexDirection: 'column', gap: '8px', padding: '14px 16px', minWidth: '0' },
    },
    [
      h(
        'span',
        {
          style: {
            fontSize: '12px',
            fontWeight: '500',
            color: MUTED,
            overflow: 'hidden',
            textOverflow: 'ellipsis',
            whiteSpace: 'nowrap',
          },
        },
        props.label ?? '',
      ),
      h(
        'div',
        { style: { display: 'flex', flexWrap: 'wrap', alignItems: 'baseline', gap: '2px 8px' } },
        [
          h(
            'span',
            {
              style: {
                fontSize: '24px',
                fontWeight: '600',
                letterSpacing: '-0.02em',
                lineHeight: '1.1',
                whiteSpace: 'nowrap',
                color: toneKey === 'default' ? undefined : tone.text,
              },
            },
            value,
          ),
          props.delta
            ? h(
                'span',
                { style: { fontSize: '12px', fontWeight: '500', color: deltaColor } },
                `${TREND_GLYPH[trend] ?? ''} ${props.delta}`.trim(),
              )
            : null,
        ],
      ),
      props.caption
        ? h('span', { style: { fontSize: '11px', lineHeight: '1.4', color: 'rgba(113, 113, 122, 0.8)' } }, props.caption)
        : null,
    ],
  )
}

// The standard Chart reads wide rows keyed by xKey; the showcase's charts read long {x, y,
// series} rows, so the render pivots them. unit and highlight have no counterpart in the
// standard Chart — the title carries the unit's context, and the palette stays as it is.
const barChartSchema = z.object({
  title: DynamicStringSchema.optional(),
  subtitle: DynamicStringSchema.optional(),
  height: z.number().optional(),
  format: z.enum(['number', 'currency', 'percent', 'compact']).optional(),
  unit: z.string().optional(),
  highlight: z.string().optional(),
  stacked: z.boolean().optional(),
  horizontal: z.boolean().optional(),
  data: DynamicValueSchema.optional(),
})

function renderBarChart({ props }) {
  const rows = Array.isArray(props.data) ? props.data : []
  const wide = []
  const index = new Map()
  const series = []
  for (const row of rows) {
    const key = String(row.x)
    if (!index.has(key)) {
      index.set(key, { x: row.x })
      wide.push(index.get(key))
    }
    const name = row.series ?? 'Value'
    index.get(key)[name] = row.y
    if (!series.includes(name)) {
      series.push(name)
    }
  }
  return h(
    'figure',
    { style: { ...CARD, margin: '0', padding: '14px 16px', minWidth: '0' } },
    [
      h(
        'figcaption',
        { style: { display: 'flex', flexDirection: 'column', gap: '2px', marginBottom: '8px' } },
        [
          props.title ? h('span', { style: { fontSize: '13px', fontWeight: '600' } }, props.title) : null,
          props.subtitle ? h('span', { style: { fontSize: '11.5px', color: MUTED } }, props.subtitle) : null,
        ],
      ),
      h(chartComponent, {
        chartType: 'bar',
        data: wide,
        xKey: 'x',
        series,
        stacked: props.stacked,
        layout: props.horizontal ? 'horizontal' : 'vertical',
        height: props.height,
        format: props.format === 'compact' ? 'number' : props.format,
        currency: props.format === 'currency' ? 'USD' : undefined,
      }),
    ],
  )
}

const dataTableSchema = z.object({
  title: DynamicStringSchema.optional(),
  columns: z.array(
    z.object({
      key: z.string(),
      label: z.string(),
      format: z.enum(['text', 'number', 'currency', 'percent', 'badge', 'date']).optional(),
      align: z.enum(['left', 'right']).optional(),
    }),
  ),
  rows: z.array(z.record(z.any())),
  searchable: z.boolean().optional(),
  pageSize: z.number().optional(),
})

const dataTableState = () => ({
  sortKey: ref(null),
  sortDir: ref('asc'),
  query: ref(''),
  page: ref(0),
})

const NUMERIC_FORMATS = new Set(['number', 'currency', 'percent'])

function parseDate(value) {
  if (typeof value !== 'string' && typeof value !== 'number') {
    return undefined
  }
  const text = String(value)
  const date = /^\d{4}-\d{2}-\d{2}$/.test(text) ? new Date(`${text}T00:00:00`) : new Date(text)
  return Number.isNaN(date.getTime()) ? undefined : date
}

function formatCell(value, format, fraction) {
  if (value === null || value === undefined || value === '') {
    return h('span', { style: { color: 'rgba(113, 113, 122, 0.5)' } }, '–')
  }
  switch (format) {
    case 'number':
      return formatNumber(typeof value === 'number' ? value : Number(value), 'number')
    case 'currency':
      return typeof value === 'number' ? formatNumber(value, 'currency') : String(value)
    case 'percent':
      return typeof value === 'number' ? formatNumber(fraction ? value * 100 : value, 'percent') : String(value)
    case 'date': {
      const date = parseDate(value)
      return date
        ? date.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' })
        : String(value)
    }
    case 'badge':
      return h(
        'span',
        {
          style: {
            display: 'inline-block',
            padding: '1px 8px',
            borderRadius: '999px',
            fontSize: '11px',
            fontWeight: '500',
            background: TONES.default.soft,
            border: `1px solid ${TONES.default.border}`,
          },
        },
        String(value),
      )
    default:
      return String(value)
  }
}

function renderDataTable({ props, state }) {
  const columns = Array.isArray(props.columns) ? props.columns : []
  const allRows = Array.isArray(props.rows) ? props.rows : []
  const query = state.query.value.trim().toLowerCase()
  let rows = query
    ? allRows.filter((row) =>
        columns.some((column) => String(row[column.key] ?? '').toLowerCase().includes(query)),
      )
    : allRows
  // Percent columns written as fractions (0.124) are shown as 12.4%.
  const fractionOf = (column) => {
    if (column.format !== 'percent') {
      return false
    }
    const values = rows.map((row) => row[column.key]).filter((value) => typeof value === 'number')
    return values.length > 0 && values.every((value) => Math.abs(value) <= 1)
  }
  if (state.sortKey.value) {
    const column = columns.find((candidate) => candidate.key === state.sortKey.value)
    rows = [...rows].sort((a, b) => {
      const left = a[state.sortKey.value]
      const right = b[state.sortKey.value]
      let result
      if (column?.format === 'date') {
        result = (parseDate(left)?.getTime() ?? 0) - (parseDate(right)?.getTime() ?? 0)
      } else if (NUMERIC_FORMATS.has(column?.format ?? '')) {
        result = Number(left) - Number(right)
      } else {
        result = String(left ?? '').localeCompare(String(right ?? ''))
      }
      return state.sortDir.value === 'asc' ? result : -result
    })
  }
  const size = props.pageSize ?? 10
  const pageCount = Math.max(1, Math.ceil(rows.length / size))
  const page = Math.min(state.page.value, pageCount - 1)
  const visible = rows.length > size ? rows.slice(page * size, page * size + size) : rows
  const alignOf = (column) =>
    (column.align ? column.align === 'right' : NUMERIC_FORMATS.has(column.format ?? '')) ? 'right' : 'left'
  const headerCell = (column) => {
    const sorted = state.sortKey.value === column.key
    return h(
      'th',
      {
        scope: 'col',
        style: {
          height: '36px',
          padding: '0 16px',
          background: 'rgba(24, 24, 27, 0.015)',
          borderBottom: '1px solid rgba(24, 24, 27, 0.08)',
          fontSize: '11.5px',
          fontWeight: '500',
          textAlign: alignOf(column),
        },
      },
      h(
        'button',
        {
          type: 'button',
          onClick: () => {
            if (sorted) {
              state.sortDir.value = state.sortDir.value === 'asc' ? 'desc' : 'asc'
            } else {
              state.sortKey.value = column.key
              state.sortDir.value = 'asc'
            }
            state.page.value = 0
          },
          style: {
            font: 'inherit',
            border: 'none',
            background: 'none',
            cursor: 'pointer',
            padding: '0',
            display: 'inline-flex',
            alignItems: 'center',
            gap: '4px',
            flexDirection: alignOf(column) === 'right' ? 'row-reverse' : 'row',
            color: sorted ? '#18181b' : MUTED,
          },
        },
        [column.label, sorted ? (state.sortDir.value === 'asc' ? '↑' : '↓') : ''],
      ),
    )
  }
  const bodyCell = (column, row) =>
    h(
      'td',
      {
        style: {
          height: '40px',
          padding: '8px 16px',
          borderBottom: '1px solid rgba(24, 24, 27, 0.06)',
          fontSize: '13px',
          fontVariantNumeric: 'tabular-nums',
          textAlign: alignOf(column),
          fontWeight: column === columns[0] ? '500' : undefined,
        },
      },
      formatCell(row[column.key], column.format, fractionOf(column)),
    )
  const hasHead = Boolean(props.title || props.searchable)
  return h(
    'div',
    { style: { ...CARD, display: 'flex', flexDirection: 'column', overflow: 'hidden', minWidth: '0' } },
    [
      hasHead
        ? h(
            'div',
            {
              style: {
                display: 'flex',
                flexWrap: 'wrap',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: '8px 12px',
                padding: '14px 16px 12px',
              },
            },
            [
              h('div', { style: { display: 'flex', alignItems: 'baseline', gap: '8px' } }, [
                props.title ? h('span', { style: { fontSize: '13px', fontWeight: '600' } }, props.title) : null,
                h('span', { style: { fontSize: '11px', color: MUTED } }, `${allRows.length} rows`),
              ]),
              props.searchable
                ? h('input', {
                    value: state.query.value,
                    onInput: (event) => {
                      state.query.value = event.target.value
                      state.page.value = 0
                    },
                    placeholder: 'Search rows',
                    'aria-label': 'Search rows',
                    style: {
                      font: 'inherit',
                      fontSize: '12.5px',
                      padding: '4px 8px',
                      border: '1px solid rgba(24, 24, 27, 0.14)',
                      borderRadius: '8px',
                      width: '200px',
                    },
                  })
                : null,
            ],
          )
        : null,
      h(
        'div',
        {
          style: {
            overflowX: 'auto',
            borderTop: hasHead ? '1px solid rgba(24, 24, 27, 0.08)' : undefined,
          },
        },
        [
          h('table', { style: { width: '100%', borderCollapse: 'collapse' } }, [
            h('thead', null, [h('tr', null, columns.map(headerCell))]),
            h(
              'tbody',
              null,
              visible.length
                ? visible.map((row) => h('tr', null, columns.map((column) => bodyCell(column, row))))
                : [
                    h(
                      'tr',
                      null,
                      h(
                        'td',
                        {
                          colspan: Math.max(1, columns.length),
                          style: {
                            height: '80px',
                            textAlign: 'center',
                            fontSize: '12.5px',
                            color: MUTED,
                          },
                        },
                        allRows.length === 0 ? 'No rows yet' : 'No rows match your search',
                      ),
                    ),
                  ],
            ),
          ]),
        ],
      ),
      rows.length > size
        ? h(
            'div',
            {
              style: {
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: '12px',
                padding: '8px 16px',
                borderTop: '1px solid rgba(24, 24, 27, 0.08)',
              },
            },
            [
              h(
                'span',
                { style: { fontSize: '11px', color: MUTED } },
                `${page * size + 1}-${Math.min(rows.length, (page + 1) * size)} of ${rows.length}`,
              ),
              h('div', { style: { display: 'flex', alignItems: 'center', gap: '4px' } }, [
                h(
                  'button',
                  {
                    type: 'button',
                    disabled: page === 0,
                    onClick: () => {
                      state.page.value = page - 1
                    },
                    style: { font: 'inherit', border: 'none', background: 'none', cursor: 'pointer', padding: '2px 6px', color: MUTED },
                  },
                  '‹',
                ),
                h(
                  'span',
                  { style: { fontSize: '11px', color: MUTED, minWidth: '48px', textAlign: 'center' } },
                  `${page + 1} / ${pageCount}`,
                ),
                h(
                  'button',
                  {
                    type: 'button',
                    disabled: page >= pageCount - 1,
                    onClick: () => {
                      state.page.value = page + 1
                    },
                    style: { font: 'inherit', border: 'none', background: 'none', cursor: 'pointer', padding: '2px 6px', color: MUTED },
                  },
                  '›',
                ),
              ]),
            ],
          )
        : null,
    ],
  )
}

const profileCardSchema = z.object({
  name: DynamicStringSchema,
  role: DynamicStringSchema.optional(),
  company: DynamicStringSchema.optional(),
  avatar: z.string().optional(),
  location: DynamicStringSchema.optional(),
  bio: DynamicStringSchema.optional(),
  email: z.string().optional(),
  phone: z.string().optional(),
  website: z.string().optional(),
  tags: z.array(z.string()).optional(),
  stats: z
    .array(z.object({ label: z.string(), value: z.union([z.string(), z.number()]) }))
    .optional(),
})

function initialsOf(name) {
  return String(name ?? '')
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((word) => word[0].toUpperCase())
    .join('')
}

function renderProfileCard({ props }) {
  const contacts = [
    props.email ? { label: props.email, href: `mailto:${props.email}` } : null,
    props.phone
      ? { label: props.phone, href: `tel:${props.phone.replace(/[^+\d]/g, '')}` }
      : null,
    props.website
      ? {
          label: props.website.replace(/^https?:\/\//, ''),
          href: /^https?:/.test(props.website) ? props.website : `https://${props.website}`,
        }
      : null,
  ].filter(Boolean)
  return h(
    'div',
    { style: { ...CARD, overflow: 'hidden', minWidth: '0' } },
    [
      h('div', {
        style: {
          height: '64px',
          background: 'linear-gradient(120deg, oklch(0.8 0.1 292), oklch(0.87 0.06 250) 55%, oklch(0.95 0.015 285))',
        },
      }),
      h('div', { style: { padding: '0 16px 16px' } }, [
        h(
          'div',
          { style: { display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', gap: '12px', marginTop: '-32px' } },
          [
            props.avatar
              ? h('img', {
                  src: props.avatar,
                  alt: props.name ?? '',
                  style: { width: '64px', height: '64px', borderRadius: '50%', objectFit: 'cover', border: '4px solid #fff' },
                })
              : h(
                  'span',
                  {
                    style: {
                      width: '64px',
                      height: '64px',
                      borderRadius: '50%',
                      background: 'rgba(124, 58, 237, 0.18)',
                      color: '#5b21b6',
                      display: 'grid',
                      placeItems: 'center',
                      fontSize: '18px',
                      fontWeight: '600',
                      border: '4px solid #fff',
                      boxSizing: 'border-box',
                    },
                  },
                  initialsOf(props.name),
                ),
            props.location
              ? h('span', { style: { fontSize: '11.5px', color: MUTED, marginBottom: '4px' } }, props.location)
              : null,
          ],
        ),
        h('div', { style: { marginTop: '10px', display: 'flex', flexDirection: 'column', minWidth: '0' } }, [
          h('span', { style: { fontSize: '16px', fontWeight: '600', letterSpacing: '-0.01em' } }, props.name ?? ''),
          props.role || props.company
            ? h('span', { style: { fontSize: '12.5px', color: MUTED } }, [
                props.role ?? '',
                props.role && props.company ? ' at ' : '',
                h('span', { style: { fontWeight: '500', color: 'rgba(24, 24, 27, 0.85)' } }, props.company ?? ''),
              ])
            : null,
        ]),
        props.bio
          ? h(
              'p',
              { style: { margin: '10px 0 0', fontSize: '13px', lineHeight: '1.55', color: 'rgba(24, 24, 27, 0.8)' } },
              props.bio,
            )
          : null,
        Array.isArray(props.stats) && props.stats.length
          ? h(
              'div',
              { style: { display: 'flex', gap: '20px', marginTop: '12px' } },
              props.stats
                .filter((stat) => stat && stat.label)
                .map((stat) =>
                  h('div', { style: { display: 'flex', flexDirection: 'column' } }, [
                    h('span', { style: { fontSize: '15px', fontWeight: '600' } }, String(stat.value ?? '')),
                    h('span', { style: { fontSize: '11px', color: MUTED } }, stat.label),
                  ]),
                ),
            )
          : null,
        Array.isArray(props.tags) && props.tags.length
          ? h(
              'div',
              { style: { display: 'flex', flexWrap: 'wrap', gap: '6px', marginTop: '12px' } },
              props.tags.map((tag) =>
                h(
                  'span',
                  {
                    style: {
                      fontSize: '11px',
                      padding: '1px 8px',
                      borderRadius: '999px',
                      background: 'rgba(124, 58, 237, 0.08)',
                      color: '#5b21b6',
                    },
                  },
                  tag,
                ),
              ),
            )
          : null,
        contacts.length
          ? h(
              'div',
              { style: { display: 'flex', flexWrap: 'wrap', gap: '12px', marginTop: '12px' } },
              contacts.map((contact) =>
                h(
                  'a',
                  { href: contact.href, style: { fontSize: '12px', color: TONES.accent.text, textDecoration: 'none' } },
                  contact.label,
                ),
              ),
            )
          : null,
      ]),
    ],
  )
}

const playgroundEntries = [
  { name: 'Column', schema: columnSchema, render: createVueComponent('A2UI_Column', columnSchema, renderColumn) },
  { name: 'Grid', schema: gridSchema, render: createVueComponent('A2UI_Grid', gridSchema, renderGrid) },
  { name: 'Caption', schema: captionSchema, render: createVueComponent('A2UI_Caption', captionSchema, renderCaption) },
  { name: 'Heading', schema: headingSchema, render: createVueComponent('A2UI_Heading', headingSchema, renderHeading) },
  { name: 'Section', schema: sectionSchema, render: createVueComponent('A2UI_Section', sectionSchema, renderSection) },
  { name: 'Stat', schema: statSchema, render: createVueComponent('A2UI_Stat', statSchema, renderStat) },
  {
    name: 'BarChart',
    schema: barChartSchema,
    render: createVueComponent('A2UI_BarChart', barChartSchema, renderBarChart),
  },
  {
    name: 'DataTable',
    schema: dataTableSchema,
    render: createVueComponent('A2UI_DataTable', dataTableSchema, renderDataTable, dataTableState),
  },
  { name: 'ProfileCard', schema: profileCardSchema, render: createVueComponent('A2UI_ProfileCard', profileCardSchema, renderProfileCard) },
]

export const surfaceCatalog = basicCatalog.withEntries(
  [...basicEntries, ...responseEntries, ...playgroundEntries],
  [...basicCatalog.functions.values()],
)
