import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './tests', workers: 1, timeout: 45000,
  expect: { timeout: 10000 },
  use: {
    channel: process.env.BROWSER_CHANNEL || 'chrome',
    baseURL: 'http://127.0.0.1:18797',
    viewport: { width: 1440, height: 900 }
  },
  webServer: {
    command: 'node tests/serve.mjs',
    url: 'http://127.0.0.1:18797',
    reuseExistingServer: false,
    env: { RUOYI_PROXY_TARGET: 'http://127.0.0.1:1', GMS_PROXY_TARGET: 'http://127.0.0.1:1' }
  }
})
