import { expect, test, type Page } from '@playwright/test'

const base = '/api/management/v1/accounts/'
const path = '/account/list'
const original = {
  id: 21, name: 'sample02', nick: 'Nick', gender: 10, language: 3, mute: 0, characterslots: 3,
  webadmin: 0, loggedin: 0, banned: false, version: 'a'.repeat(64), online: false, canReset: false,
  unused: true, minimumSlots: 1
}
const problems = new WeakMap<Page, string[]>()
const id = (page: Page, key: string) => page.getByTestId(key)
const modal = (page: Page) => page.getByRole('dialog')

async function setup(page: Page, permissions = ['*:*:*']) {
  const issues: string[] = []
  problems.set(page, issues)
  const state = {
    row: { ...original }, conflict: false, lost: false, reads: 0,
    writes: [] as { action: string, data: Record<string, unknown> }[]
  }
  const root = permissions.includes('*:*:*')
  page.on('pageerror', error => issues.push(error.message))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'account-fixture'))
  await page.route(url => url.pathname.startsWith('/api/'), route => {
    const request = route.request()
    const endpoint = new URL(request.url()).pathname
    const reply = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (request.headers().authorization !== 'Bearer account-fixture') issues.push('Unexpected game session')
    if (endpoint === '/api/account/v1/info') return reply({
      id: 1, name: 'operator', webadmin: 1, permissions, menus: ['/dashboard/workplace', path]
    })
    if (endpoint === '/api/server/v1/version') return reply('083')
    if (endpoint === '/api/server/v1/online') return reply(true)
    if (endpoint === '/api/account/v1' && request.method() === 'GET') return reply({
      totalRow: 3, records: [state.row, { ...original, id: 1, name: 'operator' },
        { ...original, id: 4, name: 'moderator', webadmin: 1 }]
    })
    if (endpoint === base + '21' && request.method() === 'GET') {
      state.reads++
      return reply({ ...state.row, sensitive: root, birthday: root ? '2000-01-01' : null, email: root ? '' : null })
    }
    if (endpoint.startsWith(base) && request.method() === 'POST') {
      const action = endpoint.slice(base.length)
      const { requestId, data } = request.postDataJSON()
      if (!root && !permissions.includes('game:account:' + action)) issues.push('Unassigned action ' + action)
      if (!/^[0-9a-f-]{36}$/.test(requestId) || data?.id !== 21 || data.name !== original.name ||
          data.version !== state.row.version) issues.push('Wrong target or version')
      state.writes.push({ action, data })
      if (state.lost) return route.abort()
      if (state.conflict) return route.fulfill({ json: { code: 40000, message: 'Conflict' } })
      if (action === 'ban' || action === 'unban') state.row.banned = action === 'ban'
      if (action === 'reset') state.row.loggedin = 0
      return reply(true)
    }
    issues.push(request.method() + ' ' + endpoint)
    return route.abort()
  })
  await Promise.all([
    page.waitForResponse(response => new URL(response.url()).pathname === '/api/account/v1', { timeout: 30000 }),
    page.goto('/#' + path, { waitUntil: 'domcontentloaded' })
  ])
  await expect(page.getByText('sample02', { exact: true })).toBeVisible()
  await expect(id(page, 'manage-1')).toHaveCount(0)
  await expect(id(page, 'manage-4')).toHaveCount(0)
  return state
}

async function open(page: Page, action: string) {
  await id(page, 'manage-21').click()
  await id(page, 'account-' + action).click()
  await expect(modal(page)).toBeVisible()
}

async function cancel(page: Page) {
  await modal(page).getByRole('button', { name: '取消', exact: true }).click()
  await expect(modal(page)).toHaveCount(0)
}

async function confirm(page: Page) {
  await id(page, 'maintain-review').click()
  await expect(modal(page)).toContainText('sample02')
  await id(page, 'maintain-submit').click()
}

test.afterEach(({ page }) => { expect(problems.get(page)).toEqual([]) })

