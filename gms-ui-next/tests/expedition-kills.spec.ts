import { expect, test, type Page } from '@playwright/test'

async function openKills(page: Page) {
  const queries: Record<string, unknown>[] = []
  const unexpected: string[] = []
  page.on('pageerror', error => unexpected.push(error.message))
  await page.clock.setFixedTime(new Date('2026-06-15T12:00:00Z'))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session', 'expedition-test'))
  const boss = {
    expeditionType: 'VONBON', bossName: '半半', bossMobId: 8910100, worldId: 0, channelId: 1,
    killAt: '2026-06-18T23:59:59.999', durationMs: 91578,
    leaderName: '队长甲', killerName: '尾刀乙', mvpName: '队长甲', mvpCid: 11,
    totalDamage: 2100000000, mvpDamage: 1470000000, participantCount: 3, partyMemberCount: 2,
    damageDetail: JSON.stringify([
      { cid: 11, name: '队长甲', damage: 1470000000, ratio: 70, isMvp: true, inParty: true },
      { cid: 33, name: '离场丙', damage: 105000000, ratio: 5, isMvp: false, inParty: false },
      { cid: 22, name: '尾刀乙', damage: 525000000, ratio: 25, isMvp: false, inParty: true },
    ]),
  }
  await page.route(url => url.pathname.startsWith('/api/'), route => {
    const req = route.request()
    const path = new URL(req.url()).pathname.slice(4)
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (path.startsWith('/game-assets/')) return route.fulfill({ status: 404 })
    if (path === '/account/v1/info') return ok({
      id: 1, name: 'staff', webadmin: 1, permissions: ['*:*:*'], menus: ['/dashboard/workplace', '/game/expeditionBoss'],
    })
    if (path === '/server/v1/version') return ok('083')
    if (path === '/server/v1/online') return ok(true)
    if (path === '/expeditionBoss/v1/getTypes') return ok([{ type: 'VONBON', nameZh: '半半', group: 'BOSS', dailyLimit: 1 }])
    if (path === '/expeditionBoss/v1/getMissingBosses') return ok([])
    if (path === '/expeditionBoss/v1/getKillLog' && req.method() === 'POST') {
      const filter = req.postDataJSON().data
      queries.push(filter)
      const at = boss.killAt.replace('T', ' ')
      return ok((filter.from && at < filter.from) || (filter.to && at > filter.to + '.999') ? [] : [boss])
    }
    unexpected.push(req.method() + ' ' + path)
    return route.fulfill({ status: 404 })
  })

  await page.goto('/#/game/expeditionBoss')
  await page.getByRole('tab', { name: '击杀记录' }).click()
  const list = page.locator('.el-table')
  await expect(list).toContainText('00:01:31.578')
  await expect(list).toContainText('半半 · VONBON')
  expect(queries).toEqual([{ offset: 0, limit: 30 }])
  return { queries, unexpected, list, search: page.getByRole('button', { name: '查询', exact: true }) }
}

test('expedition kills include the last second by default and keep explicit times', async ({ page }) => {
  const { queries, unexpected, list, search } = await openKills(page)
  await page.getByRole('combobox', { name: '远征类型' }).click()
  await page.getByRole('option', { name: '半半 · VONBON' }).click()
  const start = page.getByRole('combobox', { name: '起始时间', exact: true })
  const end = page.getByRole('combobox', { name: '结束时间', exact: true })
  await start.click()
  const calendar = page.locator('.el-date-range-picker:visible')
  const day = calendar.locator('.el-date-table').first().getByText('18', { exact: true })
  await day.click()
  await day.click()
  await calendar.getByRole('button', { name: '确定' }).click()
  await expect(start).toHaveValue('2026-06-18 00:00:00')
  await expect(end).toHaveValue('2026-06-18 23:59:59')
  await search.click()
  const expected = { offset: 0, limit: 30, expeditionType: 'VONBON', from: '2026-06-18 00:00:00', to: '2026-06-18 23:59:59' }
  await expect.poll(() => queries[1]).toEqual(expected)
  await list.locator('.el-table__expand-icon').click()
  const details = list.locator('.participants')
  const leader = details.locator('div').filter({ hasText: '队长甲 #11' })
  const killer = details.locator('div').filter({ hasText: '尾刀乙 #22' })
  await expect(leader).toContainText('70%')
  await expect(leader.getByText('MVP', { exact: true })).toBeVisible()
  await expect(killer).toContainText('25%')
  await expect(killer).not.toContainText('MVP')
  await expect(list.locator('thead')).toContainText('伤害记录人数')
  await expect(list.locator('thead')).toContainText('击杀时在场')
  await expect(details.getByText(/击杀时在场/)).toHaveCount(2)
  await expect(details.locator('div').filter({ hasText: '离场丙 #33' })).toContainText('击杀时不在场')
  await expect(details).not.toContainText('队内')
  const scroll = list.locator('.el-table__body-wrapper .el-scrollbar__wrap').first()
  await scroll.evaluate(node => { node.scrollLeft = node.scrollWidth })
  await expect(leader).toBeInViewport()
  await expect(details.locator('small')).toContainText('早期记录')

  await end.fill('2026-06-18 18:05:03')
  await end.press('Enter')
  await search.click()
  await expect.poll(() => queries[2]).toEqual({ ...expected, to: '2026-06-18 18:05:03' })
  await expect(list.locator('.el-table__empty-text')).toHaveText('本服暂无符合条件的远征通关记录')
  await page.getByRole('button', { name: '重置', exact: true }).click()
  await expect(list).toContainText('00:01:31.578')
  await expect(end).toHaveValue('')
  expect(queries[3]).toEqual({ offset: 0, limit: 30 })
  expect(unexpected).toEqual([])
})

test('failed and expired queries do not masquerade as empty kill lists', async ({ page }) => {
  const { list, search, unexpected } = await openKills(page)
  const endpoint = '**/api/expeditionBoss/v1/getKillLog'
  const alert = page.locator('.world-ops .el-alert')
  await page.route(endpoint, route => route.fulfill({ status: 503, json: { code: 50000 } }), { times: 1 })
  await search.click()
  await expect(alert).toHaveText('查询失败，请重试')
  await expect(list).toHaveCount(0)
  await expect(page.locator('.world-ops .pager')).toHaveCount(0)

  // Some errors carry the session message in a business response, without a 401 redirect.
  const expired = '登录已过期，请重新登录'
  await page.route(endpoint, route => route.fulfill({ json: { code: 50000, message: expired } }), { times: 1 })
  await search.click()
  await expect(alert).toHaveText(expired)
  await expect(list).toHaveCount(0)

  await search.click()
  await expect(list).toContainText('00:01:31.578')
  await expect(alert).toHaveCount(0)
  await expect(page.locator('.world-ops .pager')).toBeVisible()
  expect(unexpected).toEqual([])
})
