import { expect, test, type Page } from '@playwright/test'
const attributes = ['upgradeSlots','level','vicious','itemLevel','itemExp','str','dex','int','luk','hp','mp',
  'pAtk','mAtk','pDef','mDef','acc','avoid','hands','speed','jump']

const root = '/management/v1/inventory/'
const roles = ['inventory:list', 'inventory:edit', 'inventory:remove', 'equipment:edit']
const archer = { characterId: 18, characterName: 'Oak', world: 0, online: false }
const gear = { ...Object.fromEntries(attributes.map(key => [key, 1])), locked: 0, ringId: -1 }
const items = (tab: number, cid: number) => ({
  id: '82', itemId: Math.abs(tab) * 1000000 + 1, characterId: cid, itemName: Math.abs(tab) === 1 ? 'Cap' : 'Tonic',
  inventoryType: tab, position: tab < 0 ? -1 : 3, quantity: Math.abs(tab) === 1 ? 1 : 5,
  flag: 0, expiration: -1, expirationRaw: '-1', revision: 'a'.repeat(64), owner: 'Oak', giftFrom: '', petId: -1,
  editable: true, removable: true, equipment: Math.abs(tab) === 1 ? gear : null
})
type Write = { op: string; contents: Record<string, unknown> }
const problems = new WeakMap<Page, string[]>()
const dialog = (p: Page) => p.getByRole('dialog')
const button = (p: Page, name: string) => p.getByRole('button', { name, exact: true })
async function open(page: Page, grants = roles) {
  const issues: string[] = []
  problems.set(page, issues)
  page.on('pageerror', e => issues.push(e.message))
  const state = { calls: [] as string[], writes: [] as Write[], bad: '', readOnly: false, hold: undefined as Promise<void> | undefined }
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'inv'))
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const req = route.request()
    const url = new URL(req.url())
    const op = url.pathname.slice(4)
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (op.startsWith('/game-assets/item/')) return route.fulfill({ status: 404 })
    if (req.headers().authorization !== 'Bearer inv') issues.push('Unexpected session')
    if (op === '/account/v1/info') return ok({ id: 7, name: 'staff', webadmin: 1, permissions: grants.map(x => 'game:' + x),
      menus: ['/dashboard/workplace', ...(grants.includes('inventory:list') ? ['/game/inventory'] : [])] })
    if (op === '/server/v1/online') return ok(true)
    if (op === '/server/v1/version') return ok('v0.83')
    if (!op.startsWith(root)) { issues.push(op); return route.abort() }
    state.calls.push(op + url.search)
    if (op === root + 'characters') return ok({ records: url.searchParams.get('page') === '2' ? [{ ...archer, characterId: 21 }]
      : [archer, { ...archer, characterId: 19, characterName: 'Pine', online: true }], total: 11 })
    if (op === root + 'items') {
      const id = Number(url.searchParams.get('characterId'))
      const tab = Number(url.searchParams.get('inventoryType'))
      const item = items(tab, state.bad === 'wrong' ? 99 : id)
      if (tab === 2 && state.hold) await state.hold
      return ok({ online: id === 19 || state.readOnly, items: [item, { ...item, position: tab < 0 ? -2 : 4,
        id: '85', itemName: 'Linked', editable: false, removable: false }] })
    }
    const body = req.postDataJSON()
    if (!body.requestId || req.method() !== 'POST') issues.push('Invalid write')
    state.writes.push({ op, contents: body.data })
    if (state.hold) await state.hold
    if (state.bad === 'conflict') return route.fulfill({ json: { code: 40002, message: 'Conflict' } })
    return ok(true)
  })
  await page.goto('/#/game/inventory')
  if (grants.length) await expect(page.getByTestId('inv-player-18')).toBeVisible({ timeout: 20000 })
  return state
}
test.afterEach(({ page }) => { expect(problems.get(page)).toEqual([]) })
async function choose(page: Page, id = 18) {
  await page.getByTestId('inv-player-' + id).click()
  await expect(page.getByTestId('inv-item-82')).toBeVisible()
}
async function tab(page: Page, name: string) {
  await page.getByRole('tab', { name, exact: true }).click()
  await expect(page.getByTestId('inv-item-82')).toBeVisible()
}

