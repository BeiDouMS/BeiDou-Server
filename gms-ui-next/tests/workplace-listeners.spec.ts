import { expect, test, type Page } from '@playwright/test'

const root = '/api/server/v1/listeners'
const running = { state: 'RUNNING', revision: 'a', active: 3, total: 3 }
const stopped = { state: 'STOPPED', revision: 'b', active: 0, total: 3 }
const scheduled = { state: 'SCHEDULED', deadline: 0, remainingSeconds: 300, noticeFailed: false, auditFailed: false }
type Snapshot = typeof running & { countdown?: typeof scheduled }

async function open(page: Page, owner = true) {
  const writes: { path: string, body: unknown }[] = []
  const unexpected: string[] = []
  const state = { current: running as Snapshot, reject: false, wait: Promise.resolve(), reads: 0 }
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'fixture-listeners'))
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (path === '/api/account/v1/info') {
      return ok({ id: 7, name: 'staff', webadmin: 1, permissions: owner ? ['*:*:*'] : [],
        menus: ['/dashboard/workplace'] })
    }
    if (path === '/api/server/v1/version') return ok('fixture')
    if (path === '/api/server/v1/online') return ok(true)
    if (path === root && req.method() === 'GET') {
      state.reads++
      return ok(state.current)
    }
    if (['/start', '/stop', '/schedule', '/cancel'].some(action => path === root + action) && req.method() === 'POST') {
      writes.push({ path, body: req.postDataJSON() })
      await state.wait
      if (state.reject) return route.fulfill({ json: { code: 409, message: 'stale' } })
      if (path.endsWith('/schedule')) {
        state.current = { ...running, revision: 'd', countdown: { ...scheduled, deadline: Date.now() + 300000 } }
      } else if (path.endsWith('/cancel')) {
        state.current = { ...running, revision: 'e', countdown: { ...scheduled, state: 'CANCELLED', remainingSeconds: 0 } }
      } else state.current = path.endsWith('/stop') ? stopped : { ...running, revision: 'c' }
      return ok(state.current)
    }
    unexpected.push(req.method() + ' ' + path)
    return route.abort()
  })
  await page.goto('/#/dashboard/workplace')
  const trigger = page.getByTestId('game-listeners')
  await expect(trigger).toBeVisible()
  expect(state.reads).toBe(0)
  await trigger.click()
  const dialog = page.getByRole('dialog', { name: '游戏登录与频道监听' })
  await expect(dialog).toContainText('监听端口 3 / 3')
  return { state, writes, unexpected, dialog, button: (name: string) => dialog.getByRole('button', { name, exact: true }) }
}

test('工作台区分世界和监听，取消不发请求，确认只提交一次且可恢复', async ({ page }) => {
  const { state, writes, unexpected, dialog, button } = await open(page)
  await expect(dialog).toContainText('已建立的连接不会被主动断开')
  await expect(dialog).toContainText('正在换线的玩家可能掉线')
  await button('停止游戏服').click()
  await expect(dialog.getByRole('alert')).toContainText('立即停止')
  await expect(button('确认停止')).toBeDisabled()
  await dialog.getByRole('checkbox').check()
  await button('取消').click()
  expect(writes).toEqual([])
  await button('停止游戏服').click()
  await expect(button('确认停止')).toBeDisabled()
  await dialog.getByRole('checkbox').check()
  let release!: () => void
  state.wait = new Promise<void>(resolve => { release = resolve })
  try {
    await button('确认停止').click()
    await expect.poll(() => writes.length).toBe(1)
    await expect(button('取消')).toBeDisabled()
    await page.keyboard.press('Escape')
    await expect(dialog).toBeVisible()
    await expect(dialog).toContainText('正在切换')
  } finally {
    release()
  }
  await expect(dialog).toContainText('监听端口 0 / 3')
  await expect(dialog).toContainText('所有游戏监听已停止')
  await expect(page.locator('.workplace .state')).toContainText('运行中')
  await button('启动游戏服').click()
  await button('确认启动').click()
  await expect(dialog).toContainText('所有游戏监听已启动')
  const requestId = expect.stringMatching(/^[0-9a-f-]{36}$/)
  expect(writes).toEqual([
    { path: root + '/stop', body: { requestId, data: { revision: 'a' } } },
    { path: root + '/start', body: { requestId, data: { revision: 'b' } } }
  ])
  expect(unexpected).toEqual([])
})

