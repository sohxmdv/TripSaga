import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// The browser only ever calls /api/... on the Vite dev server, which forwards it to the
// API gateway. Same origin for the browser, so no CORS configuration is needed.
// GATEWAY_URL can point elsewhere (e.g. http://localhost:8080 is the default).
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': { target: process.env.GATEWAY_URL || 'http://localhost:8080', changeOrigin: true },
    },
  },
});
