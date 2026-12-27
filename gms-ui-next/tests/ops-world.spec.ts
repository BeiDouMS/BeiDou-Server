import { test, expect, type Page } from '@playwright/test'

type Call = { path: string; method: string; body: Record<string, unknown> }
const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true })
const tab = (page: Page, name: string) => page.getByRole('tab', { name, exact: true }).click()
const go = (page: Page, slug: string) => page.goto('/#/game/' + slug)
async function confirm(page: Page, approve = true) {
  const box = page.locator('.el-message-box:visible')
  await box.getByRole('button', { name: approve ? '确认' : '取消', exact: true }).click()
  await expect(box).toHaveCount(0)
}
const errors = new WeakMap<Page,string[]>()
test.afterEach(({ page }) => { expect(errors.get(page) ?? []).toEqual([]) })

async function mock(page: Page, data: Record<string, unknown>, permissions = ['*:*:*']) {
  const calls: Call[] = []
  const issues: string[] = []
  errors.set(page, issues)
  page.on('pageerror', error => issues.push(error.message))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'world-test'))
  await page.route(url => url.pathname.startsWith('/api/'), route => {
    const request = route.request()
    const path = new URL(request.url()).pathname.slice(4)
    const method = request.method()
    const ok = (payload: unknown) => route.fulfill({ json: { code: 20000, data: payload } })
    if (path.startsWith('/game-assets/')) return route.fulfill({ status: 404 })
    if (request.headers().authorization !== 'Bearer world-test') issues.push('Unexpected identity ' + path)
    if (path === '/account/v1/info') return ok({ id: 1, name: 'staff', webadmin: 1, permissions, menus: ['/dashboard/workplace','/game/weather','/game/wildBoss','/game/expeditionBoss'] })
    if (path === '/server/v1/version') return ok('083')
    if (path === '/server/v1/online') return ok(true)
    const body = request.postData() ? request.postDataJSON() : {}
    calls.push({ path, method, body })
    if (method === 'POST' && !['/weather/v1/apply','/weather/v1/override/set','/weather/v1/v2/elements/save'].includes(path)) {
      if (!/^[a-f0-9-]{36}$/.test(body.requestId) || !body.data) issues.push('Invalid SubmitBody ' + path)
    }
    if (Object.hasOwn(data, path)) return ok(data[path])
    issues.push('Unexpected call ' + method + ' ' + path)
    return route.fulfill({ json: { code: 403 } })
  })
  return calls
}
const quick = { timeOptions: [{ value: 'keep', label: '不改' }], skyOptions: [{ value: 'keep', label: '不改' }] }

test('weather roles do not inherit weather element rules or live operations', async ({ page }) => {
  const calls = await mock(page, { '/weather/v1/state': {}, '/weather/v1/quick/status': quick,
    '/weather/v1/v2/status': { elements: Array(16).fill(0), sky: 1 } }, ['game:weather:list','game:weather:edit'])
  await go(page, 'weather')
  await expect(page.getByText('!weather', { exact: true })).toBeVisible()
  await expect(page.getByRole('tab', { name: '元素规则' })).toHaveCount(0)
  await expect(button(page, '恢复自动')).toHaveCount(0)
  await expect(button(page, '重载并广播')).toHaveCount(0)
  await tab(page, '气候与现象')
  await expect(page.locator('[data-field="0"]')).toBeVisible()
  await expect(button(page, '广播现象')).toHaveCount(0)
  expect(calls.every(c => c.method === 'GET')).toBeTruthy()
})

