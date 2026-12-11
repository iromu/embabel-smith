// The host wires what the catalog leaves undone: an injected markdown renderer for Text, and the
// Light-DOM component CSS adopted into the enclosing Document.
import { MessageProcessor } from '@a2ui/web_core'
import { basicCatalog, setMarkdownRenderer } from '@a2ui/web_core/catalogs/basic/v1'
import { renderMarkdown } from '@a2ui/markdown-it'
import '@a2ui/lit'

setMarkdownRenderer(renderMarkdown)

const settle = async (node) => {
  if (node && node.updateComplete) { await node.updateComplete }
  if (node && node.shadowRoot) { await settle(node.shadowRoot) }
  if (node && node.childNodes) { for (const c of Array.from(node.childNodes)) { await settle(c) } }
}

window.settleA2ui = settle

window.renderA2ui = async (container, messages) => {
  const processor = new MessageProcessor([basicCatalog])
  processor.processMessages(messages)
  const surfaceId = messages[0].createSurface.surfaceId
  const el = document.createElement('a2ui-surface')
  container.appendChild(el)
  const surface = processor.model.getSurface(surfaceId)
  el.surface = surface
  await settle(el)
  await settle(el)
  return { el, processor, surface }
}
