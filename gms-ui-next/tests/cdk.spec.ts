import { expect, test, type Page } from '@playwright/test'

const base = '/management/v1/cdk/'
const routePath = '/game/cdk'
const key = '2132435465768798AABC'
const revision = 'ab12'.repeat(16)
const batch = { id: '7', batchName: 'Oak', rechargeAmount: 20, giftBagId: '0', totalCount: 2, usedCount: 0,
  maxExchange: 3, exchangeStart: null, exchangeEnd: null, enabled: 1, remark: 'Fixture', createBy: 'admin',
  createTime: '2026-12-25 13:00:00' }
const records = [batch, { ...batch, id: '8', batchName: 'Pine', usedCount: 1 }]
const all = ['list', 'add', 'codes', 'export', 'remove']
const errors = new WeakMap<Page, string[]>()
const btn = (page: Page, name: string) => page.getByRole('button', { name, exact: true })
const dialog = (page: Page) => page.getByRole('dialog')
const action = (page: Page) => page.getByTestId('cdk-action')

async function open(page: Page, grants = all) {
  const issues: string[] = []
  errors.set(page, issues)
  page.on('pageerror', error => issues.push(error.message))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'cdk-test'))
  const state = {
    calls: [] as string[], requests: [] as { requestId: string; data: Record<string, unknown> }[],
    removed: [] as unknown[], query: '', failed: '', hold: undefined as Promise<void> | undefined
  }
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const request = route.request()
    const endpoint = new URL(request.url()).pathname.slice(4)
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (request.headers().authorization !== 'Bearer cdk-test') issues.push('Unexpected admin')
    if (endpoint === '/account/v1/info') return ok({
      id: 1, name: 'issuer', webadmin: 1, permissions: grants.map(op => 'game:cdk:' + op),
      menus: ['/dashboard/workplace', ...(grants.includes('list') ? [routePath] : [])]
    })
    if (endpoint === '/server/v1/online') return ok(true)
    if (endpoint === '/server/v1/version') return ok('v.083')
    if (!endpoint.startsWith(base) || request.method() !== 'POST') {
      issues.push(endpoint)
      return route.abort()
    }
    const op = endpoint.slice(base.length)
    const permission = op === 'create' || op === 'bags' ? 'add' : op
    if (!grants.includes(permission) || (op === 'export' && !grants.includes('codes'))) issues.push('Unauthorized ' + op)
    state.calls.push(op)
    const body = request.postDataJSON()
    if (!/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(body?.requestId) || !body?.data) {
      issues.push('Invalid envelope')
    }
    const data = body.data
    if (op === 'create') state.requests.push(body)
    if (op === 'remove') state.removed.push(data)
    if (state.failed === op) return route.abort('timedout')
    if (op === 'list') {
      state.query = data.query
      if (!data.pageNo || data.pageSize !== 20) issues.push('Invalid pagination')
      const rows = records.filter(row => row.batchName.includes(data.query) && !state.removed.some(record =>
        (record as { id: string }).id === row.id))
      return ok({ rows, total: rows.length })
    }
    if (op === 'bags') return ok([{ id: '20', name: 'Spring', revision, exchangeMode: 2,
      exchangeStart: '2099-01-01 00:00:00', exchangeEnd: '2099-02-01 00:00:00' }])
    if (op === 'create') return ok({ id: '19' })
    if (op === 'remove') return ok(true)
    if (op === 'codes' || op === 'export') {
      if (op === 'codes' && (data.pageNo !== 1 || data.pageSize !== 20)) issues.push('Missing code pagination')
      if (op === 'export' && Object.keys(data).length !== 1) issues.push('Invalid export scope')
      if (data.id !== '7') issues.push('Wrong batch')
      if (state.hold) await state.hold
      return ok({ total: 2, rows: [key, '0123456789ABCDEF0001'].map((code, i) => ({
        id: String(i + 1), code, exchangeCount: 0, maxExchange: 3, status: 0
      })) })
    }
    issues.push(op)
    return route.abort()
  })
  await page.goto('/#' + routePath)
  if (grants.includes('list')) await expect(page.getByTestId('cdk').getByText('Oak', { exact: true })).toBeVisible()
  return state
}
test.afterEach(({ page }) => { expect(errors.get(page)).toEqual([]) })

test('no menu grants no batch or gift access', async ({ page }) => {
  const state = await open(page, [])
  await expect(page).toHaveURL(/dashboard\/workplace$/, { timeout: 15000 })
  await expect(page.getByTestId('cdk')).toHaveCount(0)
  expect(state.calls).toEqual([])
})

