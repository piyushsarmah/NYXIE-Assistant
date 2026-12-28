import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import path from 'path'

export default defineConfig({
  plugins: [react()],
  base: '/',
  build: {
    outDir: path.resolve(__dirname, '../windows-agent/static/dashboard'),
    emptyOutDir: true,
  },
  server: {
    port: 5174,
    proxy: {
      '/api': { target: 'https://127.0.0.1:8765', secure: false },
      '/ws': { target: 'wss://127.0.0.1:8765', ws: true, secure: false },
    },
  },
})
