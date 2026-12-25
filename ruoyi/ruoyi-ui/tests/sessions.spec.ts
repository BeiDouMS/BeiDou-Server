import { expect, test, type Page, type Request } from '@playwright/test'

const home = '/maple/dashboard/workplace'
const game = '/dev-api/maple-api'
const system = { name: 'System', path: '/system', component: 'Layout', meta: { title: '系统管理' },
  children: [{ name: 'Menu', path: 'menu', component: 'system/menu/index', meta: { title: '菜单管理' } }] }
const maple = { name: 'MapleHub', path: '/maple', component: 'Layout', meta: { title: '游戏管理' },
  children: [
    { name: 'Workplace', path: 'dashboard/workplace', component: 'maple/index', meta: { title: '游戏工作台', noCache: true } },
    { name: 'Inventory', path: 'game/inventory', component: 'maple/index', meta: { title: '背包', noCache: true } }
  ] }

function gate() {
  let release!: () => void
  const wait = new Promise<void>(resolve => { release = resolve })
  return { wait, release }
}

type WorldCase = 'open' | 'edit' | 'game-read' | 'game-denied' | 'hidden-group' | 'hidden-page'
const elementalPath = '/maple/world/elemental'
const elementalApi = game + '/elemental/v1/config'
const elementalConfig = {
  enabled: 'true', secondary_line_enabled: 'false', switch_cooldown_ms: '1000', power_divisor: '220',
  power_diminish: '0.3', off_element_ratio: '0.25', base_bonus_ratio: '0.15', same_origin_bonus: '0.15',
  weak_base_mult: '1.5', resist_base_mult: '0.5', break_immune_pen: '0.3', break_immune_mult: '0.25'
}

async function fixture(page: Page, mode?: WorldCase, hiddenLogs = false, controls: string[] = []) {
  const world = {
    name: 'MapleGroupWorld', path: 'world', component: 'ParentView', hidden: mode === 'hidden-group',
    meta: { title: '世界与副本', icon: 'international' },
    children: [{ name: 'MapleOpsElemental', path: 'elemental', component: 'maple/index', hidden: mode === 'hidden-page',
      meta: { title: '元素系统热配置', noCache: true } }]
  }
  // 切换栏目用例沿用实际迁移后的 ParentView，其他用例同时覆盖未分组的旧菜单数据。
  const base = hiddenLogs ? [
    { name: 'MapleGroupDesk', path: 'dashboard', component: 'ParentView', meta: { title: '工作与查询' },
      children: [{ ...maple.children[0], path: 'workplace' }] },
    { name: 'MapleGroupPlayers', path: 'account', component: 'ParentView', meta: { title: '玩家与风控' },
      children: [{ ...maple.children[1], path: 'inventory' }] }
  ] : maple.children
  const gameTree = mode ? { ...maple, children: [...base, world] } : maple
  const hostPermissions = ['maple:workplace:open', 'maple:inventory:open', 'system:menu:list']
  const systemTree = hiddenLogs ? { ...system, children: [...system.children, {
    name: 'Log', path: 'log', component: 'ParentView', hidden: true, meta: { title: '日志管理' },
    children: [{ name: 'Operlog', path: 'operlog', component: 'monitor/operlog/index', meta: { title: '操作日志' } }]
  }] } : system
  hostPermissions.push(...controls)
  if (hiddenLogs) hostPermissions.push('monitor:operlog:list')
  if (mode) hostPermissions.push('maple:elemental:open')
  if (mode && mode !== 'open') hostPermissions.push('maple:elemental:edit')
  const gameRoles = mode === 'game-denied' ? { permissions: [], menus: ['/dashboard/workplace'] }
    : mode === 'game-read' || mode === 'edit' ? {
      permissions: ['game:elemental:list', ...(mode === 'edit' ? ['game:elemental:edit'] : [])],
      menus: ['/dashboard/workplace', '/game/elemental']
    } : { permissions: ['*:*:*'], menus: [] }
  const requests: Request[] = []
  const state = { gameAccess: true, gameExpiry: false, outerExpiry: false,
    delayVersion: undefined as Promise<void> | undefined,
    delayLogout: undefined as Promise<void> | undefined }
  await page.route(url => /^\/(dev-api|api)\//.test(url.pathname), async route => {
    const request = route.request()
    requests.push(request)
    const path = new URL(request.url()).pathname
    const send = (json: object) => route.fulfill({ json })
    const ok = (data: unknown) => send({ code: 200, data })
    const result = (data: unknown) => send({ code: 20000, data })
    if (path.startsWith('/api/portal/v1/')) return result([])
    if (path === '/dev-api/captchaImage') return send({ code: 200, captchaEnabled: false })
    if (path === '/dev-api/login') return send({ code: 200, token: state.gameAccess ? 'outer' : 'new' })
    if (path === '/dev-api/getInfo') return send({
      code: 200, user: { userId: 7, userName: 'staff', nickName: state.gameAccess ? 'Staff' : 'Reader', avatar: '' },
      roles: ['employee'], permissions: state.gameAccess ? hostPermissions : ['system:menu:list']
    })
    if (path === '/dev-api/getRouters') return ok(state.gameAccess ? [systemTree, gameTree] : [systemTree])
    if (path === '/dev-api/logout') {
      await state.delayLogout
      return ok(null)
    }
    if (path === game + '/auth/v1/login') return result({ token: 'inner' })
    if (path === game + '/account/v1/info') return result({
      name: 'example', id: 1, webadmin: 1, ...gameRoles
    })
    if (path === elementalApi) return result(elementalConfig)
    if (path === game + '/server/v1/listeners') {
      return result({ state: 'RUNNING', revision: 'v1', active: 4, total: 4 })
    }
    if (path === game + '/server/v1/version') {
      await state.delayVersion
      if (state.outerExpiry) return send({ code: 401, msg: 'expired' })
      if (state.gameExpiry) return route.fulfill({ status: 401, json: { code: 401, message: 'expired' } })
      return result('083-test')
    }
    if (path.startsWith(game + '/')) return result(true)
    return ok([])
  })
  return { state, requests, matching: (path: string) => requests.filter(req => new URL(req.url()).pathname === path) }
}