test('状态冲突后清除旧快照，重新核验后允许修复部分失败', async ({ page }) => {
  const { state, writes, button, dialog } = await open(page)
  state.reject = true
  await button('停止游戏服').click()
  await dialog.getByRole('checkbox').check()
  await button('确认停止').click()
  await expect(dialog).toContainText('操作未获确认')
  await expect(button('停止游戏服')).toHaveCount(0)
  await expect(button('启动游戏服')).toHaveCount(0)
  state.current = { ...running, state: 'PARTIAL', active: 1, revision: 'd' }
  await button('刷新状态').click()
  await expect(dialog).toContainText('仅部分端口监听中')
  await expect(button('停止游戏服')).toBeVisible()
  await expect(button('启动游戏服')).toBeVisible()
  state.current = { ...running, state: 'UNAVAILABLE' }
  await button('刷新状态').click()
  await expect(dialog).toContainText('游戏世界或频道未就绪')
  await expect(button('停止游戏服')).toHaveCount(0)
  await expect(button('启动游戏服')).toHaveCount(0)
  expect(writes).toHaveLength(1)
})

test('普通游戏管理员可查监听状态，窄屏下无写入入口', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 760 })
  const { state, writes, button, dialog } = await open(page, false)
  await expect(dialog).toContainText('当前角色仅可查看')
  await expect(button('停止游戏服')).toHaveCount(0)
  await expect(button('启动游戏服')).toHaveCount(0)
  await expect(button('预约暂停')).toHaveCount(0)
  state.current = { ...running, countdown: scheduled }
  await button('刷新状态').click()
  await expect(dialog).toContainText('距暂停接入')
  await expect(button('撤销预约')).toHaveCount(0)
  expect(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true)
  expect(writes).toEqual([])
})

test('预约仅在确认后写入，关窗不撤销，撤销需当前版本且不能直接停止', async ({ page }) => {
  const { writes, unexpected, button, dialog } = await open(page)
  await button('预约暂停').click()
  await expect(dialog).toContainText('立即通知在线玩家')
  await expect(button('确认预约')).toBeDisabled()
  await expect(dialog.getByRole('spinbutton')).toHaveValue('5')
  await dialog.getByRole('checkbox').check()
  await button('确认预约').click()
  await expect(dialog).toContainText('距暂停接入')
  await expect(button('停止游戏服')).toHaveCount(0)
  await expect(button('预约暂停')).toHaveCount(0)
  await button('关闭').click()
  await expect(dialog).toBeHidden()
  await page.getByTestId('game-listeners').click()
  await button('撤销预约').click()
  await button('取消').click()
  expect(writes).toHaveLength(1)
  await button('撤销预约').click()
  await button('确认撤销').click()
  await expect(dialog).toContainText('已撤销暂停预约')
  await expect(button('停止游戏服')).toBeVisible()
  const requestId = expect.stringMatching(/^[0-9a-f-]{36}$/)
  expect(writes).toEqual([
    { path: root + '/schedule', body: { requestId, data: { revision: 'a', minutes: 5 } } },
    { path: root + '/cancel', body: { requestId, data: { revision: 'd' } } }
  ])
  expect(unexpected).toEqual([])
})

test('倒计时归零只核对服务端结果，同时提示通知与审计异常', async ({ page }) => {
  const { state, writes, unexpected, button, dialog } = await open(page)
  state.current = { ...running, countdown: { ...scheduled, remainingSeconds: 1 } }
  await button('刷新状态').click()
  await expect(dialog).toContainText('距暂停接入')
  state.current = { ...stopped,
    countdown: { ...scheduled, state: 'COMPLETED', remainingSeconds: 0, noticeFailed: true, auditFailed: true }
  }
  await expect(dialog).toContainText('已按预约暂停接入')
  await expect(dialog).toContainText('部分玩家可能未收到通知')
  await expect(dialog).toContainText('执行结果未能写回审计记录')
  await expect(button('启动游戏服')).toBeVisible()
  await expect(button('撤销预约')).toHaveCount(0)
  expect(writes).toEqual([])
  expect(unexpected).toEqual([])
})
