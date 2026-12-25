import { test, expect, type Page } from '@playwright/test'

const logins = [
  { route: '/login', name: '#username', password: '#password', endpoint: '/api/auth/v1/login' },
  { route: '/portal', name: '#player-account', password: '#player-password', endpoint: '/api/portal/v1/auth/login' }
]

async function submit(page: Page, form: typeof logins[number]) {
  await page.locator(form.name).fill('fixture')
  await page.locator(form.password).fill('test-input')
  const response = page.waitForResponse(res => new URL(res.url()).pathname === form.endpoint)
  await page.locator('form button[type=submit]').click()
  return response
}

for (const form of logins) {
  test(form.route + ' forwards browser POST through Vite without trusting foreign origins', async ({ page, request }) => {
    await page.route('**/api/portal/v1/public/articles*', r => r.fulfill({ json: { code: 20000, data: [] } }))
    await page.goto('/#' + form.route)
    // The login is intentionally not intercepted by Playwright.
    const response = await submit(page, form)
    expect(response.status()).toBe(200)
    expect((await response.json()).code).toBe(40002)
    await expect(page.getByText('TEST_LOGIN_REJECTED', { exact: true })).toBeVisible()
    const blocked = await request.post(form.endpoint, { headers: { Origin: 'https://foreign.invalid' }, data: {} })
    expect(blocked.status()).toBe(403)
    expect(await blocked.text()).toBe('Invalid CORS request')
  })
}
