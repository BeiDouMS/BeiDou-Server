import { expect, test } from '@playwright/test'

test('role saves wait for the correct tree and select nested grants without parent linkage', async ({ page }) => {
  let resume!: () => void
  const ready = new Promise<void>(done => { resume = done })
  const row = { roleId: 2, roleName: '示例', roleKey: 'operator', roleSort: 2, status: '0', menuCheckStrictly: false }
  const saves: number[][] = []
  await page.route(url => url.pathname.startsWith('/dev-api/'), async route => {
    const request = route.request()
    const path = new URL(request.url()).pathname.slice('/dev-api'.length)
    const send = (extra: object) => route.fulfill({ json: { code: 200, ...extra } })
    if (path === '/getInfo') return send({
      user: { userId: 7, userName: 'staff', nickName: '测试员', avatar: '' },
      roles: ['employee'], permissions: ['system:role:edit', 'system:role:list']
    })
    if (path === '/getRouters') return send({ data: [
      { path: '/system', name: 'System', component: 'Layout', meta: { title: '系统管理' }, children: [
        { path: 'role', name: 'Role', component: 'system/role/index', meta: { title: '角色管理' } }
      ] }
    ] })
    if (path === '/system/role/list') return send({ rows: [row], total: 1 })
    if (path === '/system/role/2') return send({ data: row })
    if (path === '/system/menu/roleMenuTreeselect/2') {
      await ready
      return send({ checkedKeys: [3, 4], menus: [{ id: 1, label: '管理', children: [
        { id: 2, label: '设置' }, { id: 3, label: '查看' },
        { id: 4, label: '保留', disabled: true }, { id: 5, label: '停用', disabled: true }
      ] }] })
    }
    if (path === '/system/role' && request.method() === 'PUT') {
      saves.push(request.postDataJSON().menuIds)
      return send({})
    }
    return send({ data: [] })
  })
  await page.addInitScript(() => sessionStorage.setItem('bd.ruoyi.session', 'operator-test'))
  await page.goto('/system/role')
  await page.locator('.el-table__body-wrapper tbody tr .el-button').first().click()
  const dialog = page.getByRole('dialog', { name: '修改角色' })
  const save = dialog.locator('.dialog-footer .el-button--primary')
  await expect(save).toBeDisabled()
  resume()
  await expect(save).toBeEnabled()
  await dialog.getByText('全选/全不选').click()
  await save.click()
  await expect.poll(() => saves.length).toBe(1)
  expect(saves[0].sort()).toEqual([1, 2, 3, 4])
})
