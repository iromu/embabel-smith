/// <reference types="vitest" />
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  // The A2UI renderer's elements are custom elements; Vue must leave them alone.
  plugins: [
    vue({
      template: {
        compilerOptions: {
          isCustomElement: (tag) => tag.startsWith('a2ui-'),
        },
      },
    }),
  ],
  build: {
    // Emit the built app into the Spring Boot static dir so the module serves it.
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
  },
  server: {
    port: 5174,
    // The dev server proxies API and A2A calls to the Spring app so the app needs no CORS
    // handling. The backend honours SERVER_PORT, so the target follows it rather than
    // assuming 8080.
    proxy: {
      '/api': {
        target: `http://localhost:${process.env.SERVER_PORT ?? '8080'}`,
        changeOrigin: true,
      },
      '/a2a': {
        target: `http://localhost:${process.env.SERVER_PORT ?? '8080'}`,
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
  },
})
