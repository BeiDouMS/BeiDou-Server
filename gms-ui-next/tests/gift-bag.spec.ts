import { expect, test, type Page } from '@playwright/test'
import type { GiftBag } from '../src/api/giftBag'

const path = '/game/giftBag'
const root = '/management/v1/giftbags/'
const original = '{ "nx": 2, "items": [{"id":2000000,"qty":1,"period":60}] }'
const sample: GiftBag = {
  id: 23, name: 'Snow', rewardJson: original, remark: 'Winter', enabled: 1,
  exchangeMode: 2, exchangeStart: '2026-12-01 12:00:07', exchangeEnd: '2026-12-25 14:30:00',
  sponsorPrice: 5, batches: 0, products: 0, published: 0, revision: 'snapshot-1'
}
const problems = new WeakMap<Page, string[]>()
const dialog = (page: Page) => page.getByRole('dialog')
const confirm = (page: Page) => page.getByTestId('bag-confirm')
const prepare = (page: Page) => page.getByTestId('bag-prepare')
const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true })

async function open(page: Page, permissions = ['*:*:*'], overrides: Partial<GiftBag> = {}) {
  const state = {
    lists: [] as Record<string, string>[], writes: [] as { action: string; payload: Record<string, unknown> }[],
    readFails: false, write: 'ok', hold: undefined as Promise<void> | undefined,
    bag: { ...sample, ...overrides }, deleted: false
  }
  const issues: string[] = []
  problems.set(page, issues)
  page.on('pageerror', e => issues.push(e.message))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'bags-test'))
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const req = route.request()
    const url = new URL(req.url())
    const endpoint = url.pathname.slice(4)
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (req.headers().authorization !== 'Bearer bags-test') issues.push('Incorrect bearer')
    if (endpoint === '/account/v1/info') return ok({
      id: 2, webadmin: 1, name: 'agent', permissions,
      menus: ['/dashboard/workplace', ...(permissions.includes('game:gift:list') ? [path] : [])]
    })
    if (endpoint === '/server/v1/online') return ok(true)
    if (endpoint === '/server/v1/version') return ok('v.083')
    if (req.method() === 'GET' && endpoint === root + 'list') {
      state.lists.push(Object.fromEntries(url.searchParams))
      if (state.readFails) return route.fulfill({ json: { code: 403 } })
      const row = url.searchParams.get('page') === '2' ? { ...state.bag, id: 24, name: 'Snow II' } : state.bag
      return ok(state.deleted ? { records: [], totalRow: 0 } : { records: [row], totalRow: 21 })
    }
    if (req.method() === 'POST' && endpoint.startsWith(root)) {
      const action = endpoint.slice(root.length)
      const { requestId, data } = req.postDataJSON()
      const permission = 'game:gift:' + (action === 'create' ? 'add' : action)
      if (!permissions.includes('*:*:*') && !permissions.includes(permission)) issues.push('Permission ' + action)
      if (!/^[0-9a-f-]{36}$/.test(requestId) || !data) issues.push('Invalid envelope')
      if (!['create', 'edit', 'toggle', 'remove'].includes(action)) issues.push(action)
      state.writes.push({ action, payload: data })
      if (state.hold) await state.hold
      if (state.write === 'lost') return route.abort()
      if (state.write === 'conflict') return route.fulfill({ json: { code: 40002, message: 'Changed' } })
      if (action === 'create') return ok(99)
      if (data.id !== 23 || data.revision !== state.bag.revision) issues.push('Incorrect target or revision')
      if (action === 'remove') state.deleted = true
      else state.bag = { ...state.bag, ...data, revision: 'snapshot-' + (state.writes.length + 1) }
      return ok(23)
    }
    issues.push(req.method() + ' ' + endpoint)
    return route.abort()
  })
  // Vite can still be loading the lazy route when DOMContentLoaded fires on a cold browser.
  const first = permissions.length ? '/api' + root + 'list' : '/api/account/v1/info'
  const [response] = await Promise.all([
    page.waitForResponse(r => new URL(r.url()).pathname === first && r.request().method() === 'GET',
      { timeout: 22000 }),
    page.goto('/#' + path, { waitUntil: 'domcontentloaded' })
  ])
  expect(response.ok()).toBe(true)
  if (permissions.length) await expect(page.getByTestId('bag-view-23')).toBeVisible({ timeout: 10000 })
  return state
}
test.afterEach(async ({ page }) => { expect(problems.get(page)).toEqual([]) })

