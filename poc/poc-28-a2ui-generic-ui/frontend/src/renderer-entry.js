// The pinned official A2UI renderers, bundled once and exposed to the page. Two wirings the
// Basic Catalog expects and does not do itself: Text renders through Markdown, so the host must
// inject a renderer (here @a2ui/markdown-it), and the components render into Light DOM by design,
// so their CSS is adopted into the enclosing Document. renderA2ui processes a wire-message array
// and mounts the surface, settling the whole Lit tree (twice — Markdown is async) before it
// resolves, and returns the live handles so the page can subscribe to dispatched actions.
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
  window.__RENDERED = true
  return { el, processor, surface }
}
