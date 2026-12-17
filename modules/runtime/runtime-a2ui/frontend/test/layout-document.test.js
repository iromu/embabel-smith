// Reading the layout document the runtime serves: the operations become a map from component
// id to component, and the shell's content is read out of it. This is what lets ShellLayout
// render the served shape instead of a compiled one.
import { describe, expect, it } from 'vitest'
import { componentMap, operationsOf, textOf } from '../src/layouts/layoutDocument.js'

const CHAT_DOCUMENT = [
  { version: '1.0', createSurface: { surfaceId: 'smith-layout', catalogId: 'https://a2ui.org/x' } },
  {
    version: '1.0',
    updateComponents: {
      surfaceId: 'smith-layout',
      components: [
        { id: 'root', component: 'Column', children: ['header', 'thread', 'composer'] },
        { id: 'title', component: 'Text', text: 'Embabel Smith' },
        { id: 'description', component: 'Text', text: { '@path': '/description' } },
        { id: 'draft', component: 'TextField', placeholder: 'Write to the runtime…' },
        { id: 'sendLabel', component: 'Text', text: 'Send' },
      ],
    },
  },
  { version: '1.0', updateDataModel: { surfaceId: 'smith-layout', value: {} } },
]

describe('componentMap', () => {
  it('indexes the document components by id', () => {
    const map = componentMap(CHAT_DOCUMENT)
    expect(Object.keys(map)).toContain('root')
    expect(map['title'].component).toBe('Text')
  })

  it('skips operations that carry no components', () => {
    const map = componentMap([{ createSurface: {} }, { updateComponents: { components: [] } }])
    expect(map).toEqual({})
  })

  it('tolerates a document that never arrived', () => {
    expect(componentMap(undefined)).toEqual({})
  })
})

describe('operationsOf', () => {
  it('reads the operations an activity message carries', () => {
    const operations = [{ version: '1.0', createSurface: { surfaceId: 'ui-1' } }]
    expect(operationsOf({ content: { a2ui_operations: operations } })).toBe(operations)
  })

  it('tolerates a message that carries no operations', () => {
    expect(operationsOf({ content: {} })).toEqual([])
    expect(operationsOf({ content: { a2ui_operations: 'no' } })).toEqual([])
    expect(operationsOf(undefined)).toEqual([])
  })
})

describe('textOf', () => {
  it('reads a component string property', () => {
    const map = componentMap(CHAT_DOCUMENT)
    expect(textOf(map, 'title')).toBe('Embabel Smith')
    expect(textOf(map, 'draft', 'placeholder')).toBe('Write to the runtime…')
  })

  it('is empty for a bound or an absent property', () => {
    const map = componentMap(CHAT_DOCUMENT)
    expect(textOf(map, 'description')).toBe('')
    expect(textOf(map, 'no-such')).toBe('')
  })
})
