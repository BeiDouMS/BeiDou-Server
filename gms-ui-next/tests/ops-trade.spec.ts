import { expect, test, type Page } from '@playwright/test'

type Call = { method: string; path: string; data: unknown; query: Record<string, string> }
type Replies = Record<string, unknown>
const issues = new WeakMap<Page, string[]>()
const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true })
const table = (...records: unknown[]) => ({ records, totalRow: records.length })
const confirm = async (page: Page) => {
  const modal = page.locator('.el-message-box')
  await modal.getByRole('button', { name: '确认执行' }).click()
  await expect(modal).toBeHidden()
}
async function open(page: Page, path: string, replies: Replies, permissions = ['*:*:*']) {
  const calls: Call[] = []
  const errors: string[] = []
  issues.set(page, errors)
  page.on('pageerror', error => errors.push(error.message))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'trade-fixture'))
  await page.route('**/api/**', async route => {
    const req = route.request()
    const url = new URL(req.url())
    if (!url.pathname.startsWith('/api/')) return route.continue()
    const endpoint = url.pathname.slice(4)
    if (endpoint.startsWith('/game-assets/')) return route.fulfill({ status: 204 })
    if (req.headers().authorization !== 'Bearer trade-fixture') errors.push('Missing game session')
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (endpoint === '/account/v1/info') return ok({ id: 12, name: 'fixture', webadmin: 1, permissions, menus: ['/dashboard/workplace', path] })
    if (endpoint === '/server/v1/online') return ok(true)
    if (endpoint === '/server/v1/version') return ok('v.083')
    const method = req.method()
    const body = ['POST', 'PUT'].includes(method) ? req.postDataJSON() : undefined
    if (body && (!/^[a-f0-9-]{36}$/i.test(body.requestId) || !('data' in body))) errors.push('Bad envelope ' + endpoint)
    calls.push({ method, path: endpoint, data: body?.data, query: Object.fromEntries(url.searchParams) })
    const action = method + ' ' + endpoint
    if (!Object.hasOwn(replies, action)) {
      errors.push(action)
      return route.abort()
    }
    if (replies[action] === 'denied') return route.fulfill({ json: { code: 40002, message: 'Fixture rejected' } })
    const reply = replies[action]
    return ok(typeof reply === 'function' ? reply(body?.data) : reply)
  })
  const first = Object.keys(replies)[0].split(' ')[1]
  const [response] = await Promise.all([
    page.waitForResponse(r => new URL(r.url()).pathname === '/api' + first, { timeout: 26000 }),
    page.goto('/#' + path, { waitUntil: 'domcontentloaded' })
  ])
  expect(response.ok()).toBeTruthy()
  return (endpoint: string) => calls.filter(call => call.path === endpoint)
}
test.afterEach(({ page }) => { expect(issues.get(page)).toEqual([]) })

