import { expect, test, type Locator, type Page } from '@playwright/test'

const orderPath = '/commerce/orders/TEST083'
const instant = '2026-12-25T10:00:00Z'
const panel = (page: Page) => page.locator('.page-panel.ops')
const dialog = (page: Page) => page.locator('.ops-dialog:visible')
const button = (parent: Locator, name: string) => parent.getByRole('button', { name, exact: true })
const failures = new WeakMap<Page, string[]>()

async function number(input: Locator, value: string) {
  await input.fill(value)
  await input.blur()
}

async function confirm(page: Page, text: string) {
  const box = page.locator('.el-message-box:visible')
  await expect(box).toContainText(text)
  await box.locator('.el-message-box__btns .el-button--primary').click()
  await expect(box).toHaveCount(0)
}

// Isolate the entire admin transport, including workspace requests after a denied deep link.
async function fixture(page: Page) {
  const issues: string[] = []
  failures.set(page, issues)
  page.on('pageerror', error => issues.push(error.message))
  const state = {
    actor: 1, permissions: ['*:*:*'], menus: [] as string[], historyFailed: false,
    calls: [] as string[], writes: [] as { actor: number, path: string, data: unknown }[],
    order: {
      orderNo: 'TEST083', kind: 'TOPUP', title: '测试充值', accountId: 17, characterId: 83,
      price: 1250, amount: 125, status: 'AWAITING_PAYMENT', createdAt: instant, updatedAt: instant,
      paymentRef: '', receivedBy: null as number | null, reviewedBy: null as number | null
    },
    article: {
      id: 50, version: 4, category: 'guide', locale: 'en-US', title: 'Draft title', body: 'First revision',
      enabled: false, sortOrder: 3, createdBy: 'staff1', updatedBy: 'staff1', updatedAt: instant
    },
    product: {
      id: 13, version: 8, kind: 'TOPUP', title: '测试商品', description: '充值说明',
      price: 900, amount: 90, durationDays: 0, giftBagId: null, enabled: false
    }
  }
  await page.addInitScript(() => {
    if (!sessionStorage.getItem('bd.admin.session')) sessionStorage.setItem('bd.admin.session', 'operations-1')
  })
  await page.route(url => url.pathname.startsWith('/api/'), route => {
    const req = route.request()
    const url = new URL(req.url())
    const path = url.pathname.replace(/^\/api\/management\/v1/, '')
    const method = req.method()
    const { actor, permissions, menus, order, article, product } = state
    const name = 'staff' + actor
    if (req.headers().authorization !== 'Bearer operations-' + actor) issues.push('Wrong bearer ' + path)
    state.calls.push(method + ' ' + path)
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    const deny = () => route.fulfill({ json: { code: 403 } })
    if (method === 'GET') {
      if (path === '/api/account/v1/info') return ok({ id: actor, name, webadmin: 1, permissions, menus })
      if (path === '/api/server/v1/online') return ok(true)
      if (path === '/api/server/v1/version') return ok('083')
      if (path === '/commerce/products') return ok([product])
      if (path === '/content/list' || path === '/commerce/orders') {
        if (url.searchParams.get('page') !== '1' || url.searchParams.get('size') !== '20') issues.push('Paging ' + path)
        return ok({ records: [path === '/content/list' ? article : order], totalRow: 1 })
      }
      if (path === orderPath + '/audit') {
        if (state.historyFailed) return deny()
        return ok([{ actor: 'player:17', action: 'CREATE', detail: '审核记录样本', createdAt: instant }])
      }
      if (path === '/commerce/reconciliation') {
        return ok([{ status: order.status, count: 1, price: order.price, amount: order.amount }])
      }
    }
    if (method === 'POST') {
      const { requestId, data } = req.postDataJSON()
      if (!/^[a-f\d-]{36}$/.test(requestId) || !data) issues.push('Invalid SubmitBody ' + path)
      state.writes.push({ actor, path, data })
      if (path === orderPath + '/receive' && order.status === 'AWAITING_PAYMENT' && actor !== order.accountId) {
        return ok(Object.assign(order, { receivedBy: actor, paymentRef: data.paymentRef, status: 'REVIEW' }))
      }
      if (path === orderPath + '/review' && order.status === 'REVIEW' &&
          actor !== order.accountId && actor !== order.receivedBy) {
        return ok(Object.assign(order, { reviewedBy: actor, status: data.approve ? 'PENDING_DELIVERY' : 'REJECTED' }))
      }
      if (path === orderPath + '/deliver' && order.status === 'PENDING_DELIVERY') {
        return ok(Object.assign(order, { status: 'DELIVERED' }))
      }
      if (path === '/content/save' && !article.enabled && data.version === article.version) {
        return ok(Object.assign(article, data, { updatedBy: name, version: article.version + 1 }))
      }
      if (path === '/content/publish' && data.version === article.version &&
          (!data.enabled || ![article.createdBy, article.updatedBy].includes(name))) {
        return ok(Object.assign(article, { enabled: data.enabled, version: article.version + 1 }))
      }
      if (path === '/commerce/products/publish' && data.version === product.version) {
        return ok(Object.assign(product, data, { version: product.version + 1 }))
      }
    }
    issues.push(method + ' ' + path)
    return deny()
  })
  return state
}

