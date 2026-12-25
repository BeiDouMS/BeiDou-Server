import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: 'tests', workers: 1, timeout: 40000,
  use: {
    baseURL: 'http://127.0.0.1:18788',
    channel: process.env.BROWSER_CHANNEL || 'chrome',
    viewport: { width: 1440, height: 940 },
    screenshot: 'only-on-failure'
  },
  webServer: {
    command: 'npm run dev -- --port 18788',
    url: 'http://127.0.0.1:18788',
    reuseExistingServer: false,
    env: { GMS_PROXY_TARGET: 'http://127.0.0.1:1', VITE_API_BASE: '/api', VITE_LEGACY_BASE: 'http://localhost:8787', VITE_LEGACY_HISTORY: 'true' }
  }
})
