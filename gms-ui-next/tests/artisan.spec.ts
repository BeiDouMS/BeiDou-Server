import { expect, test, type Page } from '@playwright/test'

const prefix = '/api/management/v1/artisan/'
const id = '0000002a0123456789abcdef01234567'
const tab = (page: Page) => page.getByRole('tab', { name: '匠人街' })

async function setup(page: Page, scope: 'quest' | 'read' | 'retry', lostResponse = false, retryable: unknown = true) {
  const grants = ['game:quest:list', 'game:quest:edit']
  if (scope !== 'quest') grants.push('game:artisan:list')
  if (scope === 'retry') grants.push('game:artisan:retry', 'game:account:list', 'game:character:query')
  const calls: string[] = []
  const writes: unknown[] = []
  const errors: string[] = []
  let settled = false
  page.on('pageerror', error => errors.push(error.message))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'artisan-e2e'))
  await page.route(url => url.pathname.startsWith('/api/'), route => {
    const req = route.request()
    const url = new URL(req.url())
    if (req.headers().authorization !== 'Bearer artisan-e2e') errors.push('missing game session')
    const path = url.pathname
    calls.push(path + url.search)
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (path === '/api/account/v1/info') return ok({
      id: 11, webadmin: 1, name: 'operator', permissions: grants,
      menus: ['/dashboard/workplace', '/game/partyQuest', '/account/list']
    })
    if (path === '/api/server/v1/online') return ok(true)
    if (path === '/api/server/v1/version') return ok('demo')
    if (path === '/api/partyQuest/v1/getChains') return ok([])
    if (path === '/api/character/v1/account/42') return ok([{ id: 123, name: '枫' }])
    if (path === prefix + 'rules') return ok({
      enabled: true, dailyLimit: 2, weeklyLimit: 10, contracts: 2, boxes: 5, reset: '04:00',
      bosses: [{ id: 'H04', name: '阿卡伊勒', chance: 12, pity: 6, family: 1 }],
      forge: [{ tier: 1, tickets: 25, leaves: 100, credit: 20 }],
      weapon: [{ step: 1, level: 45, upgrade: 4, forge: 0, seal: 0, credit: 10, energy: 40, permille: 10 }]
    })
    if (path === prefix + 'simulate') return ok({ days: 5, party: true, weeksD: [3, 4, 5, 6, 7, 8], weeksW: [1, 3, 5] })
    const record = { settlementId: id, characterId: 123, accountId: 42, boss: 'H04', createdAt: '2026-12-25T02:00:00Z',
      selectedOnEntry: true, retryable: !settled && retryable, status: settled ? 'SETTLED' : 'PENDING', result: settled ? 'PAPER' : '' }
    if (path === prefix + 'snapshot' && url.searchParams.get('characterId') === '123') return ok({
      characterId: 123, accountId: 42, name: '枫', daily: 1, weekly: 7, energy: 720, boxes: 4, contracts: 1,
      tier: 3, step: 6, target: 'H04', tickets: 48, leaves: 125, credit: 30, upgrade: 5, forge: 4, seal: 2, star: 2,
      bosses: [{ id: 'H04', name: '阿卡伊勒', miss: 2, material: 3, papers: 1, learned: true, locked: false, today: false }]
    })
    if (path === prefix + 'audit' && url.searchParams.get('characterId') === '123' && url.searchParams.get('limit') === '50') {
      return ok([record])
    }
    if (path === prefix + 'retry' && req.method() === 'POST') {
      writes.push(req.postDataJSON().data)
      settled = true
      if (lostResponse) return route.abort('failed')
      return ok({ ...record, status: 'SETTLED', result: 'PAPER' })
    }
    errors.push(req.method() + ' ' + path)
    return route.abort()
  })
  await page.goto('/#/game/partyQuest')
  await expect(page.getByRole('tab', { name: '副本链路' })).toBeVisible()
  if (scope !== 'quest') await tab(page).click()
  return { calls, writes, errors }
}

