import { expect, test, type Page } from '@playwright/test'

type ResponseMode = 'success' | 'conflict' | 'wrong-row'
const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true })
const listPath = '/api/command/v1/getCommandListFromDB'
const savePath = '/api/command/v1/updateCommand'

async function openCommands(page: Page, root = true, mode: ResponseMode = 'success') {
  const row = { id: 42, syntax: 'warp', clazz: 'WarpCommand', description: '切换地图', level: 2, defaultLevel: 2, enabled: true }
  const writes: unknown[] = []
  const unexpected: string[] = []
  let release!: () => void
  const wait = new Promise<void>(resolve => { release = resolve })
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (path === '/api/auth/v1/login') return ok({ token: 'command-test' })
    if (req.headers().authorization !== 'Bearer command-test') unexpected.push('missing authentication')
    if (path === '/api/account/v1/info') return ok({
      name: 'operator', id: 7, webadmin: 1, menus: ['/dashboard/workplace', '/game/commandInfo'],
      permissions: root ? ['*:*:*'] : ['game:command:list', 'game:command:edit']
    })
    if (path === listPath && req.method() === 'POST') return ok({ records: [row], totalRow: 1 })
    if (path === savePath && req.method() === 'POST') {
      const body = req.postDataJSON()
      writes.push(body.data)
      if (!/^[a-f0-9-]{36}$/.test(body.requestId)) unexpected.push('missing request ID')
      await wait
      if (mode === 'conflict') {
        row.level = 5
        return route.fulfill({ json: { code: 50000, message: '指令已变化' } })
      }
      if (mode === 'wrong-row') return ok({ ...row, id: 999, level: body.data.level, enabled: body.data.enabled })
      row.level = body.data.level
      row.enabled = body.data.enabled
      return ok(row)
    }
    unexpected.push(req.method() + ' ' + path)
    return route.abort()
  })
  await page.goto('/#/game/commandInfo')
  await page.locator('#username').fill('operator')
  await page.locator('#password').fill('command-test-password')
  await button(page, '登录').click()
  await expect(page.getByText('切换地图', { exact: true })).toBeVisible()
  return { writes, unexpected, release }
}

test('an ordinary game operator cannot edit commands, even with a stale edit grant', async ({ page }) => {
  const state = await openCommands(page, false)
  await expect(button(page, '编辑')).toHaveCount(0)
  expect(state.writes).toEqual([])
  expect(state.unexpected).toEqual([])
})

test('root reviews access changes and applies a single guarded command update', async ({ page }) => {
  const state = await openCommands(page)
  await button(page, '编辑').click()
  const dialog = page.getByRole('dialog')
  await expect(dialog).toContainText('WarpCommand')
  await expect(dialog.locator('textarea')).toHaveCount(0)
  await expect(button(page, '核对变更')).toBeDisabled()
  await page.getByTestId('command-level').click()
  await page.getByRole('option', { name: '0', exact: true }).click()
  await button(page, '核对变更').click()
  await expect(dialog).toContainText('2 → 0')
  await expect(dialog).toContainText('向普通玩家开放')
  const save = button(page, '确认生效')
  await expect(save).toBeDisabled()
  await dialog.locator('label.el-checkbox').click()
  await expect(dialog.getByRole('checkbox')).toBeChecked()
  await button(page, '返回').click()
  await button(page, '核对变更').click()
  await expect(save).toBeDisabled()
  await dialog.locator('label.el-checkbox').click()
  await expect(dialog.getByRole('checkbox')).toBeChecked()
  expect(state.writes).toEqual([])
  try {
    await save.click()
    await expect.poll(() => state.writes.length).toBe(1)
    await expect(save).toBeDisabled()
    expect(state.writes).toEqual([{ id: 42, syntax: 'warp', clazz: 'WarpCommand', defaultLevel: 2,
      expectedLevel: 2, expectedEnabled: true, level: 0, enabled: true }])
  } finally {
    state.release()
  }
  await expect(dialog).toHaveCount(0)
  await expect(page.getByText('指令配置已生效')).toBeVisible()
  await expect(page.locator('.el-table__body').getByText('0', { exact: true })).toBeVisible()
  expect(state.unexpected).toEqual([])
})

test('cancelling disable sends nothing, a fresh confirmation preserves the previous level', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 740 })
  const state = await openCommands(page)
  state.release()
  for (const action of ['取消', '确认生效']) {
    await button(page, '编辑').click()
    const dialog = page.getByRole('dialog')
    await dialog.locator('.el-switch').click()
    await button(page, '核对变更').click()
    await expect(dialog).toContainText('启用 → 停用')
    expect(state.writes).toEqual([])
    await button(page, action).click()
    await expect(dialog).toHaveCount(0)
  }
  await expect(page.locator('.el-table__body').getByText('停用', { exact: true })).toBeVisible()
  expect(state.writes).toEqual([expect.objectContaining({ enabled: false, level: 2, expectedLevel: 2, expectedEnabled: true })])
  expect(state.unexpected).toEqual([])
})

for (const mode of ['conflict', 'wrong-row'] as const) {
  test('uncertain edit does not claim success or retry automatically: ' + mode, async ({ page }) => {
    const state = await openCommands(page, true, mode)
    state.release()
    await button(page, '编辑').click()
    await page.getByRole('dialog').locator('.el-switch').click()
    await button(page, '核对变更').click()
    const reload = page.waitForRequest(url => new URL(url.url()).pathname === listPath)
    await button(page, '确认生效').click()
    await reload
    await expect(page.getByText('未确认保存结果。请核对最新配置后再操作。')).toBeVisible()
    await expect(page.getByText('指令配置已生效')).toHaveCount(0)
    await expect(page.locator('.el-table__body').getByText('启用', { exact: true })).toBeVisible()
    if (mode === 'conflict') await expect(page.locator('.el-table__body').getByText('5', { exact: true })).toBeVisible()
    expect(state.writes).toHaveLength(1)
    expect(state.unexpected).toEqual([])
  })
}
