import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    host: '127.0.0.1',
    port: 5173,
    proxy: {
      '/workflow': { target: 'http://127.0.0.1:8080', changeOrigin: true },
      '/content': { target: 'http://127.0.0.1:8080', changeOrigin: true },
      '/llm': { target: 'http://127.0.0.1:8080', changeOrigin: true },
      '/rag': { target: 'http://127.0.0.1:8080', changeOrigin: true },
      '/asset/': { target: 'http://127.0.0.1:8080', changeOrigin: true }
    }
  }
})
