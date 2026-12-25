import { test, expect, type Page } from '@playwright/test'
import { readFileSync } from 'node:fs'
import { catalog } from '../src/router/catalog'

const token = 'mock-admin-session'
const user = 'testadmin'
const home = '/dashboard/workplace'
const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true })
const path = (page: Page, value: string) => page.goto('/#' + value)
const captures = process.env.GMS_SCREENSHOTS
async function shot(page: Page, name: string) {
  if (!captures) return
  await page.evaluate(async () => {
    await document.fonts.ready
    await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))
  })
  await page.screenshot({ path: captures + '/' + name + '.png', fullPage: true, animations: 'disabled' })
}
const errors = new WeakMap<Page, string[]>()
test.beforeEach(async ({ page }) => {
  const issues: string[] = []
  errors.set(page, issues)
  page.on('pageerror', e => issues.push(e.message))
  page.on('console', msg => {
    if (msg.type() === 'warning' && /Failed to resolve|Missing required prop|Invalid prop|Not found .* key/.test(msg.text())) issues.push(msg.text())
  })
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const req = route.request()
    const url = new URL(req.url())
    const key = req.method() + ' ' + url.pathname.slice(4)
    const body = req.method() === 'POST' ? req.postDataJSON() : undefined
    if (body && !/^[a-f\d-]{36}$/.test(body.requestId)) issues.push('Missing requestId ' + key)
    if (key === 'GET /portal/v1/public/articles') {
      if (req.headers().authorization) issues.push('Unexpected portal authorization')
      return route.fulfill({ json: { code: 20000, data: [] } })
    }
    if (key !== 'POST /auth/v1/login' && req.headers().authorization !== 'Bearer ' + token) issues.push('Bad auth ' + key)
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data, responseId: 'mock' } })
    switch (key) {
      case 'POST /auth/v1/login':
        if (body?.data.username !== user || body?.data.password !== 'sample-password') issues.push('Invalid login envelope')
        return ok({ token })
      case 'GET /account/v1/info': return ok({ name: user, webadmin: 1, id: 1, permissions: ['*:*:*'], menus: [] })
      case 'DELETE /auth/v1/logout': return ok(null)
      case 'GET /server/v1/version': return ok('v0.83 · demo')
      case 'GET /server/v1/online': return ok(true)
      case 'GET /account/v1':
        return ok({ totalRow: 21, records: [{ id: 18, name: url.searchParams.get('name') || 'maple' + url.searchParams.get('page'),
          banned: false, loggedin: 2, pin: 'sensitive-mock', createdat: '2026-12-24 12:00:00' }] })
      case 'POST /account/v1': return ok(null)
      case 'GET /character/v1/account/18': return ok([{ id: 4, name: 'Moonwalker', jobName: '战士', worldName: 'World', level: 33 }])
      case 'POST /command/v1/getCommandListFromDB':
        return ok({ totalRow: 24, records: [{ syntax: 'help', description: '查看指令列表', enabled: true, level: 0, defaultLevel: 0 }] })
      case 'GET /partyQuest/v1/getChains':
        return ok([{ chainKey: 'KPQ', nameZh: '废弃都市', entryMap: 12, stageCount: 1, stageMaps: [15], bossMobs: [21],
          rewardItems: [], rewardNpc: 'npc', timeLimitMin: 20, hasBoss: true, dailyLimit: 0, enabled: true }])
      case 'POST /partyQuest/v1/getVisits':
        return ok(Array.from({ length: body.data.offset === 0 ? 21 : 1 }, (_, i) => ({
          id: i + 1, worldId: 0, channelId: 1, chainKey: 'KPQ', characterId: 31, characterName: 'Guest-' + (body.data.offset + i),
          eventType: 'ENTER', durationMs: 100, detail: '', eventAt: 1798156800000
        })))
      case 'GET /partyQuest/v1/getTargetList':
        return ok([{ name: 'Planned PQ', level: '30', size: '3', note: '', status: 'Planning' }])
      default:
        issues.push('Unexpected API ' + key)
        return route.abort()
    }
  })
})
test.afterEach(({ page }) => { expect(errors.get(page)).toEqual([]) })