test('inventory routes do not expose data without a menu', async ({ page }) => {
  const state = await open(page, [])
  await expect(page).toHaveURL(/workplace$/, { timeout: 18000 })
  expect(state.calls).toHaveLength(0)
})
test('search, reset, six tabs and read-only detail keep the correct character', async ({ page }) => {
  const state = await open(page, ['inventory:list'])
  await page.locator('#inv-cid').fill('0')
  await button(page, '查询').click()
  await expect(page.getByRole('alert')).toContainText('2147483647')
  expect(state.calls).toHaveLength(1)
  await page.locator('#inv-cid').fill('18')
  await page.locator('#inv-name').fill('Oak')
  await button(page, '查询').click()
  await expect.poll(() => state.calls.at(-1)).toContain('characterId=18&characterName=Oak')
  await button(page, '重置').click()
  await choose(page)
  for (const name of ['装备','消耗','设置','其他','现金','已穿戴']) await tab(page, name)
  await expect(page.getByTestId('inv-equip-82')).toHaveCount(0)
  await expect(page.getByTestId('inv-delete-82')).toHaveCount(0)
  await page.getByTestId('inv-item-82').click()
  await expect(dialog(page)).toContainText('物理攻击')
  await button(page, '关闭').click()
  await page.locator('.directory .btn-next').click()
  await expect(page.getByTestId('inv-player-21')).toBeVisible()
  await expect(page.getByTestId('inv-item-82')).toBeVisible()
  expect(state.calls.at(-1)).toContain('characterId=21')
  expect(state.writes).toEqual([])
})
test('active account and linked items stay read-only including gear and deletes', async ({ page }) => {
  const state = await open(page)
  await choose(page, 19)
  await expect(page.getByText('显示上次存档。', { exact: false })).toBeVisible()
  await expect(page.getByTestId('inv-equip-82')).toBeDisabled()
  await tab(page, '消耗')
  await expect(page.getByTestId('inv-edit-82')).toBeDisabled()
  await expect(page.getByTestId('inv-delete-82')).toBeDisabled()
  await choose(page)
  await expect(page.getByTestId('inv-edit-85')).toBeDisabled()
  await expect(page.getByTestId('inv-delete-85')).toBeDisabled()
  expect(state.writes).toEqual([])
})
test('ordinary edit never gives equipment access and confirms only actual changes', async ({ page }) => {
  const state = await open(page, ['inventory:list','inventory:edit'])
  await choose(page)
  await expect(page.getByTestId('inv-equip-82')).toHaveCount(0)
  await tab(page, '消耗')
  await page.getByTestId('inv-edit-82').click()
  await expect(page.getByTestId('inv-review')).toBeDisabled()
  await page.locator('#inv-quantity').fill('32768')
  await expect(page.getByTestId('inv-review')).toBeDisabled()
  await page.locator('#inv-quantity').fill('7')
  await page.getByTestId('inv-review').click()
  await expect(page.getByTestId('inv-changes')).toContainText('7')
  expect(state.writes).toEqual([])
  await page.getByTestId('inv-confirm').evaluate((node: HTMLButtonElement) => { node.click(); node.click() })
  await expect(dialog(page)).toHaveCount(0)
  expect(state.writes).toEqual([{ op: root + 'edit', contents: { characterId: 18, id: '82', revision: 'a'.repeat(64), expiration: -1, quantity: 7 } }])
})
test('equipment stat bounds, cancel and review send only editable fields', async ({ page }) => {
  const state = await open(page, ['inventory:list','equipment:edit'])
  await choose(page)
  await tab(page, '装备')
  await page.getByTestId('inv-equip-82').click()
  await page.locator('#inv-stat-upgradeSlots').fill('128')
  await expect(page.getByTestId('inv-review')).toBeDisabled()
  await page.locator('#inv-stat-upgradeSlots').fill('0')
  await page.locator('#inv-stat-pAtk').fill('-32768')
  await expect(page.locator('#inv-stat-ringId')).toHaveCount(0)
  await page.getByTestId('inv-review').click()
  await button(page, '取消').click()
  expect(state.writes).toHaveLength(0)
  await page.getByTestId('inv-equip-82').click()
  await page.locator('#inv-stat-pAtk').fill('35')
  await page.getByTestId('inv-review').click()
  await page.getByTestId('inv-confirm').click()
  await expect(dialog(page)).toHaveCount(0)
  const { locked, ringId, ...stats } = gear
  expect(state.writes).toEqual([{ op: root + 'equipment', contents: { characterId: 18, id: '82',
    revision: 'a'.repeat(64), expiration: -1, equipment: { ...stats, pAtk: 35 } } }])
})
test('typed delete and ambiguous result invalidate the old snapshot without a retry', async ({ page }) => {
  const state = await open(page, ['inventory:list','inventory:remove'])
  await choose(page)
  await page.getByTestId('inv-delete-82').click()
  await page.locator('#inv-delete-id').fill('82')
  await expect(page.getByTestId('inv-confirm-delete')).toBeDisabled()
  await page.locator('#inv-delete-id').fill('1000001')
  state.bad = 'conflict'
  state.readOnly = true
  await page.getByTestId('inv-confirm-delete').click()
  await expect(page.getByText(/操作未获确认/)).toBeVisible()
  await expect(page.getByTestId('inv-delete-82')).toBeDisabled()
  expect(state.writes).toEqual([{ op: root + 'remove', contents: { characterId: 18, id: '82', revision: 'a'.repeat(64) } }])
})
test('a stale tab response or wrong owner cannot replace the visible inventory', async ({ page }) => {
  const state = await open(page)
  await choose(page)
  let release!: () => void
  state.hold = new Promise<void>(resolve => { release = resolve })
  try {
    await page.getByRole('tab', { name: '消耗', exact: true }).click()
    await expect.poll(() => state.calls.at(-1)).toContain('inventoryType=2')
    await tab(page, '设置')
    await expect(page.getByTestId('inv-item-82')).toContainText('3000001')
  } finally { release() }
  state.bad = 'wrong'
  await page.getByTestId('inv-refresh').click()
  await expect(page.getByText(/读取失败/)).toBeVisible()
  await expect(page.getByTestId('inv-item-82')).toHaveCount(0)
  expect(state.writes).toHaveLength(0)
})

test('slot view uses 24 positions, filters by template and stays inside a phone viewport', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await open(page)
  await choose(page)
  await tab(page, '消耗')
  await page.getByTestId('inv-mode').getByText('格子').click()
  const cells = page.getByTestId('inv-grid').locator('button')
  await expect(cells).toHaveCount(24)
  await expect(cells.nth(0)).toBeDisabled()
  await expect(cells.nth(2)).toHaveAttribute('data-testid','inv-slot-82')
  await cells.nth(2).click()
  await expect(page.locator('.summary')).toContainText('Tonic')
  await page.getByPlaceholder('物品名或物品 ID').fill('Linked')
  await expect(page.getByTestId('inv-slot-82')).toHaveCount(0)
  await expect(page.locator('.summary')).toHaveCount(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy()
})
