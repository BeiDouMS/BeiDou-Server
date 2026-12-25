import { test, expect } from '@playwright/test'

// Run only against a default build served by the isolated preview project.
test('production bundle only offers same-site game pages', async ({ page, baseURL }) => {
  const unexpected: string[] = []
  await page.route('**/*', async route => {
    const url = new URL(route.request().url())
    if (url.origin !== baseURL) {
      unexpected.push(url.origin)
      return route.abort()
    }
    if (url.pathname === '/' || url.pathname.startsWith('/assets/')) return route.continue()
    const endpoints: Record<string, unknown> = {
      '/portal/v1/public/articles': [],
      '/auth/v1/login': { token: 'preview-session' },
      '/account/v1/info': { name: 'preview', webadmin: 1, id: 1, permissions: ['*:*:*'], menus: [] },
      '/server/v1/online': false,
      '/server/v1/version': 'v0.83'
    }
    if (url.pathname in endpoints) return route.fulfill({ json: { code: 20000, data: endpoints[url.pathname] } })
    unexpected.push(url.pathname)
    return route.abort()
  })
  await page.goto('/')
  await page.locator('#username').fill('preview')
  await page.locator('#password').fill('mock-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByText('已停止', { exact: true })).toBeVisible()
  await expect(page.locator('.entries a')).toHaveCount(40)
  await expect(page.locator('.entries a:not([href^="#/"])')).toHaveCount(0)
  await expect(page.locator('a[target="_blank"]')).toHaveCount(0)
  await page.getByRole('link', { name: '进入玩家中心' }).click()
  await page.getByRole('button', { name: '使用示例角色进入' }).click()
  await page.getByTestId('nav-progress').click()
  await expect(page.getByText('5 / 7')).toBeVisible()
  await expect(page.getByTestId('nav-inventory')).toHaveCount(0)
  await expect(page.getByTestId('nav-equipment')).toHaveCount(0)
  await page.getByRole('button', { name: '退出体验' }).click()
  await expect(page).toHaveURL(/#\/portal$/)
  expect(unexpected).toEqual([])
})