async function login(page: Page) {
  await page.locator('.login-form input[autocomplete=username]').fill('staff')
  await page.locator('.login-form input[type=password]').fill('fixture-only')
  await page.locator('.login-form button[type=submit]').click()
  await expect(page.locator('.maple-workbench')).toBeVisible()
}

async function connect(page: Page) {
  await page.locator('a.open-game').click()
  await expect(page).toHaveURL(home)
  await page.locator('#game-admin-name').fill('gm')
  await page.locator('#game-admin-password').fill('fixture-only')
  await page.locator('.game-connect button[type=submit]').click()
}

async function worldSession(page: Page, mode: WorldCase) {
  const session = await fixture(page, mode)
  await page.goto('/login')
  await login(page)
  await connect(page)
  await expect(page.getByText('083-test', { exact: true })).toBeVisible()
  await expect(page.locator('.entries a[href="/maple/game/elemental"], a[href*="8787"], a[href*="legacy"]')).toHaveCount(0)
  return {
    link: page.locator('.entries a[href="' + elementalPath + '"]'),
    save: page.getByRole('button', { name: '保存并生效', exact: true }),
    calls: () => session.matching(elementalApi)
  }
}

for (const mode of ['open', 'game-read', 'edit'] as const) {
  test('ParentView resolves the native elemental page and checks both edit grants: ' + mode, async ({ page }) => {
    const { link, save, calls } = await worldSession(page, mode)
    await expect(link).toContainText('元素系统热配置')
    await link.click()
    await expect(page).toHaveURL(elementalPath)
    const field = page.locator('.maple-page [data-field="power_divisor"] input')
    await expect(field).toHaveValue(/^220(?:\.0+)?$/)
    await expect(page.locator('a[href*="8787"], a[href*="legacy"], .maple-page iframe')).toHaveCount(0)
    expect(calls().map(r => r.method())).toEqual(['GET'])
    if (mode !== 'edit') {
      await expect(save).toHaveCount(0)
      await expect(field).toBeDisabled()
      return
    }
    await expect(save).toBeVisible()
    await field.fill('221')
    await field.blur()
    await save.click()
    const confirmation = page.locator('.el-message-box:visible')
    await expect(confirmation).toContainText('保存全部元素参数')
    expect(calls().map(r => r.method())).toEqual(['GET'])
    await confirmation.getByRole('button', { name: '确认', exact: true }).click()
    await expect.poll(() => calls().map(r => r.method())).toEqual(['GET', 'POST'])
    const request = calls()[1]
    expect(request.headers().authorization).toBe('Bearer outer')
    expect(request.headers()['x-game-authorization']).toBe('Bearer inner')
    expect(request.postDataJSON()).toEqual({
      requestId: expect.stringMatching(/^[a-f0-9-]{36}$/), data: { ...elementalConfig, power_divisor: '221' }
    })
  })
}