test('listing is metadata only and export alone does not reveal any codes', async ({ page }) => {
  const state = await open(page, ['list', 'export'])
  for (const selector of ['view-7', 'export-7', 'remove-7', 'cdk-add']) {
    await expect(page.getByTestId(selector)).toHaveCount(0)
  }
  await expect(page.getByText(key)).toHaveCount(0)
  await page.locator('#cdk-filter').fill(' Pine ')
  await btn(page, '查询').click()
  await expect.poll(() => state.query).toBe('Pine')
  await expect(page.getByText('Oak', { exact: true })).toHaveCount(0)
  await btn(page, '重置').click()
  await expect(page.getByText('Oak', { exact: true })).toBeVisible()
  await btn(page, '切换语言').click()
  await page.setViewportSize({ width: 390, height: 844 })
  await expect(page.getByRole('heading', { name: 'CDK batches' })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  expect(state.calls.every(op => op === 'list')).toBe(true)
})

test('viewing requires confirmation and closing clears plaintext', async ({ page }) => {
  const state = await open(page, ['list', 'codes'])
  await expect(page.getByTestId('export-7')).toHaveCount(0)
  await page.getByTestId('view-7').click()
  await expect(dialog(page)).toContainText('明文')
  expect(state.calls).toEqual(['list'])
  await action(page).click()
  await expect(dialog(page).getByText(key)).toBeVisible()
  await btn(page, '关闭').click()
  await expect(page.getByText(key)).toHaveCount(0)
  await page.getByTestId('view-7').click()
  await expect(dialog(page).getByText(key)).toHaveCount(0)
  expect(state.calls).toEqual(['list', 'codes'])
})

test('export is explicit and produces a TXT without rendering any code in the DOM', async ({ page }) => {
  const state = await open(page)
  await page.getByTestId('export-7').click()
  await btn(page, '取消').click()
  expect(state.calls).toEqual(['list'])
  await page.getByTestId('export-7').click()
  const downloading = page.waitForEvent('download')
  await action(page).click()
  const file = await downloading
  expect(file.suggestedFilename()).toBe('cdk-7.txt')
  const chunks: Buffer[] = []
  for await (const chunk of await file.createReadStream()) chunks.push(Buffer.from(chunk))
  expect(Buffer.concat(chunks).toString()).toBe(key + '\r\n0123456789ABCDEF0001\r\n')
  await file.delete()
  await expect(page.getByText(key)).toHaveCount(0)
  expect(state.calls).toEqual(['list', 'export'])
})

test('only unused batches can be removed and the typed ID must match exactly', async ({ page }) => {
  const state = await open(page, ['list', 'remove'])
  await expect(page.getByTestId('remove-8')).toBeDisabled()
  await page.getByTestId('remove-7').click()
  await page.locator('#cdk-delete-id').fill('8')
  await expect(action(page)).toBeDisabled()
  expect(state.removed).toEqual([])
  await page.locator('#cdk-delete-id').fill('7')
  await action(page).click()
  await expect(dialog(page)).toHaveCount(0)
  await expect(page.getByTestId('remove-7')).toHaveCount(0)
  expect(state.removed).toEqual([{ id: '7', confirmation: '7' }])
})

test('direct rewards validate duplicate fields, counts and equipment, then retry the same creation request', async ({ page }) => {
  const state = await open(page, ['list', 'add'])
  await page.getByTestId('cdk-add').click()
  const review = page.getByTestId('cdk-review')
  const confirm = page.getByTestId('cdk-confirm')
  const json = page.locator('#cdk-json')
  await page.locator('#cdk-name').fill('Winter')
  await expect(review).toBeDisabled()
  for (const value of ['{', '{"nx":1,"nx":2}', '{"items":[{"id":1000001,"qty":2}]}', '{"nx":-1}']) {
    await json.fill(value)
    await expect(review).toBeDisabled()
  }
  const value = '{"nx":15,"items":[{"id":2000000,"qty":3,"period":60}]}'
  await json.fill(value)
  await expect(page.locator('#cdk-nx')).toHaveValue('15')
  await page.locator('#cdk-count').fill('10001')
  await page.locator('#cdk-count').press('Tab')
  await expect(review).toBeDisabled()
  await page.locator('#cdk-count').fill('3')
  await page.locator('#cdk-count').press('Tab')
  await review.click()
  await expect(page.getByTestId('cdk-summary')).toContainText('Winter')
  expect(state.requests).toEqual([])
  state.failed = 'create'
  await confirm.click()
  await expect(confirm).toContainText('原请求重试')
  state.failed = ''
  await confirm.click()
  await expect(dialog(page)).toHaveCount(0)
  expect(state.requests).toHaveLength(2)
  expect(state.requests[0]).toEqual(state.requests[1])
  expect(state.requests[0].data).toEqual({ batchName: 'Winter', count: 3, maxExchange: 1,
    giftBagId: '0', bagRevision: '', exchangeStart: null, exchangeEnd: null, rechargeAmount: 0, remark: '', rewardJson: value })
})

test('a selected gift bag replaces the direct rewards and an unconfirmed create survives reload', async ({ page }) => {
  const state = await open(page)
  await page.getByTestId('cdk-add').click()
  await page.locator('#cdk-name').fill('Gift')
  await page.locator('#cdk-json').fill('{"nx":12}')
  await page.getByTestId('bag-select').locator('.el-select__wrapper').click()
  await page.getByRole('option', { name: /Spring/ }).click()
  await expect(page.locator('#cdk-json')).toHaveCount(0)
  await page.getByTestId('cdk-review').click()
  await expect(page.getByTestId('cdk-summary')).toContainText('Spring')
  await expect(page.getByTestId('cdk-summary')).toContainText('2099-02-01 00:00:00')
  await expect(page.getByTestId('cdk-summary')).toContainText(revision.slice(0, 12))
  state.failed = 'create'
  await page.getByTestId('cdk-confirm').click()
  await expect(page.getByTestId('cdk-confirm')).toContainText('原请求重试')
  expect(state.requests[0].data).toMatchObject({ giftBagId: '20', bagRevision: revision, rewardJson: '{}' })
  await page.reload()
  await expect(page.getByTestId('cdk-add')).toBeDisabled()
  await expect(page.getByTestId('cdk')).toContainText(state.requests[0].requestId)
  await btn(page, '已核查批次').click()
  await expect(page.getByTestId('cdk-add')).toBeEnabled()
  expect(state.requests).toHaveLength(1)
})
