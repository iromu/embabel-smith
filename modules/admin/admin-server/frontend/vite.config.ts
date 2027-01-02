/// <reference types="vitest" />
import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { quasar, transformAssetUrls } from '@quasar/vite-plugin'

export default defineConfig({
  plugins: [
    vue({ template: { transformAssetUrls } }),
    // The admin palette is injected before Quasar's own (all `!default`) variables; the
    // absolute path is required because the import is prepended to Quasar's stylesheet.
    quasar({
      sassVariables: fileURLToPath(new URL('./src/quasar-variables.sass', import.meta.url)),
    }),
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
    port: 5174,
    // The dev server proxies API calls to the Spring app so the SPA needs no CORS handling.
    // The backend honours SERVER_PORT, defaulting to 18091.
    proxy: {
      '/api': {
        target: `http://localhost:${process.env.SERVER_PORT ?? '18091'}`,
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    coverage: {
      reporter: ['text', 'lcov'],
      exclude: ['src/__tests__/**'],
    },
  },
})