test('list and delegated editing protect identity, credentials and balances', async ({ page }) => {
  const state = await setup(page, ['game:account:list', 'game:account:edit'])
  await expect(page.getByText('新增账号', { exact: true })).toHaveCount(0)
  await expect(page.getByText('详情', { exact: true })).toHaveCount(0)
  await id(page, 'manage-21').click()
  for (const key of ['reset', 'ban', 'remove']) await expect(id(page, 'account-' + key)).toHaveCount(0)
  await id(page, 'account-edit').click()
  await expect(id(page, 'edit-nick')).toBeVisible()
  await expect(id(page, 'edit-newPwd')).toHaveCount(0)
  await id(page, 'edit-nick').fill('New')
  await id(page, 'maintain-review').click()
  expect(state.writes).toEqual([])
  await id(page, 'maintain-submit').click()
  await expect(modal(page)).toHaveCount(0)
  expect(state.writes[0].data.profile).toEqual({ nick: 'New', gender: 10, language: 3, mute: 0, characterslots: 3 })
})

test('owner validates credentials and never shows them in confirmation', async ({ page }) => {
  const state = await setup(page)
  await open(page, 'edit')
  await id(page, 'edit-newPwd').fill('fixture-secret')
  await id(page, 'maintain-review').click()
  await expect(modal(page)).toContainText('两次输入的密码不一致')
  await id(page, 'edit-repeat').fill('fixture-secret')
  await id(page, 'edit-pin').fill('0123')
  await id(page, 'maintain-review').click()
  await expect(modal(page)).not.toContainText('fixture-secret')
  await expect(modal(page)).not.toContainText('0123')
  await id(page, 'maintain-submit').click()
  await expect(modal(page)).toHaveCount(0)
  expect(state.writes[0].data.profile).toEqual({ nick: 'Nick', gender: 10, language: 3, mute: 0,
    characterslots: 3, newPwd: 'fixture-secret', pin: '0123' })
})

test('ban needs a reason, unban is separate, active connections cannot be reset', async ({ page }) => {
  const state = await setup(page)
  await open(page, 'ban')
  await id(page, 'maintain-review').click()
  await expect(modal(page)).toContainText('请填写封禁原因')
  await id(page, 'ban-reason').fill('reviewed')
  await confirm(page)
  await expect(modal(page)).toHaveCount(0)
  await expect(page.getByText('已封禁', { exact: true })).toBeVisible()
  await open(page, 'unban')
  await confirm(page)
  await expect(modal(page)).toHaveCount(0)
  state.row.online = true
  state.row.loggedin = 2
  await open(page, 'reset')
  await expect(modal(page)).toContainText('没有活跃连接')
  await expect(id(page, 'maintain-review')).toHaveCount(0)
  await cancel(page)
  state.row.online = false
  state.row.canReset = true
  await open(page, 'reset')
  await confirm(page)
  await expect(modal(page)).toHaveCount(0)
  expect(state.writes.map(call => call.action)).toEqual(['ban', 'unban', 'reset'])
  expect(state.writes[0].data.reason).toEqual('reviewed')
})

test('unused account removal requires exact name and a fresh snapshot after a failed attempt', async ({ page }) => {
  const state = await setup(page)
  state.row.unused = false
  await open(page, 'remove')
  await expect(modal(page)).toContainText('不允许删除')
  await cancel(page)
  state.row.unused = true
  await open(page, 'remove')
  await id(page, 'remove-name').fill('SAMPLE02')
  await id(page, 'maintain-review').click()
  await expect(modal(page)).toContainText('账号名不一致')
  await id(page, 'remove-name').fill('sample02')
  await id(page, 'maintain-review').click()
  await cancel(page)
  expect(state.writes).toEqual([])
  for (const failure of ['conflict', 'lost'] as const) {
    state[failure] = true
    await open(page, 'remove')
    await id(page, 'remove-name').fill('sample02')
    await confirm(page)
    await expect(modal(page)).toContainText('操作未确认成功')
    await expect(id(page, 'maintain-submit')).toHaveCount(0)
    await cancel(page)
    state[failure] = false
    state.row.version = (failure === 'conflict' ? 'b' : 'c').repeat(64)
  }
  await open(page, 'remove')
  await id(page, 'remove-name').fill('sample02')
  await confirm(page)
  await expect(modal(page)).toHaveCount(0)
  expect(state.reads).toBe(5)
  expect(state.writes).toHaveLength(3)
  expect(state.writes[2].data.confirmation).toBe('sample02')
})
