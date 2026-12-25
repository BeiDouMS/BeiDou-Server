import { expect, test, type Page } from '@playwright/test'

const captures = process.env.GMS_SCREENSHOTS
const attempts = new WeakMap<Page, string[]>()
const byName = (page: Page, name: string) => page.getByRole('button', { name, exact: true })
async function capture(page: Page, name: string) {
  if (!captures) return
  await page.evaluate(async () => {
    await document.fonts.ready
    await Promise.all([...document.images].map(img => img.decode()))
    await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))
  })
  await page.screenshot({ path: captures + '/' + name + '.png', fullPage: true, animations: 'disabled' })
}
async function center(page: Page) {
  await page.goto('/#/portal')
  await byName(page, '使用示例角色进入').click()
  await expect(page.getByTestId('nav-profile')).toBeVisible()
}
test.beforeEach(async ({ page }) => {
  const errors: string[] = []
  attempts.set(page, errors)
  page.on('pageerror', e => errors.push(e.message))
  page.on('console', msg => {
    if (msg.type() === 'warning' && /Failed to resolve|Invalid prop|Not found .* key/.test(msg.text())) errors.push(msg.text())
  })
  await page.route('**/*', route => {
    const req = route.request()
    const url = new URL(req.url())
    if (url.origin === 'http://127.0.0.1:18788' && url.pathname === '/api/portal/v1/public/articles' &&
        req.method() === 'GET' && !req.headers().authorization && !req.headers().cookie) {
      const category = url.searchParams.get('category') ?? ''
      const titles: Record<string, string> = { notice: '枫叶邮局开放体验', play: '组队探索与收集', guide: '怎样试用兑换功能？' }
      if (!titles[category]) errors.push('Unexpected category: ' + category)
      return route.fulfill({ json: { code: 20000, data: [{
        id: 1, category, title: titles[category], body: '公开文章', locale: 'zh-CN', updatedAt: '2026-12-25'
      }] } })
    }
    if (url.pathname.startsWith('/api/') || req.headers().authorization || req.method() !== 'GET' || url.host !== '127.0.0.1:18788') {
      errors.push(req.url())
      return route.abort()
    }
    return route.continue()
  })
})
test.afterEach(({ page }) => { expect(attempts.get(page)).toEqual([]) })

test('an existing admin token is never sent on player entry or reload', async ({ page }) => {
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'never-send-me'))
  await center(page)
  await page.reload()
  await expect(page.getByTestId('nav-profile')).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBe('never-send-me')
})