async function switchAdmin(page: Page, state: { actor: number }, id: number) {
  state.actor = id
  await page.evaluate(actor => sessionStorage.setItem('bd.admin.session', 'operations-' + actor), id)
  await page.reload()
}

test.afterEach(({ page }) => { expect(failures.get(page)).toEqual([]) })

test('manual top-up requires exact cents, a distinct reviewer, delivery and matching reconciliation', async ({ page }) => {
  const state = await fixture(page)
  await page.goto('/#/management/orders')
  const main = panel(page)
  const modal = dialog(page)
  await button(main, '登记收款').click()
  await expect(modal).toContainText('审核记录样本')
  await modal.locator('textarea').fill('已查收')
  await modal.locator('input[maxlength="96"]').fill('REF-083')
  await number(modal.locator('.el-input-number input'), '1249')
  await expect(button(modal, '登记收款')).toBeDisabled()
  await number(modal.locator('.el-input-number input'), '1250')
  await button(modal, '登记收款').click()
  await confirm(page, '¥12.50')
  await expect(button(main, '复核')).toBeDisabled()
  await switchAdmin(page, state, 17)
  await expect(button(main, '复核')).toBeDisabled()
  await switchAdmin(page, state, 2)
  await button(main, '复核').click()
  await expect(modal).toContainText('REF-083')
  await modal.locator('textarea').fill('核验无误')
  await expect(button(modal, '财务复核')).toBeDisabled()
  await modal.getByText('凭证核验通过', { exact: true }).click()
  await button(modal, '财务复核').click()
  await confirm(page, 'TEST083')
  await button(main, '发货').click()
  await modal.locator('textarea').fill('已确认离线')
  await button(modal, '确认发货').click()
  await confirm(page, 'TEST083')
  await expect(main).toContainText('已发货')
  await expect(button(main, '发货')).toHaveCount(0)
  await button(main, '充值对账').click()
  const summary = main.locator('.ops-summary')
  await expect(summary).toContainText('¥12.50')
  await expect(summary).toContainText('已发货')
  expect(state.writes).toEqual([
    { actor: 1, path: orderPath + '/receive', data: { price: 1250, paymentRef: 'REF-083', reason: '已查收' } },
    { actor: 2, path: orderPath + '/review', data: { approve: true, reason: '核验无误' } },
    { actor: 2, path: orderPath + '/deliver', data: { reason: '已确认离线' } }
  ])
})

