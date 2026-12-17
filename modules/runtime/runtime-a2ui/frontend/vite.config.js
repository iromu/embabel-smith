/// <reference types="vitest" />
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  build: {
    // Emit the built app into the Spring Boot static dir so the module serves it.
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
  },
  server: {
    port: 5174,
    // The dev server proxies API calls to the Spring app so the app needs no CORS handling.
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
  },
})
