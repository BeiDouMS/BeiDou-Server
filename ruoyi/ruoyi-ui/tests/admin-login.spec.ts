import { test, expect } from '@playwright/test'

const pixel = 'R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw=='

test('验证码只用一次，分开处理错题、凭据错误及异常登录响应', async ({ page }) => {
  let challenge = 0
  const sent: string[] = []
  await page.route('**/dev-api/captchaImage', route => route.fulfill({
    json: { code: 200, captchaEnabled: true, img: pixel, uuid: String(++challenge) }
  }))
  await page.route('**/dev-api/login', route => {
    sent.push(route.request().postDataJSON().uuid)
    const msg = ['验证码错误', '用户不存在/密码错误'][sent.length - 1]
    return route.fulfill({ json: msg ? { code: 500, msg } : { code: 200 } })
  })
  await page.goto('/login')
  const password = page.locator('.login-form input[type=password]')
  const code = page.getByLabel('验证码', { exact: true })
  const submit = page.locator('.login-form button[type=submit]')
  await page.getByRole('button', { name: '登录帮助' }).click()
  await expect(page.getByRole('dialog')).toContainText('Start-Admin.cmd')
  await expect(page.getByRole('dialog')).toContainText('Show-InitialPassword.cmd')
  await expect(page.getByRole('dialog')).toContainText('Show-InitialPassword.ps1')
  await page.keyboard.press('Escape')
  await page.locator('input[autocomplete=username]').fill('fixture')
  await password.fill('fixture-only')
  await code.fill('1')
  await submit.click()
  await expect(code).toBeFocused()
  await expect(code).toHaveValue('')
  await expect(password).toHaveValue('fixture-only')
  await code.fill('2')
  await submit.click()
  await expect(password).toBeFocused()
  await expect(password).toHaveValue('')
  await expect(page.locator('.login-tip')).toContainText('若依管理员')
  await password.fill('fixture-only')
  await code.fill('3')
  await submit.click()
  await expect(page.locator('.login-tip')).toContainText('检查管理端服务')
  await expect(page).toHaveURL('/login')
  expect(sent).toEqual(['1', '2', '3'])
  expect(await page.evaluate(() => sessionStorage.getItem('bd.ruoyi.session'))).toBeNull()
})

test('验证码接口异常与过期均阻止提交，可手动换题', async ({ page }) => {
  await page.clock.install()
  let attempt = 0
  await page.route('**/dev-api/captchaImage', route => route.fulfill({
    json: ++attempt === 1 ? {} : { code: 200, img: pixel, uuid: String(attempt) }
  }))
  await page.goto('/login')
  const submit = page.locator('.login-form button[type=submit]')
  await expect(page.locator('.login-tip')).toContainText('加载失败')
  await expect(submit).toBeDisabled()
  await page.locator('.auth-code').click()
  await expect(submit).toBeEnabled()
  await page.clock.fastForward(121000)
  await expect(page.locator('.login-tip')).toContainText('已过期')
  await expect(submit).toBeDisabled()
  await page.locator('.auth-code').click()
  await expect(submit).toBeEnabled()
})
