/// <reference types="vitest" />
import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { quasar, transformAssetUrls } from '@quasar/vite-plugin'

// Vite fingerprints every asset filename, so a new build's files are already new URLs;
// the build-time stamp on the entry document's references additionally names fresh URLs
// for anything that kept a cached copy of the document itself.
function stampAssetUrls(html: string, buildTime: number): string {
  return html.replace(/(\/assets\/[^"']+\.(?:js|css))(?:\?t=\d+)?/g, `$1?t=${buildTime}`)
}

export default defineConfig({
  plugins: [
    vue({ template: { transformAssetUrls } }),
    // Inject the studio palette before Quasar's own (all `!default`) variables. An absolute
    // path is required: the import is prepended to Quasar's own stylesheet, so relative paths
    // resolve against node_modules and fail.
    quasar({
      sassVariables: fileURLToPath(new URL('./src/quasar-variables.sass', import.meta.url)),
    }),
    {
      name: 'stamp-build-time',
      enforce: 'post',
      transformIndexHtml: (html) => stampAssetUrls(html, Date.now()),
    },
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  build: {
    // Emit the built SPA into the Spring Boot static dir so the app serves it.
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
  },
  server: {
    port: 5173,
    // The dev server proxies API calls to the Spring app so the SPA needs no CORS handling.
    // The backend honours SERVER_PORT, so the target follows it rather than assuming 8080.
    proxy: {
      '/api': {
        target: `http://localhost:${process.env.SERVER_PORT ?? '8080'}`,
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    coverage: {
      reporter: ['text', 'lcov'],
      // scripts/ holds the CDP verification harnesses, not shipped app code
      exclude: ['scripts/**', 'src/__tests__/**'],
    },
  },
})