test('quest editor has no implicit workshop access', async ({ page }) => {
  const { calls, errors } = await setup(page, 'quest')
  await expect(tab(page)).toHaveCount(0)
  expect(calls.some(url => url.startsWith(prefix))).toBe(false)
  expect(errors).toEqual([])
})

test('reader can inspect a character and simulate a route without retry or account access', async ({ page }) => {
  const { calls, writes, errors } = await setup(page, 'read')
  const pagelet = page.getByTestId('artisan')
  await expect(pagelet.getByRole('radio', { name: '账号编号' })).toHaveCount(0)
  await pagelet.getByPlaceholder('角色编号').fill('123')
  await pagelet.getByRole('button', { name: '查询' }).click()
  await expect(pagelet.getByText('账号编号 42')).toBeVisible()
  await expect(pagelet.getByText('武器进阶 W06')).toBeVisible()
  await expect(pagelet.getByText('待结算', { exact: true })).toBeVisible()
  await expect(pagelet.getByRole('button', { name: '重试' })).toHaveCount(0)
  await pagelet.getByText('规则与试算', { exact: true }).click()
  await pagelet.getByText('组队', { exact: true }).click()
  await pagelet.getByRole('button', { name: '试算' }).click()
  await expect(pagelet.getByText('第 8 周')).toBeVisible()
  await expect(pagelet.getByText('12%')).toBeVisible()
  expect(calls).toContain(prefix + 'simulate?days=5&party=true')
  expect(writes).toEqual([])
  expect(errors).toEqual([])
})

test('account-wide queue blocks the first visible row without an explicit boolean approval', async ({ page }) => {
  const { writes, errors } = await setup(page, 'retry', false, false)
  const pagelet = page.getByTestId('artisan')
  await pagelet.getByPlaceholder('角色编号').fill('123')
  await pagelet.getByRole('button', { name: '查询' }).click()
  await expect(pagelet.getByText(/请先处理同账号更早/)).toBeVisible()
  await expect(pagelet.getByRole('button', { name: '重试' })).toBeDisabled()
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(writes).toEqual([])
  expect(errors).toEqual([])
})

test('a truthy non-boolean flag is not authorization to retry', async ({ page }) => {
  const { writes, errors } = await setup(page, 'retry', false, 'true')
  const pagelet = page.getByTestId('artisan')
  await pagelet.getByPlaceholder('角色编号').fill('123')
  await pagelet.getByRole('button', { name: '查询' }).click()
  await expect(pagelet.getByRole('button', { name: '重试' })).toBeDisabled()
  expect(writes).toEqual([])
  expect(errors).toEqual([])
})

for (const lostResponse of [false, true]) {
  test('retry uses original settlement, then reloads the ledger' + (lostResponse ? ' after lost response' : ''), async ({ page }) => {
    const { calls, writes, errors } = await setup(page, 'retry', lostResponse)
    const pagelet = page.getByTestId('artisan')
    await pagelet.getByText('账号编号', { exact: true }).click()
    await pagelet.getByPlaceholder('账号编号').fill('42')
    await pagelet.getByRole('button', { name: '查询' }).click()
    await pagelet.getByRole('button', { name: '枫 · 123' }).click()
    await pagelet.getByRole('button', { name: '重试' }).click()
    const dialog = page.getByRole('dialog')
    await expect(dialog.getByText(id, { exact: false })).toBeVisible()
    const confirm = dialog.getByRole('button', { name: '确认重试' })
    await expect(confirm).toBeDisabled()
    await dialog.getByPlaceholder('重试理由').fill(' 已核对 ')
    await confirm.click()
    await expect(pagelet.getByText('已结算', { exact: true })).toBeVisible()
    await expect(pagelet.getByRole('button', { name: '重试' })).toHaveCount(0)
    expect(writes).toEqual([{ settlementId: id, reason: '已核对' }])
    expect(calls.filter(url => url.startsWith(prefix + 'audit?'))).toHaveLength(2)
    expect(errors).toEqual([])
  })
}
