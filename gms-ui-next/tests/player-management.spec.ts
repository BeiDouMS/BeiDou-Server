import { expect, test, type Page } from '@playwright/test'

const path = '/account/player'
const player = { id: 87, name: 'Oak', world: 0, map: 0, job: 110, jobName: 'Fighter', level: 52, gm: 0 }
const gear = { str: 6, dex: 4, int: 2, luk: 1, hp: 15, mp: 10, patk: 32, matk: 5, pdef: 2, mdef: 3,
  acc: 1, avoid: 0, hands: 0, speed: 4, jump: 0, upgradeSlot: 7, expire: -1 }
const testProblems = new WeakMap<Page, string[]>()
async function open(page: Page, role: 'root' | 'reader' | 'denied' = 'root') {
  const issues: string[] = []
  testProblems.set(page, issues)
  page.on('pageerror', error => issues.push(error.message))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'players-test'))
  const state = {
    lists: [] as Record<string, unknown>[], templates: [] as number[], writes: [] as Record<string, unknown>[],
    read: 'ok', write: 'ok', holdWrite: undefined as Promise<void> | undefined
  }
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const req = route.request()
    const endpoint = req.method() + ' ' + new URL(req.url()).pathname.slice(4)
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (endpoint === 'POST /auth/v1/login') return ok({ token: 'players-renewed' })
    if (!['Bearer players-test', 'Bearer players-renewed'].includes(req.headers().authorization)) issues.push('Unexpected bearer')
    if (endpoint === 'DELETE /auth/v1/logout') return ok(null)
    if (endpoint === 'GET /account/v1/info') return ok({
      id: 2, name: 'agent', webadmin: 1, permissions: role === 'root' ? ['*:*:*'] : role === 'reader' ? ['game:player:list'] : [],
      menus: ['/dashboard/workplace', ...(role === 'reader' ? [path] : [])]
    })
    if (endpoint === 'GET /server/v1/online') return ok(true)
    if (endpoint === 'GET /server/v1/version') return ok('v.083')
    const body = req.postDataJSON()
    if (!body?.requestId || !body.data) issues.push('Missing request envelope')
    if (endpoint === 'POST /character/v1/online/list' && role !== 'denied') {
      state.lists.push(body.data)
      if (state.read === 'error') return route.fulfill({ json: { code: 403 } })
      if (state.read === 'bad') return ok({ totalRow: 1, records: [{ ...player, id: 0 }] })
      if (state.read === 'empty') return ok({ totalRow: 0, records: [] })
      const next = body.data.pageNo === 2
      return ok({ totalRow: 21, records: [next ? { ...player, id: 88, name: 'Oak II' } : player] })
    }
    if (role === 'root' && endpoint === 'POST /common/v1/getEquipmentInfoByItemId') {
      state.templates.push(body.data.id)
      if (body.data.id === 1000001) return route.fulfill({ json: { code: 40002, message: 'invalid item' } })
      return ok(gear)
    }
    if (role === 'root' && endpoint === 'POST /give/v1/resource') {
      state.writes.push(body.data)
      const response = state.write
      if (state.holdWrite) await state.holdWrite
      if (response === 'network') return route.abort('timedout')
      if (response === 'denied') return route.fulfill({ json: { code: 403 } })
      return ok(null)
    }
    issues.push(endpoint)
    return route.abort()
  })
  await page.goto('/#' + path)
  if (role !== 'denied') await expect(page.getByTestId('players').getByText('Oak', { exact: true })).toBeVisible()
  return state
}
test.afterEach(({ page }) => { expect(testProblems.get(page)).toEqual([]) })
const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true })
const dialog = (page: Page) => page.getByRole('dialog')
const review = (page: Page) => page.getByTestId('grant-review')
const confirm = (page: Page) => page.getByTestId('grant-confirm')
async function kind(page: Page, name: string) {
  await dialog(page).locator('.el-select__wrapper').click()
  await page.getByRole('option', { name, exact: true }).click()
}

test('online players need a menu and list permission', async ({ page }) => {
  const state = await open(page, 'denied')
  await expect(page).toHaveURL(/dashboard\/workplace$/)
  await expect(page.getByTestId('players')).toHaveCount(0)
  expect(state.lists).toEqual([])
})

