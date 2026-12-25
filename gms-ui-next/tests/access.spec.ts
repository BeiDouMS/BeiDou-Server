import { expect, test, type Page } from '@playwright/test'

const home = '/dashboard/workplace'
const base = '/api/management/v1/access'
const problems = new WeakMap<Page, string[]>()
const dialog = (page: Page) => page.getByRole('dialog')
const press = (page: Page, id: string) => page.getByTestId('access-' + id).click()

async function fixture(page: Page, root = true) {
  const issues: string[] = []
  const calls: string[] = []
  problems.set(page, issues)
  page.on('pageerror', e => issues.push(e.message))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'access-e2e'))
  await page.route(url => url.pathname.startsWith('/api/'), route => {
    const req = route.request()
    const url = new URL(req.url())
    calls.push(url.pathname)
    if (req.headers().authorization !== 'Bearer access-e2e') issues.push('Missing admin bearer')
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (url.pathname === '/api/account/v1/info') return ok({
      id: 1, name: 'owner', webadmin: 1, permissions: root ? ['*:*:*'] : ['system:audit:list'],
      menus: root ? [] : [home, '/system/audit']
    })
    if (url.pathname === '/api/server/v1/online') return ok(true)
    if (url.pathname === '/api/server/v1/version') return ok('demo')
    if (url.pathname === base + '/directory') return ok({
      permissions: ['game:account:list', 'game:account:add', 'game:character:query', 'system:audit:list',
        'game:cdk:list', 'game:cdk:codes', 'game:cdk:export', 'game:inventory:list', 'game:equipment:edit', 'game:weather:list', 'game:weather:publish'],
      roles: [
        { roleKey: 'root', roleName: '管理员', revision: 1, grantsCsv: '' },
        { roleKey: 'viewer', roleName: '查阅', revision: 6, grantsCsv: 'game:account:list' }
      ],
      staff: [
        { id: 1, name: 'owner', webadmin: 1, rolesCsv: 'root' },
        { id: 2, name: 'owner2', webadmin: 1, rolesCsv: 'root' },
        { id: 3, name: 'reader', webadmin: 1, rolesCsv: 'viewer' }
      ]
    })
    if (url.pathname === base + '/audit') {
      const actor = url.searchParams.get('actor') || 'owner'
      return ok({ totalRow: 26, records: [{ id: Number(url.searchParams.get('page')), actor,
        permissionKey: 'system:user:assign', operation: 'account/3', resultCode: 20000, occurredAt: '2026-12-25T09:00:00Z' }] })
    }
    if (req.method() === 'POST' && [base + '/roles', base + '/assign'].includes(url.pathname)) {
      if (!req.postDataJSON().requestId) issues.push('Missing requestId')
      return ok(true)
    }
    issues.push(req.method() + ' ' + url.pathname)
    return route.abort()
  })
  return calls
}
test.afterEach(({ page }) => { expect(problems.get(page)).toEqual([]) })

test('role filtering preserves offscreen permissions and adds action dependencies', async ({ page }) => {
  await fixture(page)
  await page.goto('/#/system/access')
  await page.getByRole('button', { name: '编辑权限' }).click()
  await dialog(page).locator('#grant-filter').fill('天气管理')
  await dialog(page).getByText('天气管理 · 发布与执行', { exact: true }).click()
  await dialog(page).locator('#grant-filter').fill('game:account')
  await expect(dialog(page)).toContainText('已选 3 项')
  await press(page, 'review')
  const save = page.waitForRequest('**/access/roles')
  await press(page, 'confirm')
  expect((await save).postDataJSON().data.permissions.sort()).toEqual(['game:account:list', 'game:weather:list', 'game:weather:publish'])
})

test('roles enforce list dependencies and optimistic revision checks', async ({ page }) => {
  const calls = await fixture(page)
  await page.goto('/#/system/access')
  await page.getByRole('button', { name: '编辑权限' }).click()
  await expect(dialog(page).locator('#role-key')).toBeDisabled()
  await dialog(page).getByText('新增账号', { exact: true }).click()
  await press(page, 'review')
  await expect(dialog(page)).toContainText('变更后')
  expect(calls).not.toContain(base + '/roles')
  const save = page.waitForRequest('**/access/roles')
  await press(page, 'confirm')
  expect((await save).postDataJSON().data).toEqual({
    roleKey: 'viewer', roleName: '查阅', revision: 6, permissions: ['game:account:list', 'game:account:add']
  })
  await expect(dialog(page)).not.toBeVisible()
  await press(page, 'add')
  await dialog(page).locator('#role-key').fill('root')
  await dialog(page).locator('#role-name').fill('测试')
  await expect(page.getByTestId('access-review')).toBeDisabled()
  await dialog(page).locator('#role-key').fill('helper')
  await dialog(page).getByText('查询账号下的角色').click()
  await expect(dialog(page).getByRole('checkbox', { name: '查看账号' })).toBeChecked()
  await expect(dialog(page).getByRole('checkbox', { name: '查看账号' })).toBeDisabled()
  await dialog(page).getByText('导出卡密', { exact: true }).click()
  await dialog(page).getByText('维护装备属性', { exact: true }).click()
  for (const name of ['查询 CDK 批次', '查看卡密明文', '查询背包与装备']) {
    const dependency = dialog(page).getByRole('checkbox', { name })
    await expect(dependency).toBeChecked()
    await expect(dependency).toBeDisabled()
  }
})

test('staff reassignment protects owner accounts, reviews revocation and submits prior roles', async ({ page }) => {
  await fixture(page)
  await page.goto('/#/system/access')
  await page.getByRole('tab', { name: '管理员账号' }).click()
  const edit = page.getByRole('button', { name: '分配角色', exact: true })
  await expect(edit).toHaveCount(1)
  await edit.click()
  await dialog(page).getByText('查阅 (viewer)').click()
  await press(page, 'review')
  await expect(dialog(page)).toContainText('关闭后台访问')
  const assign = page.waitForRequest('**/access/assign')
  await press(page, 'confirm')
  expect((await assign).postDataJSON().data).toEqual({ name: 'reader', previous: ['viewer'], roles: [] })
  await expect(dialog(page)).not.toBeVisible()
  await press(page, 'add')
  await dialog(page).locator('#role-name').fill('owner')
  await dialog(page).getByText('查阅 (viewer)').click()
  await expect(page.getByTestId('access-review')).toBeDisabled()
})

test('auditor cannot open access directory and keeps actor filter while paging', async ({ page }) => {
  const calls = await fixture(page, false)
  await page.goto('/#/system/access')
  await expect(page).toHaveURL(/workplace$/)
  expect(calls).not.toContain(base + '/directory')
  await page.goto('/#/system/audit')
  await expect(page.getByText('account/3')).toBeVisible()
  await page.locator('#audit-actor').fill('reviewer')
  await page.getByTestId('audit-permission').click()
  await page.getByRole('option', { name: '导出卡密', exact: true }).click()
  await page.getByTestId('audit-result').click()
  await page.getByRole('option', { name: '拒绝', exact: true }).click()
  await page.getByRole('button', { name: '查询', exact: true }).click()
  await expect(page.getByText('reviewer', { exact: true })).toBeVisible()
  const second = page.waitForRequest(r => r.url().includes('/audit?') && r.url().includes('page=2'))
  await page.locator('.el-pager li').filter({ hasText: /^2$/ }).click()
  const filters = new URL((await second).url()).searchParams
  expect(filters.get('actor')).toBe('reviewer')
  expect(filters.get('permission')).toBe('game:cdk:export')
  expect(filters.get('result')).toBe('rejected')
})
