import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Dev server mirrors the Nginx routing used in Docker. Ports follow deploy/docker-compose/.env.
const orderService = process.env.ORDER_SERVICE_URL ?? 'http://localhost:8080'
const ticketWorker = process.env.TICKET_WORKER_URL ?? 'http://localhost:8082'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api/v1/tickets/': ticketWorker,
      '/api/': orderService,
    },
  },
})
