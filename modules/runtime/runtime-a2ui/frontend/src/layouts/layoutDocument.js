// The served layout document, read: the operations the runtime serves become a map from
// component id to component, and the shell's content is read out of that map by id. The
// shell renderer binds each reserved role's behavior; this module only reads the document.
export function componentMap(operations) {
  const map = {}
  for (const operation of operations ?? []) {
    const update = operation.updateComponents
    if (!update) {
      continue
    }
    for (const component of update.components ?? []) {
      map[component.id] = component
    }
  }
  return map
}

// An activity message's operations: the array the emitter produced, which the surface renders
// and the panel shows as the JSON the surface received. A message carrying none reads as empty.
export function operationsOf(message) {
  const operations = message?.content?.a2ui_operations
  return Array.isArray(operations) ? operations : []
}

// A component's string property, or "" when the component or property is absent or bound.
export function textOf(components, id, property = 'text') {
  const value = components[id]?.[property]
  return typeof value === 'string' ? value : ''
}

// The landing's starter prompts: the children of the `starters` component, each its text.
export function startersOf(components) {
  const children = components['starters']?.children
  if (!Array.isArray(children)) {
    return []
  }
  return children.map((id) => ({ id, text: textOf(components, id) })).filter((starter) => starter.text)
}
