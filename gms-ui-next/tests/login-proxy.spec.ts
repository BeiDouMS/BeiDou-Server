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
  test(form.route + ' distinguishes Spring source checks from account permission denials', async ({ page }) => {
    await page.route('**/api/portal/v1/public/articles*', r => r.fulfill({ json: { code: 20000, data: [] } }))
    let cors = true
    await page.route('**' + form.endpoint, r => cors
      ? r.fulfill({ status: 403, contentType: 'text/plain', body: 'Invalid CORS request' })
      : r.fulfill({ status: 403, json: { code: 403 } }))
    await page.goto('/#' + form.route)
    await submit(page, form)
    await expect(page.getByText('服务端拒绝了当前站点的请求，请检查访问地址或代理配置。', { exact: true })).toBeVisible()
    await page.getByRole('button', { name: '切换语言' }).click()
    await submit(page, form)
    await expect(page.getByText('The server rejected this site’s origin. Check the site address or proxy settings.', { exact: true })).toBeVisible()
    cors = false
    await submit(page, form)
    const denied = form.route === '/login' ? 'An administrator account is required' : 'Your account cannot perform this action.'
    await expect(page.getByText(denied, { exact: true })).toBeVisible()
    await expect(page).toHaveURL(new RegExp('#' + form.route + '$'))
  })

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
