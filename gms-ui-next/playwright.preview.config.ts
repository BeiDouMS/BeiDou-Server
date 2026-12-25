import { defineConfig } from '@playwright/test'

const baseURL = 'http://127.0.0.1:18789'
export default defineConfig({
  testDir: 'tests', testMatch: 'preview.ts', workers: 1,
  use: { baseURL, channel: process.env.BROWSER_CHANNEL || 'chrome' },
  webServer: {
    command: 'npm run preview -- --host 127.0.0.1 --port 18789 --strictPort',
    url: baseURL, reuseExistingServer: false, env: { GMS_PROXY_TARGET: 'http://127.0.0.1:1' }
  }
})
