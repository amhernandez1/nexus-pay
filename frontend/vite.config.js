import { readFileSync } from 'node:fs'
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig(({ command }) => {
  const config = { plugins: [react()] }
  if (command === 'build') return config

  const { NEXUS_DEV_KEY_PATH, NEXUS_DEV_CERT_PATH } = process.env
  if (!NEXUS_DEV_KEY_PATH || !NEXUS_DEV_CERT_PATH) {
    throw new Error('Configura NEXUS_DEV_KEY_PATH y NEXUS_DEV_CERT_PATH para HTTPS local.')
  }

  return {
    ...config,
    server: {
      host: 'localhost',
      port: 5173,
      strictPort: true,
      https: {
        key: readFileSync(NEXUS_DEV_KEY_PATH),
        cert: readFileSync(NEXUS_DEV_CERT_PATH),
      },
      proxy: {
        '^/api(?:/|$)': { target: 'http://127.0.0.1:8080' },
      },
    },
  }
})
