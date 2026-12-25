import { test, expect, type Page } from '@playwright/test'

const token = 'mock-player-only'
const expiresAt = () => Date.now() + 3600000
const prefix = '/api/portal/v1'
const sampleCode = 'AB12CD34EF56AB12CD34'
const characters = [11, 22].map((id, i) => ({
  id, name: i ? '橡果' : '蓝帆', level: 45 + i, world: i, worldName: '星空', job: 100, jobName: '战士',
  map: 100000000, hp: 800, mp: 200, maxHp: 1000, maxMp: 300, meso: 1200, exp: 3456, fame: 17
}))
const products = ['GIFT', 'EXCHANGE', 'MEMBER', 'TOPUP'].map((kind, index) => ({
  id: index + 1, kind, title: ['启程礼盒', '蓝色药水', '银星会员', '补给档'][index], enabled: true,
  description: '', version: 4, price: [0, 8, 20, 1234][index], durationDays: 30, amount: 12
}))
function order(kind: string, characterId: number, status: string, orderNo = 'T-083') {
  return { orderNo, kind, characterId, status, title: '星光订单', amount: 12, price: kind === 'TOPUP' ? 1234 : 0,
    createdAt: '2026-12-25T00:00:00Z', updatedAt: '2026-12-25T00:00:00Z' }
}
function scenario() {
  return {
    issues: [] as string[], calls: [] as string[], orders: [] as ReturnType<typeof order>[],
    submissions: [] as { productId?: number, version?: number, characterId: number, idempotencyKey: string, code?: string }[],
    empty: false, fail: '', timeout: false, expire: false, denied: false, loginRejected: false,
    uncertain: [] as object[]
  }
}
const sessions = new WeakMap<Page, ReturnType<typeof scenario>>()
const byId = (page: Page, key: string) => page.getByTestId(key)
const nav = (page: Page, key: string) => byId(page, 'nav-' + key).click()