test('weather live changes and climate effects use raw JSON with an intact reserved byte', async ({ page }) => {
  const elements = Array.from({ length: 16 }, (_, i) => i % 4)
  const calls = await mock(page, {
    '/weather/v1/state': {}, '/weather/v1/quick/status': quick, '/weather/v1/apply': {},
    '/weather/v1/v2/status': { elements, sky: 1 }, '/weather/v1/v2/elements/save': {},
    '/weather/v1/override/list': [], '/weather/v1/override/set': {}
  })
  await go(page, 'weather')
  await button(page, '恢复自动').click()
  await confirm(page, false)
  expect(calls.filter(c => c.method === 'POST')).toHaveLength(0)
  await button(page, '恢复自动').click()
  await confirm(page)
  await expect.poll(() => calls.find(c => c.path.endsWith('/apply'))?.body).toEqual({ auto: true, snap: true })
  await tab(page, '气候与现象')
  await button(page, '广播现象').click()
  await confirm(page)
  await expect.poll(() => calls.find(c => c.path.endsWith('/elements/save'))?.body).toEqual({ elements })
  await tab(page, '全局覆盖')
  await button(page, '06:00').click()
  await button(page, '设置全局覆盖').click()
  await confirm(page)
  await expect.poll(() => calls.find(c => c.path.endsWith('/override/set'))?.body).toEqual({
    profileId: null, timeMinute: 360, bareSky: false, holdMs: 3600000, remark: ''
  })
})

test('weather element add after cancelling edit excludes a stale id, delete stays explicit', async ({ page }) => {
  const calls = await mock(page, {
    '/weatherElement/v1/list': [{ id: 21, skyId: 1, element: 1, scope: 1, multiplier: 1.2, enabled: 1, remark: 'before' }],
    '/weatherElement/v1/save': true, '/weatherElement/v1/delete/21': true
  })
  await go(page, 'weatherElement')
  await expect(page.locator('.el-table')).toContainText('物理')
  await button(page, '编辑').click()
  await expect(page.locator('.el-dialog:visible [data-field="element"]')).toContainText('物理')
  await button(page, '取消').click()
  await button(page, '新增').click()
  await button(page, '保存').click()
  await confirm(page)
  await expect.poll(() => calls.find(c => c.path.endsWith('/save'))?.body.data).toEqual({
    skyId: 0, element: 2, scope: 0, multiplier: 1, enabled: 1, remark: ''
  })
  await button(page, '删除').click()
  await confirm(page)
  await expect.poll(() => calls.some(c => c.path === '/weatherElement/v1/delete/21' && c.method === 'DELETE')).toBeTruthy()
})

test('wild boss interval permission does not remove, spawn or delay monsters', async ({ page }) => {
  const boss = { name: '样例首领', defKey: 'TEST', level: 1, baseIntervalSec: 60, effectiveIntervalSec: 60,
    cells: { 1: { status: 'ALIVE' } } }
  const calls = await mock(page, {
    '/wildBoss/v1/enabled': true, '/wildBoss/v1/getDefList': [], '/wildBoss/v1/getStateList': [],
    '/wildBoss/v1/getMatrix': { worldId: 0, worlds: [0], channels: [1], rows: [boss] }
  }, ['game:wildboss:list','game:wildboss:edit'])
  await go(page, 'wildBoss')
  await button(page, '频道详情').click()
  await expect(button(page, '修改刷新间隔')).toBeVisible()
  for (const name of ['禁用并清除','批量禁用线路','批量复活','立即复活','延迟刷新']) {
    await expect(button(page, name)).toHaveCount(0)
  }
  expect(calls.filter(c => c.method === 'POST')).toHaveLength(0)
})