test('gift bags require the assigned menu and list permission', async ({ page }) => {
  const state = await open(page, [])
  await expect(page).toHaveURL(/dashboard\/workplace$/)
  await expect(page.getByTestId('bags')).toHaveCount(0)
  expect(state.lists).toEqual([])
})

test('read-only search, paging, reset and English narrow-screen details', async ({ page }) => {
  const state = await open(page, ['game:gift:list'])
  for (const id of ['create', 'edit-23', 'remove-23', 'toggle-23']) {
    await expect(page.getByTestId('bag-' + id)).toHaveCount(0)
  }
  await page.locator('#bag-search').fill(' Snow ')
  await page.locator('#bag-search').press('Enter')
  await expect.poll(() => state.lists.length).toBe(2)
  await page.locator('#bag-search').fill('unapplied')
  await page.locator('.bags .btn-next').click()
  await expect(page.getByTestId('bag-view-24')).toBeVisible()
  expect(state.lists.at(-1)).toEqual({ page: '2', size: '20', search: 'Snow' })
  await button(page, '重置').click()
  await expect(page.getByTestId('bag-view-23')).toBeVisible()
  expect(state.lists.at(-1)?.search).toBe('')
  await button(page, '切换语言').click()
  await page.setViewportSize({ width: 360, height: 760 })
  await page.getByTestId('bag-view-23').click()
  await expect(dialog(page)).toContainText('Gift bag details')
  await expect(page.locator('#bag-item-0-id')).toHaveAttribute('readonly', '')
  await expect(page.locator('#bag-item-0-period')).toHaveValue('60')
  await expect(confirm(page)).toHaveCount(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await button(page, 'Close').last().click()
  expect(state.writes).toHaveLength(0)
})

test('add-only role reviews item seconds and exact dates before a single create', async ({ page }) => {
  const state = await open(page, ['game:gift:list', 'game:gift:add'])
  await expect(page.getByTestId('bag-toggle-23')).toHaveCount(0)
  await page.getByTestId('bag-create').click()
  await page.locator('#bag-name').fill(' Maple ')
  await expect(prepare(page)).toBeDisabled()
  await page.locator('#bag-nx').fill('50')
  await page.locator('#bag-price').fill('-1')
  await expect(prepare(page)).toBeDisabled()
  await page.locator('#bag-price').fill('40')
  await page.getByTestId('bag-limited').click()
  await page.locator('#bag-start').fill('2027-01-01T10:01:02')
  await page.locator('#bag-end').fill('2027-01-01T10:01')
  await expect(prepare(page)).toBeDisabled()
  await page.locator('#bag-end').fill('2027-01-02T11:00')
  await page.getByTestId('bag-add-item').click()
  await page.locator('#bag-item-0-id').fill('1000000')
  await page.locator('#bag-item-0-qty').fill('2')
  await expect(prepare(page)).toBeDisabled()
  await page.locator('#bag-item-0-id').fill('2000000')
  await page.locator('#bag-item-0-period').fill('3600')
  await prepare(page).click()
  await expect(page.getByTestId('bag-review')).toContainText('3600 秒')
  expect(state.writes).toHaveLength(0)
  let release!: () => void
  state.hold = new Promise<void>(resolve => { release = resolve })
  try {
    await confirm(page).click()
    await expect(confirm(page)).toBeDisabled()
    await expect.poll(() => state.writes.length).toBe(1)
  } finally { release() }
  await expect(dialog(page)).toHaveCount(0)
  expect(state.writes).toEqual([{ action: 'create', payload: {
    name: 'Maple', remark: '', sponsorPrice: 40, exchangeMode: 2,
    exchangeStart: '2027-01-01 10:01:02', exchangeEnd: '2027-01-02 11:00:00',
    rewardJson: JSON.stringify({ nx: 50, maple: 0, meso: 0, items: [{ id: 2000000, qty: 2, period: 3600 }] })
  } }])
})

test('raw JSON cannot silently erase items and permanent mode clears both dates', async ({ page }) => {
  const state = await open(page, ['game:gift:list', 'game:gift:edit'])
  await page.getByTestId('bag-edit-23').click()
  await page.getByTestId('bag-json-mode').click()
  await expect(page.locator('#bag-json')).toHaveValue(original)
  for (const invalid of ['{', '{"nx":1,"nx":2}', '{"nx":2.5}', '{"other":1}', '{"items":[{"id":5000000}]}']) {
    await page.locator('#bag-json').fill(invalid)
    await expect(prepare(page)).toBeDisabled()
    await expect(page.getByTestId('bag-json-mode')).toBeDisabled()
  }
  const json = '{"maple":3,"items":[{"id":2000000,"qty":8}]}'
  await page.locator('#bag-json').fill(json)
  await page.getByTestId('bag-json-mode').click()
  await expect(page.locator('#bag-item-0-qty')).toHaveValue('8')
  await dialog(page).getByText('永久', { exact: true }).click()
  await prepare(page).click()
  await button(page, '返回修改').click()
  expect(state.writes).toHaveLength(0)
  await prepare(page).click()
  await confirm(page).click()
  await expect(dialog(page)).toHaveCount(0)
  expect(state.writes).toEqual([{ action: 'edit', payload: {
    id: 23, revision: 'snapshot-1', name: 'Snow', remark: 'Winter', sponsorPrice: 5,
    rewardJson: json, exchangeMode: 1, exchangeStart: null, exchangeEnd: null
  } }])
})

test('references block unsafe actions but retain the original reward bytes when notes change', async ({ page }) => {
  const state = await open(page, ['*:*:*'], { batches: 1, products: 1, published: 1 })
  await expect(page.getByTestId('bag-remove-23')).toBeDisabled()
  await expect(page.getByTestId('bag-toggle-23')).toBeDisabled()
  await page.getByTestId('bag-edit-23').click()
  await expect(page.locator('#bag-nx')).toHaveAttribute('readonly', '')
  await page.locator('#bag-remark').fill('Updated')
  await prepare(page).click()
  await confirm(page).click()
  await expect(dialog(page)).toHaveCount(0)
  expect(state.writes[0].payload).toMatchObject({
    rewardJson: original, remark: 'Updated', exchangeStart: sample.exchangeStart, exchangeEnd: sample.exchangeEnd
  })
})

test('toggle and delete each require confirmation and the latest revision', async ({ page }) => {
  const state = await open(page)
  await page.getByTestId('bag-remove-23').click()
  await button(page, '取消').click()
  expect(state.writes).toHaveLength(0)
  await page.getByTestId('bag-toggle-23').click()
  await confirm(page).click()
  await expect(page.getByTestId('bag-toggle-23')).toHaveText('启用')
  await page.getByTestId('bag-remove-23').click()
  await confirm(page).click()
  await expect(page.getByText('没有符合条件的礼包')).toBeVisible()
  expect(state.writes).toEqual([
    { action: 'toggle', payload: { id: 23, revision: 'snapshot-1', enabled: 0 } },
    { action: 'remove', payload: { id: 23, revision: 'snapshot-2' } }
  ])
})

for (const failure of ['conflict', 'lost']) {
  test('failed writes refresh without repeating the submission: ' + failure, async ({ page }) => {
    const state = await open(page)
    state.write = failure
    state.readFails = true
    await page.getByTestId('bag-toggle-23').click()
    await confirm(page).click()
    await expect(page.getByText(/未确认操作结果/)).toBeVisible()
    await expect(page.getByText('礼包列表读取失败。')).toBeVisible()
    await expect(page.getByTestId('bag-create')).toBeDisabled()
    state.readFails = false
    await button(page, '重试').click()
    await expect(page.getByTestId('bag-toggle-23')).toHaveText('停用')
    expect(state.writes).toHaveLength(1)
  })
}