test.beforeEach(async ({ page }) => {
  const state = scenario()
  sessions.set(page, state)
  page.on('pageerror', error => state.issues.push(error.message))
  page.on('console', message => {
    if (message.type() === 'warning' && /Invalid prop|Failed to resolve|Not found .* key/.test(message.text())) {
      state.issues.push(message.text())
    }
  })
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'admin-must-stay-local'))
  await page.route('**/*', route => {
    const req = route.request()
    const url = new URL(req.url())
    if (url.origin !== 'http://127.0.0.1:18788') {
      state.issues.push('unexpected host')
      return route.abort()
    }
    if (!url.pathname.startsWith('/api/') && !req.headers().authorization && req.method() === 'GET') return route.continue()
    if (!url.pathname.startsWith(prefix + '/')) {
      state.issues.push('unexpected API ' + url.pathname)
      return route.abort()
    }
    const api = url.pathname.slice(prefix.length)
    const key = req.method() + ' ' + api
    state.calls.push(key)
    const anon = api === '/auth/login' || api === '/public/articles'
    if (req.headers().authorization !== (anon ? undefined : 'Bearer ' + token) || req.headers().cookie) {
      state.issues.push('credentials ' + key)
    }
    const body = req.method() === 'POST' ? req.postDataJSON() : undefined
    if (req.method() === 'POST' && (!body?.data || !/^[a-f\d-]{36}$/.test(body?.requestId))) state.issues.push('envelope ' + key)
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (api === state.fail) return route.fulfill({ status: 503, json: { code: 50000 } })
    if (state.expire && !anon) return route.fulfill({ status: 401, json: { code: 401 } })
    if (state.denied && !anon) return route.fulfill({ json: { code: 403 } })
    const cid = Number(url.searchParams.get('characterId'))
    switch (key) {
      case 'GET /public/articles': {
        const locale = url.searchParams.get('locale')
        const category = url.searchParams.get('category')
        return ok([{ id: 1, title: locale + '/' + category, body: '<b>Plain text</b>', updatedAt: '2026-12-24' }])
      }
      case 'POST /auth/login':
        if (body.data.username !== 'player' || body.data.password !== 'sample') state.issues.push('login payload')
        if (state.loginRejected) return route.fulfill({ status: 401, json: { code: 401 } })
        return ok({ token, expiresAt: expiresAt() })
      case 'POST /auth/logout': return ok(true)
      case 'GET /me': return ok({ id: 1, name: 'player', nick: '测试玩家' })
      case 'GET /characters': return ok(state.empty ? [] : characters)
      case 'GET /characters/11': return ok(characters[0])
      case 'GET /characters/22': return ok(characters[1])
      case 'GET /characters/11/inventory':
      case 'GET /characters/22/inventory':
        return ok({ inventory: [{ id: 2000000, name: api.includes('/11/') ? '蓝航药水' : '橡果药水', type: 2, slot: 1, quantity: 7 }],
          equipment: [{ id: 1000001, name: '木盔', type: -1, slot: -1, quantity: 1, str: 3, upgradeSlots: 0 }] })
      case 'GET /characters/11/progress':
      case 'GET /characters/22/progress':
        return ok({ questsCompleted: 108, questsActive: 6, partyVisits: 4, partyCompletions: 2 })
      case 'GET /commerce/catalog':
        return ok({ characterId: cid, balance: 60, totalSponsor: 100, membershipUntil: null, products })
      case 'GET /commerce/orders':
        return ok({ records: state.orders.filter(row => row.characterId === cid), totalRow: state.orders.filter(row => row.characterId === cid).length })
      case 'POST /commerce/orders':
      case 'POST /commerce/cdk': {
        state.submissions.push(body.data)
        if (state.timeout) { state.timeout = false; return route.abort('timedout') }
        if (state.uncertain.length) return route.fulfill({ json: state.uncertain.shift() })
        const kind = key.endsWith('/cdk') ? 'CDK' : products[body.data.productId - 1].kind
        const saved = order(kind, body.data.characterId, kind === 'TOPUP' ? 'AWAITING_PAYMENT' : 'DELIVERED')
        state.orders = [saved]
        return ok(saved)
      }
      case 'POST /commerce/orders/T-083/cancel':
      case 'POST /commerce/orders/T-083/deliver':
        state.orders[0].status = key.endsWith('/cancel') ? 'CANCELLED' : 'DELIVERED'
        return ok(state.orders[0])
      default:
        state.issues.push('unexpected ' + key)
        return route.abort()
    }
  })
})
test.afterEach(({ page }) => { expect(sessions.get(page)?.issues).toEqual([]) })

async function credentials(page: Page) {
  await page.locator('#player-account').fill('player')
  await page.locator('#player-password').fill('sample')
  await byId(page, 'player-login').click()
}
async function enter(page: Page) {
  await page.goto('/#/portal')
  await credentials(page)
  await expect(byId(page, 'nav-profile')).toBeVisible()
  await expect(page.getByText('100000000', { exact: true })).toBeVisible()
}

test('player sign-in, public posts, session isolation and logout', async ({ page }) => {
  const state = sessions.get(page)!
  await page.goto('/#/portal/me')
  await expect(page).toHaveURL(/#\/portal$/)
  await expect(page.getByText('<b>Plain text</b>')).toBeVisible()
  await page.getByRole('tab', { name: '攻略' }).click()
  await expect(page.getByText('zh-CN/guide')).toBeVisible()
  state.loginRejected = true
  await credentials(page)
  await expect(page.getByRole('alert')).toContainText('登录失败')
  state.loginRejected = false
  await credentials(page)
  await expect(byId(page, 'nav-profile')).toBeVisible()
  await page.reload()
  await expect(page.getByText('100000000', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: '切换语言' }).click()
  await expect(page.getByText('en-US/notice')).toBeVisible()
  const leaving = page.waitForRequest('**/auth/logout')
  await byId(page, 'player-logout').click()
  await leaving
  await expect(byId(page, 'player-login')).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.getItem('bd.portal.session'))).toBeNull()
  expect(await page.evaluate(() => sessionStorage.getItem('bd.admin.session'))).toBe('admin-must-stay-local')
})

