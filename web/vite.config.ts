import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

const api = 'http://localhost:18080'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: { '/eventos': api, '/sessoes': api, '/reservas': api, '/reserva-temporaria': api, '/conta': api, '/admin': api },
  },
  // Sem isso o Vite embute arquivos pequenos como "data:", e a CSP 'self' bloquearia.
  build: { assetsInlineLimit: 0 },
})