test('order owner and missing audit history prevent receipt, rejection never enables delivery', async ({ page }) => {
  const state = await fixture(page)
  state.order.accountId = 1
  await page.goto('/#/management/orders')
  const main = panel(page)
  const modal = dialog(page)
  await expect(button(main, '登记收款')).toBeDisabled()
  state.historyFailed = true
  await switchAdmin(page, state, 2)
  await button(main, '登记收款').click()
  await expect(modal).toContainText('记录读取失败')
  await expect(button(modal, '登记收款')).toBeDisabled()
  expect(state.writes).toEqual([])
  state.historyFailed = false
  Object.assign(state.order, { status: 'REVIEW', paymentRef: 'REF-084', receivedBy: 3 })
  await page.reload()
  await button(main, '复核').click()
  await modal.getByText('驳回并记录原因', { exact: true }).click()
  await expect(button(modal, '财务复核')).toBeDisabled()
  await modal.locator('textarea').fill('金额不符')
  await button(modal, '财务复核').click()
  await confirm(page, '驳回订单')
  await expect(main).toContainText('已驳回')
  await expect(button(main, '发货')).toHaveCount(0)
  expect(state.writes).toEqual([{ actor: 2, path: orderPath + '/review', data: { approve: false, reason: '金额不符' } }])
})

test('article edits retain language and revision, require another publisher, then allow withdrawal', async ({ page }) => {
  const state = await fixture(page)
  await page.goto('/#/management/content')
  const main = panel(page)
  const modal = dialog(page)
  await button(main, '编辑').click()
  await modal.locator('textarea').fill('Second revision')
  await button(modal, '保存草稿').click()
  await expect(modal).toHaveCount(0)
  await expect(button(main, '发布')).toBeDisabled()
  expect(state.writes[0]).toEqual({ actor: 1, path: '/content/save', data: {
    id: 50, version: 4, title: 'Draft title', body: 'Second revision', category: 'guide', locale: 'en-US', sortOrder: 3
  } })
  await switchAdmin(page, state, 2)
  await button(main, '发布').click()
  await confirm(page, 'Draft title')
  await expect(main).toContainText('已发布')
  await expect(button(main, '编辑')).toHaveCount(0)
  await button(main, '下架').click()
  await confirm(page, 'Draft title')
  await expect(button(main, '编辑')).toBeVisible()
  expect(state.writes.slice(1)).toEqual([
    { actor: 2, path: '/content/publish', data: { id: 50, version: 5, enabled: true } },
    { actor: 2, path: '/content/publish', data: { id: 50, version: 6, enabled: false } }
  ])
})

test('publishing a top-up keeps price in cents and sends the prior product version', async ({ page }) => {
  const state = await fixture(page)
  await page.goto('/#/management/products')
  const main = panel(page)
  const modal = dialog(page)
  await button(main, '编辑').click()
  await number(modal.locator('.el-input-number input').first(), '1250')
  await number(modal.locator('.el-input-number input').last(), '125')
  await modal.locator('.el-switch__core').click()
  await button(modal, '保存商品').click()
  await confirm(page, '¥12.50')
  await expect(main).toContainText('已上架')
  expect(state.writes).toEqual([{ actor: 1, path: '/commerce/products/publish', data: {
    id: 13, version: 8, kind: 'TOPUP', title: '测试商品', description: '充值说明',
    price: 1250, amount: 125, durationDays: 0, giftBagId: null, enabled: true
  } }])
})

test('read-only staff see authorized lists, no approval or money controls, no restricted route fetch', async ({ page }) => {
  const state = await fixture(page)
  state.permissions = ['game:order:list', 'game:content:list']
  state.menus = ['/dashboard/workplace', '/management/orders', '/management/content']
  await page.goto('/#/management/orders')
  const main = panel(page)
  await expect(button(main, '记录')).toBeVisible()
  await expect(button(main, '登记收款')).toHaveCount(0)
  await expect(button(main, '充值对账')).toHaveCount(0)
  await page.goto('/#/management/content')
  await expect(button(main, '查看')).toBeVisible()
  for (const label of ['新建草稿', '编辑', '归档', '发布']) await expect(button(main, label)).toHaveCount(0)
  await page.goto('/#/management/products')
  await expect(page).toHaveURL(/workplace$/)
  expect(state.calls).not.toContain('GET /commerce/products')
  expect(state.writes).toEqual([])
})
