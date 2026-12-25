import { expect, test } from '@playwright/test'

test('玩家中心仅提供角色资料和进度查询，旧物品链接不会进入管理或交易页面', async ({ page }) => {
  const hero = {
    id: 18, name: '雾松', level: 34, world: 0, worldName: '星空', job: 100, jobName: '战士',
    map: 100000000, hp: 800, maxHp: 1000, mp: 200, maxMp: 300, meso: 1200, exp: 3456, fame: 17
  }
  const reads: Record<string, unknown> = {
    '/api/portal/v1/public/articles': [],
    '/api/portal/v1/me': { id: 7, name: 'player' },
    '/api/portal/v1/characters': [hero],
    '/api/portal/v1/characters/18': hero,
    '/api/portal/v1/characters/18/progress': {
      questsCompleted: 89, questsActive: 6, partyVisits: 4, partyCompletions: 2
    }
  }
  const unexpected: string[] = []
  await page.route(url => /^\/(dev-api|api)\//.test(url.pathname), route => {
    const request = route.request()
    const path = new URL(request.url()).pathname
    if (request.method() !== 'GET' || !(path in reads)) {
      unexpected.push(path)
      return route.abort()
    }
    return route.fulfill({ json: { code: 20000, data: reads[path] } })
  })
  await page.addInitScript(() => {
    sessionStorage.setItem('bd.portal.session', JSON.stringify({ token: 'player-fixture', expiresAt: Date.now() + 600000 }))
    sessionStorage.setItem('bd.portal.preview', 'demo')
  })
  for (const path of ['/portal/me/inventory', '/portal/center/equipment']) {
    await page.goto(path)
    await expect(page).toHaveURL('/portal')
    await expect(page.locator('.maple-scene.entrance')).toBeVisible()
  }
  for (const section of ['me', 'center']) {
    await page.goto('/portal/' + section + '?section=inventory')
    await expect(page.getByTestId('nav-profile')).toHaveAttribute('aria-pressed', 'true')
    await expect(page.getByTestId('nav-inventory')).toHaveCount(0)
    await expect(page.getByTestId('nav-equipment')).toHaveCount(0)
    await page.getByTestId('nav-progress').click()
    await expect(page.getByText(section === 'me' ? '89' : '5 / 7', { exact: true })).toBeVisible()
  }
  expect(unexpected).toEqual([])
})