test('disabling channels defaults to live and optionally cancels a dead respawn', async ({ page }) => {
  const boss = { name: '样例首领', defKey: 'TEST', level: 1, baseIntervalSec: 60, effectiveIntervalSec: 60,
    cells: { 1: { status: 'ALIVE' }, 2: { status: 'DEAD' }, 3: { status: 'DISABLED' } } }
  const calls = await mock(page, {
    '/wildBoss/v1/enabled': true, '/wildBoss/v1/getDefList': [], '/wildBoss/v1/setEnabled': true,
    '/wildBoss/v1/getMatrix': { worldId: 0, worlds: [0], channels: [1,2,3], rows: [boss] }
  })
  await go(page, 'wildBoss')
  await button(page, '批量禁用线路').click()
  const toggles = page.locator('.targets input[type="checkbox"]')
  await expect(toggles).toHaveCount(2)
  await expect(toggles.first()).toBeChecked()
  await expect(toggles.last()).not.toBeChecked()
  await button(page, '全选').click()
  await button(page, '执行所选').click()
  await confirm(page)
  await expect.poll(() => calls.filter(c => c.method === 'POST').map(c => c.body.data)).toEqual([
    { worldId: 0, channelId: 1, defKey: 'TEST', enabled: false },
    { worldId: 0, channelId: 2, defKey: 'TEST', enabled: false }
  ])
})

test('wild boss batch cannot be empty or expanded beyond selected dead channels', async ({ page }) => {
  const boss = { name: '样例首领', defKey: 'TEST', mobId: 22, level: 1, baseIntervalSec: 3600, effectiveIntervalSec: 3600,
    cells: { 1: { status: 'ALIVE' }, 2: { status: 'DEAD' }, 3: { status: 'DISABLED' } } }
  const calls = await mock(page, {
    '/wildBoss/v1/enabled': true, '/wildBoss/v1/getDefList': [],
    '/wildBoss/v1/getMatrix': { worldId: 0, worlds: [0], channels: [1,2,3], rows: [boss] },
    '/wildBoss/v1/batchSpawn': 1
  })
  await go(page, 'wildBoss')
  await button(page, '批量复活').click()
  await button(page, '清空选择').click()
  await expect(button(page, '执行所选')).toBeDisabled()
  await button(page, '全选').click()
  await button(page, '执行所选').click()
  boss.cells[2].status = 'ALIVE'
  await confirm(page)
  await expect(page.getByText('频道状态已变化，请重新选择。')).toBeVisible()
  expect(calls.filter(c => c.method === 'POST')).toHaveLength(0)
  boss.cells[2].status = 'DEAD'
  await button(page, '刷新状态').click()
  await expect(page.locator('.channels')).toContainText('死亡')
  await button(page, '批量复活').click()
  await button(page, '执行所选').click()
  await confirm(page)
  await expect.poll(() => calls.filter(c => c.method === 'POST').map(c => c.body.data)).toEqual([
    { worldId: 0, targets: [{ channelId: 2, defKey: 'TEST' }], deadOnly: true }
  ])
})

test('expedition separates configured from effective limits and resets the returned period only', async ({ page }) => {
  const calls = await mock(page, {
    '/expeditionBoss/v1/getTypes': [{ type: 'TEST', group: 'BOSS', limitEnabled: false, dailyLimit: 3, effectiveDailyLimit: 0 }],
    '/expeditionBoss/v1/getMissingBosses': [], '/expeditionBoss/v1/setDailyLimit': true,
    '/expeditionBoss/v1/getUsage': [{ characterId: 83, bossType: 'TEST', characterName: 'Test', weekly: true, used: 3, limit: 3 }],
    '/expeditionBoss/v1/resetUsage': 1
  })
  await go(page, 'expeditionBoss')
  await expect(page.getByText('（总开关关闭）')).toBeVisible()
  await button(page, '保存').click()
  await confirm(page)
  await expect.poll(() => calls.find(c => c.path.endsWith('/setDailyLimit'))?.body.data).toEqual({ type: 'TEST', limit: 3 })
  await tab(page, '已用次数')
  await button(page, '重置次数').click()
  await confirm(page)
  await expect.poll(() => calls.find(c => c.path.endsWith('/resetUsage'))?.body.data).toEqual({ cid: 83, bossType: 'TEST', weekly: true })
})