for (const mode of ['game-denied', 'hidden-group', 'hidden-page'] as const) {
  test('ParentView denies the directory and deep link for ' + mode, async ({ page }) => {
    const { link, save, calls } = await worldSession(page, mode)
    await expect(link).toHaveCount(0)
    await page.goto(elementalPath)
    await expect(page.locator('.maple-page')).toContainText(
      mode === 'game-denied' ? '游戏后台账号没有该岗位权限' : '此岗位没有该游戏菜单权限')
    await expect(save).toHaveCount(0)
    await expect(page.locator('.maple-page .world-ops, .maple-page iframe, a[href*="8787"], a[href*="legacy"]')).toHaveCount(0)
    expect(calls()).toHaveLength(0)
  })
}

test('top navigation keeps full game grants and the workbench respects hidden menu ancestors', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 })
  await page.addInitScript(() => localStorage.setItem('layout-setting', JSON.stringify({ navType: 2 })))
  await fixture(page, 'edit', true)
  await page.goto('/login')
  await login(page)
  await expect(page.locator('.maple-workbench a[href="/system/menu"]')).toBeVisible()
  await expect(page.locator('.maple-workbench a[href="/system/log/operlog"]')).toHaveCount(0)
  await connect(page)
  const elemental = page.locator('.entries a[href="' + elementalPath + '"]')
  await expect(elemental).toBeVisible()
  await page.locator('#topmenu-container').getByText('系统管理', { exact: true }).click()
  await expect(page.locator('.sidebar-container').getByText('菜单管理', { exact: true })).toBeVisible()
  await expect(page).toHaveURL(home)
  await elemental.click()
  await expect(page).toHaveURL(elementalPath)
  await expect(page.getByRole('button', { name: '保存并生效', exact: true })).toBeVisible()
})

test('workbench uses the dynamic routes and narrows even a game superuser to the assigned menus', async ({ page }) => {
  const { matching } = await fixture(page)
  await page.goto('/login')
  await login(page)
  await expect(page.locator('.maple-workbench a[href="/system/menu"]')).toHaveText(/菜单管理/)
  await connect(page)
  await expect(page.getByText('083-test', { exact: true })).toBeVisible()
  await expect(page.locator('.entries a')).toHaveCount(2)
  await expect(page.locator('.entries a[href="/maple/game/inventory"]')).toBeVisible()
  await expect(page.locator('a[href*="8787"], a[href*="legacy"]')).toHaveCount(0)
  const first = matching(game + '/auth/v1/login')[0].headers()
  expect(first.authorization).toBe('Bearer outer')
  expect(first['x-game-authorization']).toBeUndefined()
  const info = matching(game + '/account/v1/info')[0].headers()
  expect(info.authorization).toBe('Bearer outer')
  expect(info['x-game-authorization']).toBe('Bearer inner')
  await page.getByText('断开游戏账号').click()
  await expect(page.locator('#game-admin-name')).toBeVisible()
  await expect.poll(() => matching(game + '/auth/v1/logout').length).toBe(1)
  expect(await page.evaluate(() => sessionStorage.getItem('bd.ruoyi.session'))).toBe('outer')
})

