import { test, expect, type Page } from '@playwright/test'

async function setup(page: Page) {
  const media: string[] = []
  page.on('request', req => {
    if (req.resourceType() === 'media') media.push(new URL(req.url()).pathname)
  })
  await page.route(url => /^\/(dev-api|api)\//.test(url.pathname), route => {
    const path = new URL(route.request().url()).pathname
    const response: Record<string, object> = {
      '/dev-api/captchaImage': { code: 200, captchaEnabled: false },
      '/dev-api/login': { code: 200, token: 'admin-fixture' },
      '/dev-api/getInfo': { code: 200, user: { userId: 4, userName: 'staff' }, roles: ['staff'], permissions: [] },
      '/api/portal/v1/public/articles': { code: 20000, data: [] }
    }
    return route.fulfill({ json: response[path] || { code: 200, data: [] } })
  })
  await page.goto('/login')
  await expect(page.locator('.login-form button[type=submit]')).toBeEnabled()
  return {
    media, audio: page.locator('audio[data-town-player]'),
    button: (name: string) => page.getByRole('button', { name, exact: true })
  }
}

async function login(page: Page) {
  await page.locator('input[autocomplete=username]').fill('staff')
  await page.locator('.login-form input[type=password]').fill('fixture-only')
  await page.locator('.login-form button[type=submit]').click()
  await expect(page.locator('.maple-workbench')).toBeVisible()
}

test('登录前按需播放，进入后台保留同一个播放器，可固定曲目、调背景和静音', async ({ page }) => {
  const { button, media, audio } = await setup(page)
  await button('明珠港').click()
  await expect(page.locator('.maple-auth')).toHaveCSS('background-image', /harbor/)
  expect(media).toEqual([])
  await expect(audio).toHaveCount(1)
  await button('播放音乐').click()
  await page.waitForFunction(() => document.querySelector('audio')!.currentTime > 0.25)
  expect(media.length).toBeGreaterThan(0)
  expect(media.every(url => url.endsWith('/harbor.mp3'))).toBe(true)
  const node = await audio.elementHandle()
  const start = await node!.evaluate(el => (el as HTMLAudioElement).currentTime)
  await login(page)
  expect(await node!.evaluate(el => el === document.querySelector('audio'))).toBe(true)
  await expect(audio).toHaveJSProperty('paused', false)
  expect(await audio.evaluate(el => (el as HTMLAudioElement).currentTime)).toBeGreaterThan(start)
  await expect(page.locator('.app-main')).toHaveCSS('background-image', /harbor/)
  await button('城镇与音乐').click()
  await page.getByLabel('音乐跟随城镇').uncheck()
  await button('魔法密林').click()
  await expect(audio).toHaveAttribute('data-track', 'harbor')
  await expect(page.locator('.app-main')).toHaveCSS('background-image', /grove/)
  await page.getByLabel('固定曲目').selectOption('title')
  await expect(audio).toHaveAttribute('data-track', 'title')
  await page.waitForFunction(() => {
    const player = document.querySelector('audio')!
    return !player.paused && player.currentTime > 0.1 && new URL(player.currentSrc).pathname.endsWith('/title.mp3')
  })
  await expect(page.locator('.app-main')).toHaveCSS('background-image', /grove/)
  await page.getByLabel('固定曲目').selectOption('meadow')
  await expect(audio).toHaveAttribute('data-track', 'meadow')
  await expect(page.locator('.app-main')).toHaveCSS('background-image', /grove/)
  await page.getByLabel('音乐跟随城镇').check()
  await expect(audio).toHaveAttribute('data-track', 'grove')
  await expect(audio).toHaveJSProperty('paused', false)
  await button('静音').click()
  await expect(audio).toHaveJSProperty('muted', true)
  await page.getByLabel('后台背景浓度').press('Home')
  await expect(page.locator('.app-main')).not.toHaveCSS('background-image', /url\(/)
  await audio.evaluate(el => (el as HTMLAudioElement).pause())
  await expect(button('播放音乐')).toBeVisible()
  await button('播放音乐').click()
  await page.locator('.maple-workbench a[href="/portal"]').click()
  await expect(page).toHaveURL('/portal')
  await expect(audio).toHaveJSProperty('paused', true)
})

test('窄屏下偏好跨刷新保留，播放失败仍可登录', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 568 })
  const { button, audio } = await setup(page)
  await button('魔法密林').click()
  await page.getByLabel('音乐音量').press('End')
  await button('静音').click()
  await page.reload()
  await expect(button('魔法密林')).toHaveAttribute('aria-pressed', 'true')
  await expect(audio).toHaveJSProperty('muted', true)
  await expect(audio).toHaveJSProperty('volume', 1)
  await expect(audio).not.toHaveAttribute('src')
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320)
  await page.route('**/*.mp3', route => route.abort())
  await button('播放音乐').click()
  await expect(page.locator('.town-deck [role=status]')).toContainText('无法播放')
  await login(page)
  await button('城镇与音乐').click()
  await expect(button('播放音乐')).toBeVisible()
  await expect(page.locator('.town-deck')).toBeInViewport({ ratio: 0.95 })
})