const drop = { id: 41, chance: 12345, itemId: 2000000, itemName: 'Red Potion', minimumQuantity: 1, maximumQuantity: 3, questId: 0 }
test('monster drop list is read-only without edit and removal grants', async ({ page }) => {
  const calls = await open(page, '/game/drop', {
    'POST /drop/v1/getDropList': table({ ...drop, dropperId: 100100, dropperName: 'Slime' })
  }, ['game:drop:list'])
  await expect(page.getByText('1.2345%', { exact: true })).toBeVisible()
  for (const label of ['编辑', '新增掉落', '删除']) await expect(button(page, label)).toHaveCount(0)
  await page.getByText('Slime · 100100').click()
  await expect.poll(() => calls('/drop/v1/getDropList').at(-1)?.data).toMatchObject({ pageNo: 1, dropperId: 100100 })
})
test('global drop editing preserves raw odds and comments and allows cancelling deletion', async ({ page }) => {
  const calls = await open(page, '/game/drop/global', {
    'POST /drop/v1/getGlobalDropList': table({ ...drop, continent: -1, comments: 'World loot' }),
    'POST /drop/v1/updateGlobalDropData': null
  })
  await button(page, '删除').click()
  await page.locator('.el-message-box').getByRole('button', { name: '取消' }).click()
  await button(page, '编辑').click()
  await button(page, '保存').click()
  await confirm(page)
  await expect.poll(() => calls('/drop/v1/updateGlobalDropData')).toHaveLength(1)
  expect(calls('/drop/v1/updateGlobalDropData')[0].data).toEqual({
    id: 41, continent: -1, itemId: 2000000, chance: 12345, minimumQuantity: 1, maximumQuantity: 3, questId: 0, comments: 'World loot'
  })
  expect(calls('/drop/v1/deleteGlobalDropData/41')).toHaveLength(0)
})
test('NPC stock is scoped to the selected shop and a rejected delete keeps the row visible', async ({ page }) => {
  const calls = await open(page, '/game/npcShop', {
    'POST /shop/v1/getShopList': table({ shopId: 31, npcId: 1022101, npcName: 'Trader' }),
    'POST /shop/v1/getShopItemList': table({ id: 5, shopId: 31, itemId: 2000000, itemName: 'Potion', price: 25, pitch: 0, position: 7 }),
    'DELETE /shop/v1/deleteShopItem/5': 'denied'
  })
  await button(page, '查看商品').click()
  await button(page, '删除').click()
  expect(calls('/shop/v1/getShopItemList')[0].data).toMatchObject({ shopId: 31 })
  await confirm(page)
  await expect(page.getByText('Fixture rejected')).toBeVisible()
  await expect(button(page, '删除')).toBeEnabled()
  expect(calls('/shop/v1/deleteShopItem/5')).toHaveLength(1)
})
test('cash shop publishing warns about clearing custom settings on delist', async ({ page }) => {
  const calls = await open(page, '/game/cashShop', {
    'GET /cashShop/v1/getAllCategoryList': [{ id: 2, subId: 9, name: 'Equipment', subName: 'Hat' }],
    'POST /cashShop/v1/getCommodityByCategory': table({ sn: 102003, itemId: 1002001, itemName: 'Hat', price: 555, count: 1, onSale: 1, gender: 2 }),
    'POST /cashShop/v1/offSale': null
  })
  await button(page, '编辑').click()
  await page.locator('.trade-dialog .el-switch').click()
  await button(page, '保存').click()
  await expect(page.locator('.el-message-box')).toContainText('清除')
  await confirm(page)
  await expect.poll(() => calls('/cashShop/v1/offSale')[0]?.data).toMatchObject({ sn: 102003, onSale: 0, commodityGender: 2 })
})
test('gachapon rewards use the chosen pool and their own identifiers', async ({ page }) => {
  const calls = await open(page, '/game/gachapon', {
    'POST /gachapon/v1/getPools': table({ id: 4, name: 'Lucky', gachaponId: 9100000, startTime: '2026-01-01 00:00:00', weight: 6, prob: 0 }),
    'POST /gachapon/v1/getRewards': [{ id: 23, poolId: 4, itemId: 2000000, itemName: 'Potion', quantity: 3, comment: 'Red' }],
    'POST /gachapon/v1/updateReward': null
  })
  await button(page, '奖品').click()
  await page.locator('.trade-dialog').getByRole('button', { name: '编辑', exact: true }).click()
  expect(calls('/gachapon/v1/getRewards')[0].data).toEqual({ id: 4 })
  await button(page, '保存').click()
  await confirm(page)
  await expect.poll(() => calls('/gachapon/v1/updateReward')[0]?.data).toEqual({ id: 23, poolId: 4, itemId: 2000000, quantity: 3, comment: 'Red' })
})
test('tier rewards retain skill options and guard publishing separately', async ({ page }) => {
  const calls = await open(page, '/game/sponsorTiers', {
    'GET /sponsor/v1/getConfigList': [{ id: 5, name: 'Gold', amount: 188, enabled: 0, sortOrder: 1 }],
    'GET /sponsor/v1/getRewards/5': [{ id: 11, configId: 5, type: 'skill_group', qty: 1, pickMode: 'ONE' }],
    'GET /sponsor/v1/getSkillOptions/11': [{ id: 71, rewardId: 11, skillId: 1001001, skillLevel: 0, defaultKey: 2, sortOrder: 0 }],
    'GET /sponsor/v1/getSkillInfo/1001001': { exists: true, name: 'Recovery', maxLevel: 10 },
    'POST /sponsor/v1/saveSkillOption': null
  }, ['game:sponsortiers:list','game:sponsortiers:edit'])
  await expect(button(page, '启用')).toHaveCount(0)
  await button(page, '奖励').click()
  await button(page, '技能选项').click()
  await expect(page.getByText(/1001001.*Recovery/)).toBeVisible()
  await button(page, '编辑').click()
  await button(page, '保存').click()
  await confirm(page)
  await expect.poll(() => calls('/sponsor/v1/saveSkillOption')[0]?.data).toMatchObject({ id: 71, rewardId: 11, skillLevel: 0, defaultKey: 2 })
})
test('sponsor rewards load Jackson equipment fields, save absolute stats and read them back', async ({ page }) => {
  const reward = { id: 23, configId: 8, type: 'item', itemId: 1002001, qty: 1, statMode: 'custom',
    statsJson: JSON.stringify({ pAtk: 2, mAtk: 3, pDef: 4, mDef: 5, upgradeSlot: 6 }) }
  const calls = await open(page, '/game/sponsorTiers', {
    'GET /sponsor/v1/getConfigList': [{ id: 8, name: 'Silver', amount: 50, enabled: 0, sortOrder: 1 }],
    'GET /sponsor/v1/getRewards/8': [reward],
    'POST /common/v1/getEquipmentInfoByItemId': { patk: 32, matk: 23, pdef: 14, mdef: 45, int: 7, upgradeSlot: 127, expire: -1 },
    'POST /sponsor/v1/saveReward': (data: typeof reward) => Object.assign(reward, data)
  })
  await button(page, '奖励').click()
  await expect(page.locator('.trade-panel .trade-sub')).toContainText('物攻+2 魔攻+3 物防+4 魔防+5')
  await button(page, '编辑').click()
  await button(page, '载入装备模板').click()
  await expect(page.locator('.trade-dialog')).toContainText('物攻+32 魔攻+23 物防+14 魔防+45')
  await expect(page.locator('.trade-dialog .el-form-item').filter({ hasText: '可升级' }).getByRole('spinbutton')).toHaveAttribute('aria-valuemax','127')
  expect(calls('/common/v1/getEquipmentInfoByItemId')[0].data).toEqual({ id: 1002001 })
  await button(page, '保存').click()
  await confirm(page)
  await expect.poll(() => calls('/sponsor/v1/getRewards/8')).toHaveLength(2)
  const saved = calls('/sponsor/v1/saveReward')[0].data as typeof reward
  expect(JSON.parse(saved.statsJson)).toEqual({
    str: 0, dex: 0, int: 7, luk: 0, hp: 0, mp: 0, patk: 32, matk: 23, pdef: 14, mdef: 45,
    acc: 0, avoid: 0, hands: 0, speed: 0, jump: 0, upgradeSlot: 127
  })
  await expect(page.locator('.trade-panel .trade-sub')).toContainText('物攻+32 魔攻+23 物防+14 魔防+45')
})
test('sponsor ledger filters by character and keeps audit separate', async ({ page }) => {
  const line = { id: 3, accountId: 6, characterId: 11, amount: 70 }
  const calls = await open(page, '/game/sponsorList', {
    'GET /sponsor-admin/v1/accounts': [{ accountId: 6, accountName: 'Foxtrot', characters: { 11: { characterId: 11, characterName: 'Amber', total: 70 } } }],
    'GET /sponsor-admin/v1/summary': { total: 70, count: 1, rows: [{ ...line, source: 'Desk' }] },
    'GET /sponsor-admin/v1/audit': [{ ...line, action: 'Approved' }]
  }, ['game:sponsorlist:list'])
  await page.getByText('Amber #11 (70)').click()
  await expect(page.getByText('Desk')).toBeVisible()
  expect(calls('/sponsor-admin/v1/summary')[0].query).toEqual({ accountId: '6', characterId: '11', period: 'month' })
  await page.getByRole('tab', { name: '操作审计' }).click()
  await expect(page.getByText('Approved')).toBeVisible()
  expect(calls('/sponsor-admin/v1/audit')[0].query).toEqual({ characterId: '11' })
})