async function login(page: Page, dest = home) {
  await path(page, dest)
  await expect(page.locator('#username')).toBeVisible()
  if (dest === home && !await page.locator('#username').inputValue()) {
    await shot(page, page.viewportSize()!.width < 600 ? 'mobile-login' : 'login')
  }
  await page.locator('#username').fill(user)
  await page.locator('#password').fill('sample-password')
  await button(page, '登录').click()
  await expect(page.locator('.app-main')).toBeVisible()
}

test('legacy menu coverage matches the four source route modules', async () => {
  const routes = ['dashboard', 'account', 'game', 'client'].flatMap(group =>
    [...readFileSync('../gms-ui/src/router/routes/modules/' + group + '.ts', 'utf8').matchAll(/path:\s*'([^']+)'/g)]
      .slice(1).map(match => '/' + group + '/' + match[1]))
  // The legacy elemental page is still being developed on a separate worktree.
  const expected = new Set([...routes, '/game/elemental'])
  expect(catalog.map(v => v.path).filter(path => !/^\/(management|system)\//.test(path)).sort()).toEqual([...expected].sort())
  expect(new Set(routes).size).toBe(routes.length)
})

test('authenticated menu, old links, search, tags, translation and logout', async ({ page }) => {
  await login(page)
  await expect(page.getByText('运行中', { exact: true })).toBeVisible()
  await expect(page.locator('.entries a')).toHaveCount(40)
  await expect(page.locator('.entries a[target=_blank]')).toHaveCount(27)
  await expect(page.locator('.entries a[href$="/game/elemental"]')).toHaveAttribute('href', 'http://localhost:8787/game/elemental')
  await shot(page, 'workplace')
  await page.keyboard.press('Control+k')
  const search = page.getByRole('dialog').getByRole('textbox')
  await search.fill('zz-missing')
  await expect(page.getByText('无匹配的菜单')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).not.toBeVisible()
  await expect(page).toHaveURL(/workplace$/)
  await button(page, '搜索菜单').click()
  await search.fill('command')
  await expect(page.locator('.results a')).toHaveCount(1)
  await search.press('Enter')
  await expect(page.getByText('查看指令列表')).toBeVisible()
  await page.locator('aside a[href="#/account/list"]').click()
  await expect(page.getByText('maple1')).toBeVisible()
  await button(page, '关闭标签 账户列表').click()
  await expect(page).toHaveURL(/commandInfo$/)
  await button(page, '切换主题').click()
  await expect(page.locator('html')).toHaveClass('dark')
  await button(page, '切换语言').click()
  await expect(page.getByText('Edit in legacy console', { exact: false })).toBeVisible()
  await button(page, user).hover()
  await page.getByText('Sign out', { exact: true }).click()
  await expect(page.locator('#username')).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBeNull()
})

test('nine business groups, roadmap and independent identities in one site', async ({ page }) => {
  await login(page)
  await expect(page.locator('aside .el-sub-menu')).toHaveCount(9)
  const rose = 'rgb(238, 102, 136)'
  const previous = page.getByRole('tab', { name: '全部', exact: true })
  await expect(page.locator('.tabs nav .active')).toHaveCSS('background-color', rose)
  await expect(page.locator('aside .el-menu-item:has(.router-link-active)')).toHaveCSS('box-shadow', /rgb\(238, 102, 136\)/)
  await expect(previous).toHaveCSS('background-color', rose)
  await page.getByRole('tab', { name: '活动与福利' }).click()
  await expect(page.getByRole('tab', { name: '活动与福利', selected: true })).toHaveCSS('background-color', rose)
  await expect(previous).not.toHaveCSS('background-color', rose)
  await expect(page.locator('.entries a')).toHaveCount(6)
  await expect(page.locator('.entries a[href$="/game/cdk"]')).toHaveCount(1)
  await button(page, '功能规划').click()
  await expect(page.getByText('system:audit:list')).toBeVisible()
  await page.getByRole('dialog').getByRole('link', { name: '进入玩家中心' }).click()
  await button(page, '使用示例角色进入').click()
  await expect(page.getByTestId('nav-profile')).toBeVisible()
  await button(page, '退出体验').click()
  await expect(page).toHaveURL(/#\/portal$/)
  expect(await page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBe(token)
  await button(page, '使用示例角色进入').click()
  await path(page, home)
  await expect(page.getByText('运行中', { exact: true })).toBeVisible()
  await button(page, user).hover()
  await page.getByText('退出登录', { exact: true }).click()
  await expect(page.locator('#username')).toBeVisible()
  await path(page, '/portal/center')
  await expect(page.getByTestId('nav-profile')).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBeNull()
})

for (const endpoint of ['auth/v1/login', 'account/v1/info']) {
  test('leaving a pending admin ' + endpoint + ' does not log in or redirect a player', async ({ page }) => {
    let release!: () => void
    const hold = new Promise<void>(resolve => { release = resolve })
    const pattern = '**/api/' + endpoint
    const intercepted = page.waitForRequest(pattern)
    await page.route(pattern, async route => {
      await hold
      await route.fulfill({ json: { code: 20000, data: { token, name: user, webadmin: 1, id: 1, permissions: ['*:*:*'], menus: [] } } })
    })
    await path(page, '/login')
    await page.locator('#username').fill(user)
    await page.locator('#password').fill('sample-password')
    await button(page, '登录').click()
    await intercepted
    await page.getByRole('link', { name: '玩家中心' }).click()
    await expect(page).toHaveURL(/#\/portal$/)
    release()
    await button(page, '使用示例角色进入').click()
    await expect(page.getByTestId('nav-profile')).toBeVisible()
    expect(await page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBeNull()
  })
}

test('login remains usable after the same login component handles a guarded route', async ({ page }) => {
  await path(page, '/login')
  await expect(page.locator('#username')).toBeVisible()
  await login(page, '/account/list')
  await expect(page.getByText('maple1')).toBeVisible()
})

test('a 401 while the player page is loading does not cancel navigation', async ({ page }) => {
  let release401!: () => void
  let showPage!: () => void
  const hold = new Promise<void>(resolve => { release401 = resolve })
  const pending = new Promise<void>(resolve => { showPage = resolve })
  const status = '**/api/server/v1/online'
  await page.route(status, async route => { await hold; await route.fulfill({ status: 401 }) })
  const request = page.waitForRequest(status)
  await login(page)
  await request
  const site = '**/src/views/portal/index.vue*'
  await page.route(site, async route => { await pending; await route.continue() })
  const navigation = page.waitForRequest(site)
  await page.getByRole('link', { name: '进入玩家中心' }).click()
  await navigation
  release401()
  await expect.poll(() => page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBeNull()
  showPage()
  await expect(page).toHaveURL(/#\/portal$/)
  await expect(button(page, '使用示例角色进入')).toBeVisible()
})

test('late admin 401 does not interrupt a player preview', async ({ page }) => {
  let release!: () => void
  const hold = new Promise<void>(resolve => { release = resolve })
  const pattern = '**/api/server/v1/online'
  await page.route(pattern, async route => { await hold; await route.fulfill({ status: 401 }) })
  const loading = page.waitForRequest(pattern)
  await login(page)
  await loading
  await page.getByRole('link', { name: '进入玩家中心' }).click()
  await button(page, '使用示例角色进入').click()
  await expect(page.getByTestId('nav-profile')).toBeVisible()
  release()
  await expect.poll(() => page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBeNull()
  await expect(page.getByTestId('nav-profile')).toBeVisible()
  await expect(page.locator('.el-message')).toHaveCount(0)
})

test('dark account filters keep the selected page and date legible', async ({ page }) => {
  await login(page, '/account/list')
  await button(page, '切换主题').click()
  const darkInk = 'rgb(25, 31, 38)'
  await expect(page.locator('.el-pager li.is-active')).toHaveCSS('color', darkInk)
  const from = page.locator('.dates input').first()
  await from.click()
  await page.locator('.el-date-table:visible td.today').click()
  await expect(page.locator('.el-date-table:visible')).toHaveCount(0)
  await from.click()
  await expect(page.locator('.el-date-table:visible td.current .el-date-table-cell__text')).toHaveCSS('color', darkInk)
  await page.keyboard.press('Escape')
})

test('account paging, search, detail and safe create', async ({ page }) => {
  await login(page, '/account/list')
  await expect(page.getByText('maple1')).toBeVisible()
  await shot(page, 'account')
  await page.locator('.el-pager li').filter({ hasText: /^2$/ }).click()
  await expect(page.getByText('maple2')).toBeVisible()
  await page.getByPlaceholder('支持模糊查询').fill('sample01')
  const searched = page.waitForRequest(r => r.url().includes('name=sample01'))
  await button(page, '搜索').click()
  expect(new URL((await searched).url()).searchParams.get('page')).toBe('1')
  await expect(page.getByText('sample01')).toBeVisible()
  await button(page, '详情').click()
  await expect(page.getByText('Moonwalker')).toBeVisible()
  await expect(page.getByText('sensitive-mock')).toHaveCount(0)
  await page.keyboard.press('Escape')
  await button(page, '新增账号').click()
  const dialog = page.getByRole('dialog')
  const inputs = dialog.locator('input')
  await inputs.nth(0).fill('sample-user-12345')
  await inputs.nth(1).fill('test-pass')
  await inputs.nth(2).fill('test-pass')
  await inputs.nth(3).fill('2000-01-02')
  await inputs.nth(3).press('Enter')
  await expect(dialog.getByText('账号名应为 6 至 13 个字符')).toBeVisible()
  await inputs.nth(0).fill('sample02')
  const created = page.waitForRequest(r => r.method() === 'POST' && r.url().endsWith('/account/v1'))
  await dialog.getByRole('button', { name: '确定' }).click()
  expect((await created).postDataJSON().data).toEqual({ name: 'sample02', password: 'test-pass', birthday: '2000-01-02', language: 3 })
})

test('GM search keeps level zero and disabled status', async ({ page }) => {
  await login(page, '/game/commandInfo')
  await expect(page.getByText('查看指令列表')).toBeVisible()
  await shot(page, 'command')
  await page.locator('.el-select').nth(0).click()
  await page.getByRole('option', { name: '0', exact: true }).click()
  await page.locator('.el-select').nth(1).click()
  await page.getByRole('option', { name: '停用' }).click()
  const filter = page.waitForRequest('**/getCommandListFromDB')
  await button(page, '查询').click()
  expect((await filter).postDataJSON().data).toMatchObject({ pageNo: 1, pageSize: 20, level: 0, levelList: [0], enabled: false })
  const reset = page.waitForRequest('**/getCommandListFromDB')
  await button(page, '重置').click()
  expect((await reset).postDataJSON().data).toEqual({ pageNo: 1, pageSize: 20, syntax: '' })
})

test('quest notes are protected and audit uses server paging', async ({ page }) => {
  await login(page, '/game/partyQuest')
  await expect(page.getByText(/接口未返回原备注/)).toBeVisible()
  await shot(page, 'party')
  await button(page, '废弃都市').click()
  await expect(button(page, '保存')).toBeDisabled()
  await button(page, '关闭').last().click()
  await page.getByRole('tab', { name: '进入审计' }).click()
  await expect(page.getByText('Guest-0', { exact: true })).toBeVisible()
  await expect(page.getByText('Guest-20', { exact: true })).toHaveCount(0)
  const query = page.waitForRequest('**/getVisits')
  await button(page, '下一页').click()
  expect((await query).postDataJSON().data).toMatchObject({ offset: 20, limit: 21 })
  await expect(page.getByText('Guest-20', { exact: true })).toBeVisible()
  await page.getByRole('tab', { name: '目标名录' }).click()
  await expect(page.getByText('Planned PQ')).toBeVisible()
})

test('non-admin and unauthorized sessions fail closed', async ({ page }) => {
  await page.route('**/api/account/v1/info', route => route.fulfill({ json: { code: 20000, data: { name: user, webadmin: 0 } } }))
  await path(page, '/account/list')
  await page.locator('#username').fill(user)
  await page.locator('#password').fill('sample-password')
  await button(page, '登录').click()
  await expect(page.getByText('此账号没有新版后台管理权限')).toBeVisible()
  await expect(page.locator('.app-main')).toHaveCount(0)
  await page.unroute('**/api/account/v1/info')
  await login(page)
  await expect(page.getByText('运行中', { exact: true })).toBeVisible()
  await page.route('**/api/server/v1/online', route => route.fulfill({ status: 401 }))
  await button(page, '刷新').click()
  await expect(page.locator('#username')).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.length)).toBe(0)
})

test('initial unauthorized response clears cached session on a deep link', async ({ page }) => {
  await page.addInitScript(value => sessionStorage.setItem('bd.admin.session', value), token)
  await page.route('**/api/account/v1/info', route => route.fulfill({ status: 401 }))
  await path(page, '/game/commandInfo')
  await expect(page.locator('#username')).toBeVisible()
  await expect(page.locator('.app-main')).toHaveCount(0)
  expect(await page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBeNull()
  await page.unroute('**/api/account/v1/info')
  await page.locator('#username').fill(user)
  await page.locator('#password').fill('sample-password')
  await button(page, '登录').click()
  await expect(page.getByText('查看指令列表')).toBeVisible()
})

test('failed reads do not show stale data and external redirects are ignored', async ({ page }) => {
  await login(page, '/login?redirect=https://invalid.example/')
  await expect(page).toHaveURL(/workplace$/)
  await expect(page.getByText('运行中', { exact: true })).toBeVisible()
  await page.route('**/api/server/v1/online', route => route.fulfill({ json: { code: 40000, message: 'mock unavailable' } }))
  await button(page, '刷新').click()
  await expect(page.getByText('未获取', { exact: true })).toBeVisible()
  await expect(page.getByText('运行中', { exact: true })).toHaveCount(0)
  await expect(page.locator('.app-main')).toBeVisible()
})

test('403 on verification denies access and clears the temporary token', async ({ page }) => {
  await page.route('**/api/account/v1/info', route => route.fulfill({ status: 403 }))
  await path(page, '/account/list')
  await page.locator('#username').fill(user)
  await page.locator('#password').fill('sample-password')
  await button(page, '登录').click()
  await expect(page.getByText('此账号没有新版后台管理权限')).toBeVisible()
  await expect(page.locator('.app-main')).toHaveCount(0)
  expect(await page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBeNull()
})

test('a delayed logout cannot end a newer session', async ({ page }) => {
  let release!: () => void
  const hold = new Promise<void>(resolve => { release = resolve })
  await page.route('**/api/auth/v1/logout', async route => {
    await hold
    await route.fulfill({ status: 401 })
  })
  await login(page, '/game/commandInfo')
  const outgoing = page.waitForRequest('**/api/auth/v1/logout')
  await button(page, user).hover()
  await page.getByText('退出登录', { exact: true }).click()
  await outgoing
  await expect(page.locator('#username')).toBeVisible()
  await login(page, '/account/list')
  const finished = page.waitForResponse('**/api/auth/v1/logout')
  release()
  await finished
  await expect(page.getByText('maple1')).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBe(token)
})

test('a future complete quest record retains its note when saved', async ({ page }) => {
  await page.route('**/api/partyQuest/v1/getChains', route => route.fulfill({ json: { code: 20000, data: [{
    chainKey: 'KPQ', nameZh: '废弃都市', stageMaps: [], bossMobs: [], rewardItems: [], dailyLimit: 2, enabled: true, remark: '保留原备注'
  }] } }))
  await page.route('**/api/partyQuest/v1/setConfig', route => route.fulfill({ json: { code: 20000, data: true } }))
  await login(page, '/game/partyQuest')
  await button(page, '废弃都市').click()
  await page.getByRole('dialog').locator('.el-switch').click()
  const saved = page.waitForRequest('**/api/partyQuest/v1/setConfig')
  await button(page, '保存').click()
  expect((await saved).postDataJSON().data).toEqual({ chainKey: 'KPQ', dailyLimit: 2, enabled: false, remark: '保留原备注' })
  await expect(page.getByText('已保存副本配置')).toBeVisible()
})

test('mobile sidebar, no horizontal document scroll, restored session', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await login(page)
  await expect(page.locator('aside')).not.toBeVisible()
  await shot(page, 'mobile')
  await button(page, '展开或收起侧栏').click()
  await page.locator('aside a[href="#/account/list"]').click()
  await expect(page.locator('aside')).not.toBeVisible()
  await expect(page).toHaveURL(/account\/list$/)
  await expect(page.getByText('maple1')).toBeVisible()
  await page.reload()
  await expect(page.getByText('maple1')).toBeVisible()
  await shot(page, 'mobile-account')
  for (const route of ['/account/list', '/game/commandInfo', '/game/partyQuest', home]) {
    await path(page, route)
    const selectors: Record<string, string> = {
      '/account/list': '.accounts', '/game/commandInfo': 'form .el-select', '/game/partyQuest': '.party-quest', [home]: '.workplace'
    }
    await expect(page.locator('.app-main ' + selectors[route]).first()).toBeVisible()
    expect(await page.evaluate(() => document.body.scrollWidth <= innerWidth)).toBe(true)
  }
})