test('empty roster, retry and private errors never show sample data', async ({ page }) => {
  const state = sessions.get(page)!
  state.empty = true
  await page.goto('/#/portal')
  await credentials(page)
  await expect(page.getByText('这个账号还没有角色。')).toBeVisible()
  state.empty = false
  state.fail = '/characters'
  await page.getByRole('button', { name: '刷新', exact: true }).click()
  await expect(page.getByRole('alert')).toBeVisible()
  state.fail = ''
  await page.getByRole('button', { name: '重试' }).click()
  await expect(page.getByText('100000000', { exact: true })).toBeVisible()
  state.denied = true
  await nav(page, 'inventory')
  await expect(page.getByText('当前账号无权执行此操作。')).toBeVisible()
  state.denied = false
  state.expire = true
  await page.getByRole('button', { name: '重试' }).click()
  await expect(page.getByText('玩家登录已过期，请重新登录。')).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.getItem('bd.portal.session'))).toBeNull()
})

test('leaving during a player sign-in prevents a late session on the admin site', async ({ page }) => {
  await page.goto('/#/portal')
  await page.evaluate(() => sessionStorage.removeItem('bd.admin.session'))
  let release!: () => void
  const hold = new Promise<void>(resolve => { release = resolve })
  const target = '**/api/portal/v1/auth/login'
  await page.route(target, async route => {
    await hold
    await route.fulfill({ json: { code: 20000, data: { token, expiresAt: expiresAt() } } })
  })
  const pending = page.waitForRequest(target)
  const aborted = page.waitForEvent('requestfailed', req => req.url().endsWith('/portal/v1/auth/login'))
  await credentials(page)
  await pending
  try {
    const preview = page.getByRole('button', { name: '使用示例角色进入' })
    await expect(preview).toBeDisabled()
    await preview.hover()
    await expect(preview).toHaveCSS('background-color', 'rgb(225, 227, 229)')
    await expect(preview).toHaveCSS('color', 'rgb(81, 91, 101)')
    await page.getByRole('link', { name: /管理后台/ }).click()
  } finally {
    release()
  }
  await aborted
  await expect(page.locator('#username')).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.getItem('bd.portal.session'))).toBeNull()
})

test('real inventory, worn items and saved progress follow the selected character', async ({ page }) => {
  await enter(page)
  await nav(page, 'inventory')
  await expect(page.getByText('蓝航药水', { exact: false })).toBeVisible()
  await byId(page, 'character').click()
  await page.getByRole('option', { name: /橡果/ }).click()
  await expect(page.getByText('橡果药水', { exact: false })).toBeVisible()
  await expect(page.getByText('蓝航药水', { exact: false })).toHaveCount(0)
  await nav(page, 'equipment')
  await expect(page.getByText('力量 3')).toBeVisible()
  await expect(page.getByText('升级次数 0')).toBeVisible()
  await nav(page, 'progress')
  await expect(page.getByText('108', { exact: true })).toBeVisible()
})

test('expired sessions remove private data on a trailing-slash player route', async ({ page }) => {
  const state = sessions.get(page)!
  await enter(page)
  await page.goto('/#/portal/me/')
  await expect(page.getByText('100000000', { exact: true })).toBeVisible()
  state.expire = true
  await nav(page, 'inventory')
  await expect(byId(page, 'player-login')).toBeVisible()
  await expect(byId(page, 'live-center')).toHaveCount(0)
  expect(await page.evaluate(() => sessionStorage.getItem('bd.portal.session'))).toBeNull()
})