function catalog() {
  const category = { id: 42, name: 'Fashion', enabled: 1, sort: 0, isHot: 0, clickType: 'SHOW_ITEMS', legacyTab: 2, legacyCategory: 1 }
  const item = { itemId: 1002001, name: 'Red hat', enabled: 1, price: 280, count: 1, period: 0, gender: 2 }
  const link = { itemId: item.itemId, categoryId: category.id, sort: 2, enabled: 0 }
  return {
    'GET /windowCashShop/v1/categories': [category],
    'GET /windowCashShop/v1/clickTypes': ['SHOW_ITEMS'],
    'GET /windowCashShop/v1/itemsGrouped': [{ category, items: [{ item, link }] }],
    'POST /windowCashShop/v1/item/save': item
  }
}
test('window shop shows partial results when a product saves but linking fails', async ({ page }) => {
  const calls = await open(page, '/game/windowCashShop', { ...catalog(), 'POST /windowCashShop/v1/link': 'denied' })
  await button(page, '编辑商品').click()
  await button(page, '保存并关联').click()
  await confirm(page)
  await expect(page.getByText(/商品已保存，分类关联结果待核对/)).toBeVisible()
  expect(calls('/windowCashShop/v1/item/save')[0].query).toEqual({ requireClient: 'false' })
  expect(calls('/windowCashShop/v1/link')[0].data).toEqual({ itemId: 1002001, categoryId: 42, enabled: 0, sort: 2 })
  await expect(button(page, '保存并关联')).toBeDisabled()
})
test('window shop editors cannot publish, seed or synchronize the live catalog', async ({ page }) => {
  await open(page, '/game/windowCashShop', catalog(), ['game:windowcashshop:list','game:windowcashshop:edit'])
  await expect(button(page, '新增商品')).toBeVisible()
  await expect(page.getByText('目录维护与图标同步')).toHaveCount(0)
  for (const label of ['全量热重载', '分类热重载', '导入 TSV', '刷新名称', '初始化默认目录', '同步坐骑目录', '同步图标']) {
    await expect(button(page, label)).toHaveCount(0)
  }
})
test('window shop sync targets one category by default and reports failures without edit privileges', async ({ page }) => {
  const calls = await open(page, '/game/windowCashShop', {
    ...catalog(), 'POST /windowCashShop/v1/syncIcons': { requested: 2, failed: 1, updated: 1 }
  }, ['game:windowcashshop:list','game:windowcashshop:publish'])
  await expect(page.getByText('Red hat')).toBeVisible()
  await expect(button(page, '新增商品')).toHaveCount(0)
  await page.getByText('目录维护与图标同步').click()
  for (const label of ['导入 TSV', '刷新名称', '初始化默认目录', '同步坐骑目录']) {
    await expect(button(page, label)).toBeVisible()
  }
  await button(page, '同步图标').click()
  await confirm(page)
  await expect(page.locator('.trade-panel .el-alert--warning')).toContainText('失败 1')
  expect(calls('/windowCashShop/v1/syncIcons')[0].data).toEqual({ mode: 'fillEmpty', categoryId: 42 })
})