test('obsolete player links stay in the player portal', async ({ page }) => {
  await center(page)
  for (const path of ['me/inventory', 'center/equipment']) {
    await page.goto('/#/portal/' + path)
    await expect(page).toHaveURL(/#\/portal$/)
    await expect(page.getByTestId('player-login')).toBeVisible()
    await expect(page.getByTestId('nav-history')).toHaveCount(0)
  }
})

test('guest content, identity guard and no access to management', async ({ page }) => {
  await page.goto('/#/portal/center')
  await expect(page).toHaveURL(/#\/portal$/)
  await expect(page.getByText('枫叶邮局开放体验')).toBeVisible()
  await capture(page, 'portal')
  await page.getByRole('tab', { name: '玩法' }).click()
  await expect(page.getByText('组队探索与收集')).toBeVisible()
  await page.getByRole('tab', { name: '攻略' }).click()
  await expect(page.getByText('怎样试用兑换功能？')).toBeVisible()
  await byName(page, '使用示例角色进入').click()
  await expect(page.getByTestId('nav-profile')).toBeVisible()
  await page.goto('/#/account/list')
  await expect(page.locator('#username')).toBeVisible()
  await expect(page.locator('.app-main')).toHaveCount(0)
  await page.goto('/#/portal/center')
  await capture(page, 'player')
  await byName(page, '退出体验').click()
  await expect(page).toHaveURL(/#\/portal$/)
  expect(await page.evaluate(() => sessionStorage.getItem('bd.portal.preview'))).toBeNull()
  await page.goBack()
  await expect(page.getByTestId('nav-profile')).toHaveCount(0)
})

test('player preview shows profile and progress for the chosen character in both languages', async ({ page }) => {
  await center(page)
  await expect(page.getByTestId('nav-inventory')).toHaveCount(0)
  await expect(page.getByTestId('nav-equipment')).toHaveCount(0)
  await expect(page.getByText('风车小丘', { exact: true })).toBeVisible()
  await page.getByTestId('character').click()
  await page.getByRole('option', { name: /青芽小雨/ }).click()
  await expect(page.getByText('晨雾山谷', { exact: true })).toBeVisible()
  await page.getByTestId('nav-progress').click()
  await expect(page.getByText('2 / 7')).toBeVisible()
  await capture(page, 'player-progress')
  await byName(page, '切换语言').click()
  await expect(page.getByText('Weekly check-ins')).toBeVisible()
  await expect(page.locator('nav')).not.toContainText(/Inventory|Equipment/)
  await byName(page, 'Toggle theme').click()
  await expect(page.locator('html')).toHaveClass('dark')
  await page.getByTestId('nav-exchange').click()
  await capture(page, 'player-dark')
})

test('cancel and confirm mock actions, reject duplicates, isolate and reset records', async ({ page }) => {
  await center(page)
  const id = (key: string) => page.getByTestId(key)
  await id('nav-cdk').click()
  await id('reward-ticket').click()
  await id('reward-cancel').click()
  await expect(id('reward-balance')).toHaveText('80')
  for (const [screen, offer, amount] of [
    ['cdk', 'ticket', '110'], ['gift', 'welcome', '130'], ['exchange', 'potions', '110'],
    ['member', 'week', '120'], ['charge', 'small', '130']
  ]) {
    await id('nav-' + screen).click()
    await id('reward-' + offer).click()
    await expect(page.getByRole('dialog').getByText('白桦小满')).toBeVisible()
    if (screen === 'exchange') await capture(page, 'confirm')
    await id('reward-confirm').click()
    await expect(id('reward-balance')).toHaveText(amount)
    await expect(id('reward-' + offer)).toBeDisabled()
    if (screen === 'member') await expect(id('reward-month')).toBeDisabled()
  }
  await id('nav-history').click()
  await expect(id('reward-record')).toHaveCount(5)
  await id('character').click()
  await page.getByRole('option', { name: /青芽小雨/ }).click()
  await expect(id('reward-record')).toHaveCount(0)
  await expect(id('reward-balance')).toHaveText('80')
  await id('nav-exchange').click()
  await id('reward-blade').click()
  await id('reward-confirm').click()
  await expect(id('reward-potions')).toBeDisabled()
  await id('character').click()
  await page.getByRole('option', { name: /白桦小满/ }).click()
  await expect(id('reward-balance')).toHaveText('130')
  await page.reload()
  await id('nav-history').click()
  await expect(id('reward-record')).toHaveCount(0)
})

test('skill tabs retain selection on hover, keyboard navigation and theme changes', async ({ page }) => {
  await page.goto('/#/portal')
  const rose = 'rgb(238, 102, 136)'
  const notice = page.getByRole('tab', { name: '公告' })
  const play = page.getByRole('tab', { name: '玩法' })
  await expect(play).toHaveCSS('background-color', 'rgb(230, 231, 233)')
  await expect(byName(page, '使用示例角色进入')).toHaveCSS('background-color', 'rgb(34, 85, 119)')
  await expect(page.locator('.guest > a')).toHaveCSS('background-color', 'rgb(204, 221, 238)')
  await expect(page.locator('.guest .el-input__wrapper').first()).toHaveCSS('background-color', 'rgb(255, 255, 255)')
  await play.hover()
  await expect(play).toHaveCSS('background-color', 'rgb(221, 238, 255)')
  await expect(notice).toHaveCSS('background-color', rose)
  await expect(play).not.toHaveCSS('background-color', rose)
  await notice.press('ArrowRight')
  await expect(play).toHaveAttribute('aria-selected', 'true')
  await expect(play).toHaveCSS('color', 'rgb(44, 16, 32)')
  await expect(play).toHaveCSS('outline-style', 'solid')
  await expect(play).toHaveCSS('background-color', rose)
  await byName(page, '切换主题').click()
  await expect(play).toHaveCSS('background-color', rose)
  await expect(notice).not.toHaveCSS('background-color', rose)
  await byName(page, '使用示例角色进入').click()
  await byName(page, '冒险手册').press('Tab')
  const exit = byName(page, '退出体验')
  await expect(exit).toBeFocused()
  await expect(exit).toHaveCSS('outline-color', 'rgb(255, 255, 255)')
  await byName(page, '切换主题').click()
  await byName(page, '冒险手册').press('Tab')
  await expect(exit).toHaveCSS('outline-color', 'rgb(255, 255, 255)')
  await byName(page, '切换主题').click()
  const progress = page.getByTestId('nav-progress')
  await progress.click()
  await expect(progress).toHaveCSS('box-shadow', /rgb\(238, 102, 136\)/)
  await expect(page.getByTestId('nav-profile')).toHaveCSS('box-shadow', 'none')
})

test('small screens keep controls inside the layout in both languages', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await center(page)
  for (const lang of ['zh-CN', 'en-US']) {
    if (lang === 'en-US') await byName(page, '切换语言').click()
    await expect(page.locator('nav [data-testid^="nav-"]')).toHaveCount(8)
    for (const screen of ['profile','progress','cdk','gift','exchange','member','charge','history']) {
      await page.getByTestId('nav-' + screen).click()
      expect(await page.evaluate(() => document.body.scrollWidth <= innerWidth), screen + lang).toBeTruthy()
      if (lang === 'zh-CN' && screen === 'exchange') await capture(page, 'mobile-exchange')
    }
  }
})