test('CDK validation, declined confirmation, retry identity, gift, exchange and membership', async ({ page }) => {
  const state = sessions.get(page)!
  await enter(page)
  await nav(page, 'cdk')
  const input = page.getByPlaceholder('输入 20 位兑换码').or(page.getByRole('textbox', { name: '输入 20 位兑换码' }))
  await input.fill('oops')
  await byId(page, 'redeem').click()
  await expect(page.getByRole('alert')).toContainText('兑换码应为')
  await input.fill(sampleCode.toLowerCase())
  await byId(page, 'redeem').click()
  await page.getByRole('dialog').getByText('返回', { exact: true }).click()
  expect(state.submissions).toHaveLength(0)
  await byId(page, 'redeem').click()
  state.timeout = true
  await byId(page, 'place-order').click()
  await expect(page.getByRole('alert')).toContainText('暂时无法确认结果')
  expect(await page.evaluate(() => JSON.stringify(sessionStorage))).not.toContain(sampleCode)
  await byId(page, 'place-order').click()
  await expect(byId(page, 'order-no')).toHaveText('T-083')
  expect(state.submissions[0].idempotencyKey).toMatch(/^[0-9a-f-]{36}$/)
  expect(state.submissions[1]).toEqual(state.submissions[0])
  expect(state.submissions[1].code).toEqual(sampleCode)
  await byId(page, 'receipt-close').click()
  for (const [tab, id] of [['gift', 1], ['exchange', 2], ['member', 3]] as const) {
    await nav(page, tab)
    await byId(page, 'buy-' + id).click()
    await byId(page, 'place-order').click()
    await expect(byId(page, 'order-no')).toHaveText('T-083')
    expect(state.submissions.at(-1)).toEqual({ characterId: 11, productId: id, version: 4, idempotencyKey: expect.any(String) })
    await byId(page, 'receipt-close').click()
  }
})

test('runtime, missing and malformed codes preserve the same order key across reloads', async ({ page }) => {
  const state = sessions.get(page)!
  state.uncertain = [{ code: 40000 }, {}, { code: '20000' }]
  await enter(page)
  await nav(page, 'charge')
  await byId(page, 'buy-4').click()
  for (let i = 0; i < 3; i++) {
    await byId(page, 'place-order').click()
    await expect(page.getByRole('alert')).toContainText('暂时无法确认结果')
    await expect(byId(page, 'place-order')).toBeEnabled()
    expect(state.submissions).toHaveLength(i + 1)
    expect(state.submissions[i]).toEqual(state.submissions[0])
    if (i === 0) {
      await page.reload()
      await nav(page, 'charge')
      await byId(page, 'buy-4').click()
      await expect(page.getByRole('dialog')).toContainText('上次提交结果待确认')
    }
  }
  await byId(page, 'place-order').click()
  await expect(byId(page, 'order-no')).toHaveText('T-083')
  expect(state.submissions[3]).toEqual(state.submissions[0])
  expect(await page.evaluate(() => Object.keys(sessionStorage).some(key => key.startsWith('bd.portal.retry.')))).toBe(false)
})

test('offline top-up, cancel, reviewed delivery and per-character history on narrow screens', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const state = sessions.get(page)!
  await enter(page)
  await nav(page, 'charge')
  await expect(page.getByText('12.34 元')).toBeVisible()
  await byId(page, 'buy-4').click()
  await expect(page.getByRole('dialog')).toContainText('两名管理员复核')
  await byId(page, 'place-order').click()
  await expect(byId(page, 'order-no')).toHaveText('T-083')
  await byId(page, 'receipt-history').click()
  await expect(byId(page, 'player-order')).toContainText('待线下付款')
  await page.getByRole('button', { name: '取消申请' }).click()
  await byId(page, 'place-order').click()
  await byId(page, 'receipt-close').click()
  await expect(byId(page, 'player-order')).toContainText('已取消')
  state.orders[0].status = 'PENDING_DELIVERY'
  await page.getByRole('button', { name: '刷新' }).click()
  await page.getByRole('button', { name: '申请发放' }).click()
  await byId(page, 'place-order').click()
  await byId(page, 'receipt-close').click()
  await expect(byId(page, 'player-order')).toContainText('已发放')
  await byId(page, 'character').click()
  await page.getByRole('option', { name: /橡果/ }).click()
  await expect(page.getByText('当前角色暂无订单。')).toBeVisible()
  expect(await page.evaluate(() => document.body.scrollWidth <= innerWidth)).toBe(true)
})