test('read-only list searches World 0, pages on applied filters, resets and fits a narrow English screen', async ({ page }) => {
  const state = await open(page, 'reader')
  await expect(page.getByTestId('grant-87')).toHaveCount(0)
  await expect(page.getByTestId('grant-all')).toHaveCount(0)
  await page.locator('#player-id').fill('0')
  await button(page, '查询').click()
  await expect(page.getByText(/角色 ID 须为/)).toBeVisible()
  expect(state.lists).toHaveLength(1)
  await page.locator('#player-id').clear()
  await page.locator('#player-name').fill(' Oak ')
  await page.locator('#player-map').fill('0')
  await page.locator('#player-map').press('Enter')
  await expect.poll(() => state.lists.length).toBe(2)
  await page.locator('#player-name').fill('pending')
  await page.locator('.players .btn-next').click()
  await expect(page.getByText('Oak II')).toBeVisible()
  expect(state.lists.at(-1)).toEqual({ pageNo: 2, pageSize: 20, world: 0, name: 'Oak', map: 0 })
  await button(page, '重置').click()
  await expect(page.getByText('Oak', { exact: true })).toBeVisible()
  expect(state.lists.at(-1)).toEqual({ pageNo: 1, pageSize: 20, world: 0 })
  await button(page, '切换语言').click()
  await page.setViewportSize({ width: 390, height: 844 })
  await expect(page.getByRole('heading', { name: /Online characters/ })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  expect(state.writes).toEqual([])
})

test('a failed read or a malformed player never becomes the global grant sentinel', async ({ page }) => {
  const state = await open(page)
  state.read = 'error'
  await button(page, '刷新').click()
  await expect(button(page, '重试')).toBeVisible()
  state.read = 'bad'
  await button(page, '重试').click()
  await expect.poll(() => state.lists.length).toBe(3)
  await expect(button(page, '重试')).toBeVisible()
  await expect(page.getByTestId('grant-0')).toHaveCount(0)
  await expect(page.getByTestId('grant-all')).toBeDisabled()
  state.read = 'empty'
  await button(page, '重试').click()
  await expect(page.getByText('没有匹配的在线角色')).toBeVisible()
  expect(state.writes).toEqual([])
})

test('grants require a fresh review, preserve exact recipient and send only one write', async ({ page }) => {
  const state = await open(page)
  await page.getByTestId('grant-87').click()
  await page.locator('#grant-value').fill('2147483648')
  await expect(review(page)).toBeDisabled()
  await page.locator('#grant-value').fill('-20')
  await review(page).click()
  await expect(confirm(page)).toBeDisabled()
  await button(page, '返回修改').click()
  await kind(page, '经验倍率')
  await expect(page.locator('#grant-value')).toHaveValue('')
  await page.locator('#grant-value').fill('0')
  await expect(review(page)).toBeDisabled()
  await page.locator('#grant-value').fill('1.5')
  await review(page).click()
  await expect(dialog(page)).toContainText('Oak')
  await expect(page.getByTestId('grant-summary')).toContainText('1.5')
  expect(state.writes).toEqual([])
  await confirm(page).evaluate(node => {
    if (!(node instanceof HTMLButtonElement)) throw new Error('Expected a button')
    node.click()
    node.click()
  })
  await expect(page.getByTestId('grant-status')).toContainText('请在游戏内核对')
  expect(state.writes).toEqual([{ worldId: 0, playerId: 87, player: 'Oak', type: 7, rate: 1.5 }])
})

test('bulk grants exclude pets and player-only kinds and require explicit scope confirmation', async ({ page }) => {
  const state = await open(page)
  await page.getByTestId('grant-all').click()
  await expect(dialog(page)).toContainText('所有大区当前在线')
  await dialog(page).locator('.el-select__wrapper').click()
  await expect(page.getByRole('option')).toHaveCount(7)
  await page.getByRole('option', { name: '道具', exact: true }).click()
  await page.locator('#grant-item').fill('5000001')
  await expect(dialog(page)).toContainText('全服发放不支持宠物')
  await expect(review(page)).toBeDisabled()
  await page.locator('#grant-item').fill('2000000')
  await page.locator('#grant-value').fill('32768')
  await expect(review(page)).toBeDisabled()
  await page.locator('#grant-value').fill('5')
  await review(page).click()
  await expect(confirm(page)).toBeDisabled()
  await dialog(page).getByText('我已核对操作范围和数值').click()
  await confirm(page).click()
  // The pending banner already includes the recipient, before Playwright intercepts the POST.
  await expect(page.getByTestId('grant-status')).toContainText('服务端已处理请求')
  await expect(page.getByTestId('grant-status')).toContainText('所有大区')
  expect(state.writes).toEqual([{ type: 5, playerId: 0, id: 2000000, quantity: 5 }])
})

test('gear uses only the current template, preserves zero stats and posts Jackson field aliases', async ({ page }) => {
  const state = await open(page)
  await page.getByTestId('grant-87').click()
  await kind(page, '自定义装备')
  const item = page.locator('#grant-item')
  await item.fill('1000001')
  await item.press('Tab')
  await expect(dialog(page)).toContainText('未能读取装备模板')
  await expect(review(page)).toBeDisabled()
  await item.fill('1000002')
  await item.press('Tab')
  await expect(page.locator('#grant-pAtk')).toHaveValue('32')
  await item.fill('1000003')
  await expect(page.locator('#grant-pAtk')).toHaveCount(0)
  await item.press('Tab')
  await page.locator('#grant-pAtk').fill('32768')
  await expect(review(page)).toBeDisabled()
  await page.locator('#grant-pAtk').fill('0')
  await review(page).click()
  await confirm(page).click()
  await expect(page.getByTestId('grant-status')).toContainText('服务端已处理请求')
  await expect(page.getByTestId('grant-status')).toContainText('1000003')
  expect(state.templates).toEqual([1000001, 1000002, 1000003])
  const { patk, matk, pdef, mdef, ...rest } = gear
  expect(state.writes).toEqual([{ playerId: 87, worldId: 0, player: 'Oak', type: 6, id: 1000003, ...rest,
    pAtk: 0, mAtk: matk, pDef: pdef, mDef: mdef }])
})

test('cancel and uncertain results do not issue another request', async ({ page }) => {
  const state = await open(page)
  await page.getByTestId('grant-87').click()
  await kind(page, 'GM 等级')
  await page.locator('#grant-value').fill('128')
  await expect(review(page)).toBeDisabled()
  await page.locator('#grant-value').fill('0')
  await review(page).click()
  await expect(confirm(page)).toBeDisabled()
  await button(page, '取消').click()
  await expect(dialog(page)).toHaveCount(0)
  expect(state.writes).toEqual([])
  await page.getByTestId('grant-87').click()
  await page.locator('#grant-value').fill('10')
  await review(page).click()
  state.write = 'network'
  await confirm(page).click()
  await expect(page.getByTestId('grant-status')).toContainText('勿直接重复提交')
  await expect(page.getByTestId('grant-all')).toBeDisabled()
  await expect(page.getByTestId('grant-87')).toBeDisabled()
  await button(page, '已核查结果').click()
  await expect(page.getByTestId('grant-87')).toBeEnabled()
  expect(state.writes).toHaveLength(1)
})

async function leavePlayers(page: Page) {
  // Simulate browser navigation while the modal blocks pointer interaction with the tabs.
  await page.evaluate(() => { location.hash = '/dashboard/workplace' })
  await expect(page.locator('.entries a[href="#/account/player"]')).toBeVisible()
  await expect(dialog(page)).toHaveCount(0)
  await button(page, '关闭标签 玩家管理').click()
}
async function returnToPlayers(page: Page) {
  await page.locator('.entries a[href="#/account/player"]').click()
  await expect(page.getByTestId('grant-87')).toBeVisible()
}
async function grantPoints(page: Page, value: string) {
  await page.getByTestId('grant-87').click()
  await page.locator('#grant-value').fill(value)
  await review(page).click()
  await confirm(page).click()
}

test('closing the player tab destroys its draft but preserves a pending or unconfirmed grant', async ({ page }) => {
  const state = await open(page)
  await page.getByTestId('grant-87').click()
  await page.locator('#grant-value').fill('55')
  await leavePlayers(page)
  await returnToPlayers(page)
  await expect(dialog(page)).toHaveCount(0)
  await page.getByTestId('grant-87').click()
  await expect(page.locator('#grant-value')).toHaveValue('')
  await page.locator('#grant-value').fill('30')
  await review(page).click()
  let release!: () => void
  state.holdWrite = new Promise<void>(resolve => { release = resolve })
  state.write = 'network'
  try {
    await confirm(page).click()
    await expect.poll(() => state.writes.length).toBe(1)
    await leavePlayers(page)
    await returnToPlayers(page)
    await expect(page.getByTestId('grant-status')).toContainText('正在提交')
    await expect(page.getByTestId('grant-87')).toBeDisabled()
    await expect(page.getByTestId('grant-all')).toBeDisabled()
  } finally { release() }
  await expect(button(page, '已核查结果')).toBeVisible()
  await leavePlayers(page)
  await returnToPlayers(page)
  await expect(page.getByTestId('grant-status')).toContainText('勿直接重复提交')
  await expect(page.getByTestId('grant-87')).toBeDisabled()
  await expect(page.getByTestId('grant-all')).toBeDisabled()
  await button(page, '已核查结果').click()
  await expect(page.getByTestId('grant-87')).toBeEnabled()
  expect(state.writes).toHaveLength(1)
})

test('a delayed grant from a previous login cannot replace the new session receipt', async ({ page }) => {
  const state = await open(page)
  let release!: () => void
  state.holdWrite = new Promise<void>(resolve => { release = resolve })
  try {
    await grantPoints(page, '333')
    await expect.poll(() => state.writes.length).toBe(1)
    await leavePlayers(page)
    await button(page, 'agent').hover()
    await page.getByText('退出登录', { exact: true }).click()
    await page.locator('#username').fill('agent')
    await page.locator('#password').fill('mock-player-pass')
    await button(page, '登录').click()
    await returnToPlayers(page)
    await expect(page.getByTestId('grant-status')).toHaveCount(0)
    state.holdWrite = undefined
    state.write = 'denied'
    await grantPoints(page, '444')
    await expect(page.getByTestId('grant-status')).toContainText('444')
    await expect(button(page, '已核查结果')).toBeVisible()
    const old = page.waitForResponse('**/api/give/v1/resource')
    release()
    await (await old).finished()
    await leavePlayers(page)
    await returnToPlayers(page)
    await expect(page.getByTestId('grant-status')).toContainText('444')
    await expect(page.getByTestId('grant-status')).not.toContainText('333')
    await expect(page.getByTestId('grant-all')).toBeDisabled()
    expect(state.writes).toHaveLength(2)
  } finally { release() }
})
