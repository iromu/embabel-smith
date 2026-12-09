// The A2UI renderers are Lit elements, and Lit needs the browser globals in place before its
// classes are evaluated. This setup mirrors the harness the renderers ship in their own tests
// (@a2ui/lit src/tests/dom-setup.js, Apache-2.0): one stable JSDOM instance, its globals applied
// to the node process, and a replaceSync shim because jsdom 25 has no CSSOM.
import { JSDOM } from 'jsdom'

let dom = null

export function setupTestDom() {
  if (!dom) {
    dom = new JSDOM('<!DOCTYPE html><body></body>')
  } else {
    dom.window.document.body.innerHTML = ''
  }
  if (!dom.window.document.adoptedStyleSheets) {
    dom.window.document.adoptedStyleSheets = []
  }
  if (dom.window.CSSStyleSheet && !dom.window.CSSStyleSheet.prototype.replaceSync) {
    dom.window.CSSStyleSheet.prototype.replaceSync = function (text) {
      let styleEl = this._styleEl
      if (!styleEl) {
        styleEl = dom.window.document.createElement('style')
        dom.window.document.head.appendChild(styleEl)
        this._styleEl = styleEl
      }
      styleEl.textContent = text
    }
  }
  const globals = {
    window: dom.window,
    document: dom.window.document,
    Document: dom.window.Document,
    HTMLElement: dom.window.HTMLElement,
    customElements: dom.window.customElements,
    Element: dom.window.Element,
    Node: dom.window.Node,
    Event: dom.window.Event,
    CustomEvent: dom.window.CustomEvent,
    MutationObserver: dom.window.MutationObserver,
    CSSStyleSheet: dom.window.CSSStyleSheet,
    ShadowRoot: dom.window.ShadowRoot,
    requestAnimationFrame: cb => setTimeout(cb, 16),
    cancelAnimationFrame: id => clearTimeout(id),
  }
  for (const [name, value] of Object.entries(globals)) {
    globalThis[name] = value
  }
}

export function teardownTestDom() {
  if (dom) {
    dom.window.document.body.innerHTML = ''
  }
}

// Runs the Lit update cycle to completion, including shadow roots and descendants.
export async function settleTree(node) {
  if (node.updateComplete) {
    await node.updateComplete
  }
  if (node.shadowRoot) {
    await settleTree(node.shadowRoot)
  }
  for (const child of Array.from(node.childNodes ?? [])) {
    await settleTree(child)
  }
}

setupTestDom()

// The catalog renders Text through Markdown and expects the host to supply a renderer; without one
// every string falls back to a plain span. Wired after the globals exist, because importing the
// catalog evaluates Lit's element classes, which need customElements already in place.
const { setMarkdownRenderer } = await import('@a2ui/web_core/catalogs/basic/v1')
const { renderMarkdown } = await import('@a2ui/markdown-it')
setMarkdownRenderer(renderMarkdown)
