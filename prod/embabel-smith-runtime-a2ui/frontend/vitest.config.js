import { defineConfig } from 'vitest/config'

// The default node environment: the DOM globals are installed by test/dom-setup.js before any
// test module evaluates, because the Lit renderer classes need customElements at module-evaluation
// time. This mirrors the renderers' own test harness rather than vitest's jsdom environment.
export default defineConfig({
  test: {
    setupFiles: ['./test/dom-setup.js'],
  },
})