test('a game rejection leaves the main account available', async ({ page }) => {
  const { state } = await fixture(page)
  const version = gate()
  state.delayVersion = version.wait
  state.gameExpiry = true
  await page.goto('/login')
  await login(page)
  await connect(page)
  await expect(page.locator('.game-account')).toBeVisible()
  version.release()
  await expect(page.locator('.game-account')).toHaveCount(0)
  await expect(page.locator('#game-admin-name')).toBeVisible()
  expect(await page.evaluate(() => ['bd.ruoyi.session', 'bd.maple.session'].map(k => sessionStorage.getItem(k))))
    .toEqual(['outer', null])
})

test('player requests never carry either administrator token', async ({ page }) => {
  const { requests } = await fixture(page)
  await page.addInitScript(() => {
    sessionStorage.setItem('bd.ruoyi.session', 'outer')
    sessionStorage.setItem('bd.maple.session', 'inner')
  })
  await page.goto('/portal')
  await expect(page.getByTestId('player-login')).toBeVisible()
  await expect.poll(() => requests.length).toBeGreaterThan(0)
  for (const req of requests) {
    expect(new URL(req.url()).pathname).toMatch(/^\/api\/portal\/v1\//)
    expect(req.headers().authorization).toBeUndefined()
    expect(req.headers()['x-game-authorization']).toBeUndefined()
  }
})

test('late expiry stays on the portal and a different operator gets a fresh menu', async ({ page }) => {
  const { state, matching } = await fixture(page)
  const version = gate()
  state.delayVersion = version.wait
  state.outerExpiry = true
  await page.goto('/portal')
  await page.locator('a[href="/login"]').click()
  await login(page)
  await connect(page)
  await expect.poll(() => matching(game + '/server/v1/version').length).toBe(1)
  await page.goBack()
  await page.locator('.maple-workbench a[href="/portal"]').click()
  await expect(page.getByTestId('player-login')).toBeVisible()
  version.release()
  await expect.poll(() => page.evaluate(() => sessionStorage.getItem('bd.ruoyi.session'))).toBeNull()
  await expect(page).toHaveURL('/portal')
  state.gameAccess = false
  await page.locator('a[href="/login"]').click()
  await login(page)
  await expect(page.locator('.identity')).toContainText('Reader')
  expect(matching('/dev-api/getRouters')).toHaveLength(2)
  await expect(page.locator('a[href^="/maple/"]')).toHaveCount(0)
})

test('locked logout remains locked until revocation completes', async ({ page }) => {
  const { state, matching } = await fixture(page)
  const logout = gate()
  state.delayLogout = logout.wait
  await page.goto('/login')
  await login(page)
  await page.evaluate(() => sessionStorage.setItem('screen-lock', 'true'))
  await page.goto('/lock')
  await page.getByRole('button', { name: '退出重新登录' }).click()
  await expect.poll(() => matching('/dev-api/logout').length).toBe(1)
  await expect(page.getByRole('button', { name: '解锁' })).toBeDisabled()
  expect(await page.evaluate(() => sessionStorage.getItem('screen-lock'))).toBe('true')
  logout.release()
  await expect(page).toHaveURL('/login')
  expect(await page.evaluate(() => sessionStorage.getItem('bd.ruoyi.session'))).toBeNull()
})

for (const stop of [false, true]) {
  test('RuoYi workplace permission limits game root, stop=' + stop, async ({ page }) => {
    const session = await fixture(page, undefined, false, stop ? ['maple:workplace:stop'] : [])
    await page.goto('/login')
    await login(page)
    await connect(page)
    const control = page.getByTestId('game-listeners')
    await expect(control).toContainText(stop ? '游戏服启停' : '查看监听状态')
    await control.click()
    const panel = page.getByTestId('listener-control')
    await expect(panel).toContainText('4 / 4')
    await expect(page.getByRole('dialog').getByRole('button', { name: '停止游戏服', exact: true })).toHaveCount(stop ? 1 : 0)
    await expect(page.getByRole('dialog').getByRole('button', { name: '启动游戏服', exact: true })).toHaveCount(0)
    expect(session.matching(game + '/server/v1/listeners/stop')).toHaveLength(0)
  })
}