const dropsBase = '/expeditionBoss/v1/'
function dropsFixture() {
  const global = { mobId: 0, mapId: 0, mode: 'SHARED', personalItems: [], sharedItems: [] }
  const settings = { revision: 'v1', global, globalConfigured: false, overrides: [
    { ...global, mobId: 8910100, mode: 'INDEPENDENT' }
  ] }
  return {
    [dropsBase + 'getTypes']: [
      { type: 'CLOCK', nameZh: '半半', bossMobId: 8910100, mapId: 105200111, dailyLimit: 1 },
      { type: 'HORNTAIL', nameZh: '暗黑龙王', mapId: 240060000, dailyLimit: 1, dropTargets: [{ mobId: 8810018, mapId: 240060200 }] }
    ],
    [dropsBase + 'getMissingBosses']: [], [dropsBase + 'getDropRules']: settings,
    [dropsBase + 'setDropRule']: true, [dropsBase + 'resetDropRule']: true
  }
}

test('expedition drop rules save an explicit global, validate exceptions and reset one scope', async ({ page }) => {
  const fixture = dropsFixture()
  const calls = await mock(page, fixture)
  await go(page, 'expeditionBoss')
  await tab(page, '掉落分配')
  const posts = () => calls.filter(c => c.method === 'POST').map(c => c.body.data)
  await expect(page.locator('.default-rule .el-tag')).toHaveText('共享')
  await expect(page.locator('.world-hint')).toContainText('总产出会随合格人数增加')
  await expect(page.locator('.el-table .el-tag')).toHaveText('独立')
  await expect(button(page, '新增首领规则')).toBeEnabled()
  await button(page, '修改全局').click()
  const dialog = page.locator('.el-dialog:visible')
  await dialog.getByText('独立', { exact: true }).click()
  await button(page, '保存规则').click()
  await confirm(page, false)
  expect(posts()).toEqual([])
  await button(page, '保存规则').click()
  await confirm(page)
  await expect.poll(posts).toEqual([{ revision: 'v1', mobId: 0, mapId: 0, mode: 'INDEPENDENT', personalItems: [], sharedItems: [] }])
  await expect(dialog).toHaveCount(0)
  await button(page, '新增首领规则').click()
  await dialog.locator('.el-select').click()
  await expect(page.locator('.el-select-dropdown__item:visible').filter({ hasText: '8810018' })).toContainText('240060200')
  await page.locator('.el-select-dropdown__item:visible').filter({ hasText: '8910100' }).click()
  await dialog.getByText('混合', { exact: true }).click()
  await dialog.getByPlaceholder('独立物品 ID').fill('0，1002001')
  await dialog.getByPlaceholder('共享物品 ID').fill('0')
  await expect(button(page, '保存规则')).toBeDisabled()
  await dialog.getByPlaceholder('共享物品 ID').fill('4000000')
  await expect(dialog).toContainText('半半 · 8910100 · 独立')
  await button(page, '保存规则').click()
  await confirm(page)
  await expect.poll(() => posts()[1]).toEqual({ revision: 'v1', mobId: 8910100, mapId: 105200111,
    mode: 'MIXED', personalItems: [0, 1002001], sharedItems: [4000000] })
  await expect(dialog).toHaveCount(0)
  await button(page, '恢复继承').click()
  await expect(page.locator('.el-message-box:visible')).toContainText('全局默认 · 共享')
  await confirm(page)
  await expect.poll(() => posts()[2]).toEqual({ revision: 'v1', mobId: 8910100, mapId: 0 })
  expect(calls.filter(c => c.method === 'POST').map(c => c.path)).toEqual(['setDropRule', 'setDropRule', 'resetDropRule'].map(key => dropsBase + key))
})

test('expedition drop rules are read only without edit and remove grants', async ({ page }) => {
  const calls = await mock(page, dropsFixture(), ['game:expeditionboss:list'])
  await go(page, 'expeditionBoss')
  await tab(page, '掉落分配')
  await expect(page.getByText('半半 · 8910100', { exact: true })).toBeVisible()
  for (const label of ['新增首领规则', '修改全局', '恢复继承', '编辑']) await expect(button(page, label)).toHaveCount(0)
  expect(calls.filter(c => c.method === 'POST')).toHaveLength(0)
})

