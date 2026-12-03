import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    // Spring Boot backend (container rcm-user-app). Override with VITE_API_TARGET if it runs elsewhere.
    proxy: {
      '/api': process.env.VITE_API_TARGET ?? 'http://localhost:8082',
    },
  },
})