for (const slug of ['dailyCheckinConfig','dailyGiftConfig']) {
  test(slug + ' edits issue no unsolicited reload and batch all 28 days by business key', async ({ page }) => {
    const path = '/' + slug + '/v1/'
    const calls = await mock(page, { [path + 'list']: [], [path + 'saveBatch']: null })
    await go(page, slug)
    await expect(button(page, '保存全部')).toBeEnabled()
    expect(calls.filter(c => c.method === 'POST')).toHaveLength(0)
    if (slug === 'dailyCheckinConfig') {
      await button(page, '配置').first().click()
      await button(page, '添加道具').click()
      await button(page, '应用到表格').click()
    }
    await button(page, '保存全部').click()
    await confirm(page)
    await expect.poll(() => calls.find(c => c.path === path + 'saveBatch')?.body.data).toHaveLength(28)
    const rows = calls.find(c => c.path === path + 'saveBatch')?.body.data as Record<string, unknown>[]
    expect(rows.map(row => row.day)).toEqual(Array.from({ length: 28 }, (_, i) => i + 1))
    expect(rows[0]).not.toHaveProperty('id')
    if (slug === 'dailyCheckinConfig') expect(rows[0].grantsJson).toBe('[{"itemId":1,"qty":1}]')
  })
}

for (const [slug, key] of [['witchForest','reward'],['breakthroughStone','tier']]) {
  test(slug + ' creates records with the correct reward shape', async ({ page }) => {
    const path = '/witchConfig/v1/' + key
    const calls = await mock(page, { [path + '/list']: [], [path + '/save']: true, '/witchConfig/v1/config/get': null })
    await go(page, slug)
    await button(page, '新增').click()
    await page.locator('.el-dialog:visible').getByRole('button', { name: '保存', exact: true }).click()
    await confirm(page)
    await expect.poll(() => calls.find(c => c.path === path + '/save')?.body.data).toMatchObject(
      key === 'reward' ? { itemId: 2000000, qty: 1, grade: 0, poolType: 0 } : { itemId: 2630800, successRate: 100, delta: 500000 })
  })
}

test('auto ban explicit override clearing is sent as null', async ({ page }) => {
  const calls = await mock(page, {
    '/autoban/v1/getConfigList': [{ type: 'A', name: 'Rule', disabled: false, defaultPoints: 1, changePoints: false,
      defaultExpireTimeSeconds: 60, changeExpireTime: true, points: 3, expireTimeSeconds: -1 }],
    '/autoban/v1/updateConfig': true
  })
  await go(page, 'autoban')
  await button(page, '编辑').click()
  await button(page, '保存').click()
  await confirm(page)
  await expect.poll(() => calls.find(c => c.path.endsWith('/updateConfig'))?.body.data).toMatchObject({ type: 'A', points: null, expireTimeSeconds: -1 })
})

test('elemental config writes only supported string keys', async ({ page }) => {
  const config = { enabled: 'true', secondary_line_enabled: 'false', switch_cooldown_ms: '30', power_divisor: '220',
    power_diminish: '0.3', off_element_ratio: '0.25', base_bonus_ratio: '0.15', same_origin_bonus: '0.15',
    weak_base_mult: '1.5', resist_base_mult: '0.5', break_immune_pen: '0.3', break_immune_mult: '0.25' }
  const calls = await mock(page, { '/elemental/v1/config': { ...config, unknownKey: 'no' } })
  await go(page, 'elemental')
  await button(page, '保存并生效').click()
  await confirm(page)
  await expect.poll(() => calls.find(c => c.method === 'POST')?.body.data).toEqual(config)
})
