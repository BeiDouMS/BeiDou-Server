import { expect, test, type Page } from '@playwright/test'

type Stub = (data: unknown, requestId: string) => unknown
type Endpoints = Record<string, Stub>
const errors = new WeakMap<Page,string[]>()
const button = (page:Page,name:string) => page.getByRole('button',{ name,exact:true })
const accept = (page:Page) => button(page,'确认执行').click()
const version = 'a'.repeat(64)
const scriptTree: Endpoints = {
  'POST /file/v1/tree': body => {
    const { currentKey } = body as { currentKey: string }
    if (!currentKey) return [{ title: 'scripts-zh-CN', key: '1', isLeaf: false }]
    if (currentKey === '1') return [{ title: 'npc', key: '1-2', isLeaf: false }]
    return [{ title: 'sample.js', key: '1-2-3', isLeaf: true }]
  }
}
async function browse(page: Page) {
  for (const name of ['scripts-zh-CN','npc','sample.js']) await page.locator('.files button').filter({ hasText:name }).click()
}
async function open(page: Page, path: string, endpoints: Endpoints, perms?: string[]) {
  const problems: string[] = []
  const requests: Array<{ key: string; data: unknown }> = []
  errors.set(page,problems)
  page.on('pageerror', e => problems.push(e.message))
  await page.addInitScript(() => sessionStorage.setItem('bd.admin.session','ops-tools-fixture'))
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const req = route.request()
    const url = new URL(req.url()).pathname.slice(4)
    const key = req.method() + ' ' + url
    const ok = (data: unknown) => route.fulfill({ json: { code: 20000, data } })
    if (url.startsWith('/game-assets/')) return route.fulfill({status:404,body:''})
    if (req.headers().authorization !== 'Bearer ops-tools-fixture') problems.push('Missing fixture identity')
    if (key === 'GET /account/v1/info') return ok({ id: 4, name:'fixture', webadmin:1,
      permissions: perms || ['*:*:*'], menus:['/dashboard/workplace',path,'/game/lowCodeScript'] })
    if (key === 'GET /server/v1/version') return ok('v.083')
    if (key === 'GET /server/v1/online') return ok(true)
    if (!endpoints[key]) {
      problems.push('Unexpected endpoint ' + key)
      return route.abort()
    }
    if (key === 'POST /config/v1/importYml') {
      if (!req.headers()['content-type']?.startsWith('multipart/form-data;') ||
          !req.postDataBuffer()?.toString().includes('name="file"; filename="sample.yml"')) problems.push('Invalid multipart data')
      requests.push({ key, data: 'sample.yml' })
      const reply = endpoints[key](undefined,'')
      return reply instanceof Error ? route.abort('timedout') : ok(reply)
    }
    const body = req.method() === 'POST' ? req.postDataJSON() : null
    if (req.method() === 'POST' && (!/^[a-f0-9-]{36}$/.test(body?.requestId) || body?.data == null)) problems.push('Missing SubmitBody ' + key)
    requests.push({ key, data:body?.data })
    const data = endpoints[key](body?.data,body?.requestId)
    if (data instanceof Error) return route.fulfill({ json:{ code: 40000, message: data.message } })
    return ok(data)
  })
  await page.goto('/#' + path)
  await expect(page.locator('.op-tools')).toBeVisible({timeout:15000})
  return (key:string) => requests.filter(r => r.key === key).map(r => r.data)
}
test.afterEach(({ page }) => expect(errors.get(page)).toEqual([]))

const setting = { id:12, configType:'server', configSubType:'Game Mechanics', configCode:'EXAMPLE', configValue:'10', configDesc:'sample', configClazz:'java.lang.Integer' }
const config: Endpoints = {
  'GET /config/v1/getConfigTypeList': () => ({types:['server'],subTypes:['Game Mechanics']}),
  'POST /config/v1/getConfigList': () => ({ totalRow:1, records:[setting] })
}
test('settings read-only permissions do not expose writes or exports', async ({page}) => {
  const calls = await open(page,'/game/config',config,['game:config:list'])
  await expect(page.getByText('EXAMPLE',{exact:true})).toBeVisible()
  for (const name of ['新增配置','编辑','删除','导入 YAML','导出 YAML']) await expect(button(page,name)).toHaveCount(0)
  await page.getByPlaceholder('参数关键字').fill('example')
  await button(page,'查询').click()
  await expect.poll(() => calls('POST /config/v1/getConfigList').at(-1)).toMatchObject({filter:'example',pageNo:1})
})
test('settings require explicit confirmation and preserve rejected edits', async ({page}) => {
  const key = 'POST /config/v1/updateConfig'
  const calls = await open(page,'/game/config',{ ...config, [key]: () => new Error('rejected edit') })
  await button(page,'编辑').click()
  const value = page.getByRole('dialog').locator('textarea').first()
  await value.fill('12')
  await button(page,'保存').click()
  await expect(button(page,'确认执行')).toBeVisible()
  expect(calls(key)).toEqual([])
  await accept(page)
  await expect(page.getByText('rejected edit')).toBeVisible()
  expect(calls(key)).toEqual([{ ...setting, configValue:'12' }])
  await expect(value).toHaveValue('12')
})
for (const lost of [true,false]) {
  test('config import requires restart confirmation and does not requery automatically, lost=' + lost, async ({page}) => {
    const key = 'POST /config/v1/importYml'
    const calls = await open(page,'/game/config',{ ...config, [key]: () => lost ? new Error('lost') : 1 })
    await expect(page.getByText('EXAMPLE',{exact:true})).toBeVisible()
    await page.locator('.op-tools input[type=file]').setInputFiles({ name:'sample.yml', mimeType:'application/yaml', buffer:Buffer.from('gms: {}') })
    await expect(page.getByText(/自动重启游戏服务/)).toBeVisible()
    expect(calls(key)).toHaveLength(0)
    await accept(page)
    await expect(page.getByText(lost ? /导入结果不明/ : /参数已导入/)).toBeVisible()
    await expect(button(page,'导入 YAML')).toBeDisabled()
    expect(calls(key)).toEqual(['sample.yml'])
    expect(calls('POST /config/v1/getConfigList')).toHaveLength(1)
    await button(page,'已核查服务状态，重新读取').click()
    await expect(button(page,'导入 YAML')).toBeEnabled()
    expect(calls('POST /config/v1/getConfigList')).toHaveLength(2)
  })
}
test('edit-only roles cannot write or create executable scripts', async ({page}) => {
  await open(page,'/game/file',scriptTree,['game:file:list','game:file:edit','game:lowcodescript:list','game:lowcodescript:edit'])
  await expect(page.locator('.files button').first()).toBeVisible()
  await expect(button(page,'保存脚本')).toHaveCount(0)
  await page.goto('/#/game/lowCodeScript')
  await expect(button(page,'生成预览')).toBeVisible({ timeout:15000 })
  for (const name of ['新建脚本','另存为','部署并重载','重载脚本','删除脚本']) await expect(button(page,name)).toHaveCount(0)
})
test('script completions use local declarations including inherited methods without writing', async ({page}) => {
  const calls = await open(page,'/game/file',{ ...scriptTree,
    'POST /file/v1/tree/hash': () => version, 'POST /file/v1/tree/read': () => 'function start() {}' })
  await browse(page)
  const editor = page.locator('.tool-code textarea')
  await editor.fill('cm.sendOk')
  await expect(page.locator('.script-hints button').first()).toContainText('sendOk(text: string)')
  await editor.press('Tab')
  await expect(editor).toHaveValue('cm.sendOk()')
  await editor.fill('qm.sendOk')
  await expect(page.locator('.script-hints button').first()).toContainText('sendOk(')
  await editor.press('Escape')
  await expect(page.locator('.script-hints')).toHaveCount(0)
  expect(calls('POST /file/v1/tree/write')).toHaveLength(0)
})

test('script editor submits a checked version, then locks on failure', async ({page}) => {
  const key = 'POST /file/v1/tree/write'
  const calls = await open(page,'/game/file',{ ...scriptTree,
    'POST /file/v1/tree/hash': () => version, 'POST /file/v1/tree/read': () => 'function start() {}',
    [key]: () => new Error('stale version') })
  await browse(page)
  const text = 'function start() { cm.dispose(); }'
  await page.locator('.tool-code textarea').fill(text)
  await button(page,'保存脚本').click()
  await accept(page)
  await expect(page.getByText(/保存或校验失败/).first()).toBeVisible()
  expect(calls(key)).toEqual([{ currentKey:'1-2-3',title:'sample.js',expectedHash:version,content:text }])
  await expect(button(page,'保存脚本')).toBeDisabled()
  await expect(page.locator('.tool-code textarea')).toHaveValue(text)
})
test('auto-save permission given after leaving the editor cannot arm a stale timer', async ({page}) => {
  const key = 'POST /file/v1/tree/write'
  const calls = await open(page,'/game/file',{ ...scriptTree,
    'POST /file/v1/tree/hash': () => version, 'POST /file/v1/tree/read': () => 'function start() {}',
    [key]: () => new Error('Unexpected write') })
  await browse(page)
  await page.locator('.tool-code textarea').fill('function start() { cm.dispose(); }')
  await page.locator('.op-tools .el-switch').click()
  await expect(page.getByText(/启用自动保存/)).toBeVisible()
  await page.goto('/#/dashboard/informationSearch')
  await expect(page.getByPlaceholder('编号或名称')).toBeVisible({timeout:15000})
  await page.goto('/#/game/file')
  await expect(page.locator('.op-tools .el-switch')).toBeVisible({timeout:15000})
  await page.clock.install()
  if (await button(page,'确认执行').isVisible()) await accept(page)
  await page.clock.fastForward(2500)
  await expect(page.locator('.op-tools .el-switch')).not.toHaveClass(/is-checked/)
  expect(calls(key)).toHaveLength(0)
})
test('script deployment requires preview and stops on external version changes', async ({page}) => {
  let hash = version
  const flow = {schemaVersion:1,kind:'npc',targetKey:'sample',entry:'a',nodes:[{id:'a',type:'end'}]}
  const calls = await open(page,'/game/lowCodeScript',{ ...scriptTree,
    'POST /script/v1/hash': () => ({hash}),
    'POST /script/v1/parse': () => ({flow,source:'function start() {}',warnings:[]}),
    'POST /script/v1/preview': () => ({generatedJs:'function start() { cm.dispose(); }'}) })
  await browse(page)
  await expect(page.getByText(/反向解析仅提取/)).toBeVisible()
  await expect(button(page,'部署并重载')).toBeDisabled()
  await button(page,'生成预览').click()
  await button(page,'部署并重载').click()
  hash = 'b'.repeat(64)
  await accept(page)
  await expect(page.getByText('版本变化，请重新读取。')).toBeVisible()
  expect(calls('POST /script/v1/preview')).toEqual([flow])
  expect(calls('POST /script/v1/deploy')).toHaveLength(0)
})
test('lookup grants use the selected world-zero character and the existing receipt protocol', async ({page}) => {
  const key = 'POST /management/v1/grants'
  const calls = await open(page,'/dashboard/informationSearch',{
    'POST /common/v1/informationSearch': () => [{id:2000000,type:'consume',name:'Red sample',desc:''}],
    'GET /management/v1/grants/latest': () => null,
    'POST /character/v1/online/list': () => ({totalRow:1,records:[{id:17,name:'Oak',world:0,map:10,job:100,level:22,gm:0}]}),
    [key]: (data,requestId) => ({requestId,state:'ACCEPTED',grant:(data as {grant:unknown}).grant}) })
  await page.getByPlaceholder('编号或名称').fill('Red')
  await button(page,'查询').click()
  await button(page,'发放').click()
  await button(page,'选择').click()
  await button(page,'核对发放').click()
  expect(calls(key)).toEqual([])
  await accept(page)
  await expect(page.getByText(/已受理，需核对到账/)).toBeVisible()
  expect(calls(key)).toEqual([{previous:'',grant:{type:5,id:2000000,quantity:1,playerId:17,player:'Oak',worldId:0}}])
})
const pathInfo = {configured:'/sample',resolved:'/sample',ok:true,skipped:false}
test('client path sends a string in SubmitBody and blocks an invalid path', async ({page}) => {
  const calls = await open(page,'/client/path',{
    'GET /clientPath/v1': () => pathInfo, 'POST /clientPath/v1/validate': () => ({ok:false,message:'invalid path'}) })
  await expect(page.locator('#client-path')).toHaveValue('/sample')
  await page.locator('#client-path').fill('/missing')
  await button(page,'保存目录').click()
  await accept(page)
  await expect(page.getByText('invalid path',{exact:true})).toBeVisible()
  expect(calls('POST /clientPath/v1/validate')).toEqual(['/missing'])
  expect(calls('POST /clientPath/v1')).toEqual([])
})
test('shop sync uses the verified client directory and reports real counters',async ({page}) => {
  const key = 'POST /windowCashShop/v1/syncFromClientData'
  const calls = await open(page,'/client/windowCashShopSync',{
    'GET /clientPath/v1': () => pathInfo, 'POST /clientPath/v1/validate': () => pathInfo,
    [key]: () => ({scanned:189,itemsUpserted:41,skipped:5,catalogReloaded:false}) })
  await button(page,'同步现金商品').click()
  await accept(page)
  await expect(page.getByText('189',{exact:true})).toBeVisible()
  await expect(page.getByText(/商城重载未确认/)).toBeVisible()
  expect(calls(key)).toEqual([{fillIcons:true,cashOnly:true}])
})
test('asset hub submits once and polls the returned task ID', async ({page}) => {
  const info = () => ({root:'/sample',providers:[]})
  const key = 'POST /asset/v1/ensure'
  const calls = await open(page,'/client/assetHub',{
    'GET /asset/v1/info': info, 'GET /resource/v1/info': info, 'GET /resource/v1/path': () => pathInfo,
    'GET /resource/v1/categories': () => [{id:'item',label:'Item'}],
    [key]: () => ({taskId:'sample-task'}),
    'GET /asset/v1/ensure/status/sample-task': () => ({taskId:'sample-task',status:'SUCCEEDED',done:9,total:9,
      result:{requested:9,cached:8,failed:1,skipped:0,durationMs:200}}) })
  await button(page,'仅补缺失').click()
  await accept(page)
  await expect(button(page,'强制覆盖')).toBeDisabled()
  await expect(page.getByText(/sample-task · SUCCEEDED/)).toBeVisible({timeout:10000})
  expect(calls(key)).toEqual([{category:'item',force:false,fromCatalog:true,limit:5000}])
})
test('skill scheme editor preserves untouched fields in the saved level',async ({page}) => {
  const key = 'POST /skillScheme/v1/updateEntry'
  const calls = await open(page,'/client/skillScheme',{
    'GET /skillScheme/v1/list': () => [{id:2,baselineId:1,name:'Copy',kind:'EDITABLE',active:1},{id:1,name:'Base',kind:'CLIENT_BASELINE',active:0}],
    'POST /skillScheme/v1/activate': () => ({diffSkills:1}),
    'GET /skillScheme/v1/fieldMeta': () => [{key:'damage',label:'伤害'}],
    'GET /skillScheme/v1/skillTree': () => [{id:100,name:'Sample',jobGroup:'a',tier:1,jobLabel:'A'}],
    'GET /skillScheme/v1/diff/2': () => ({}),
    'GET /skillScheme/v1/entries/1': () => ({100:{1:{damage:8,x:1}}}),
    'GET /skillScheme/v1/entries/2': () => ({100:{1:{damage:8,x:1}}}),
    [key]: () => null })
  await button(page,'编辑').click()
  const value = page.getByRole('dialog').getByRole('spinbutton')
  await value.fill('18')
  await value.press('Tab')
  await button(page,'保存等级').click()
  await accept(page)
  await expect.poll(() => calls(key)).toEqual([{schemeId:2,skillId:100,level:1,fields:{damage:18,x:1}}])
  await expect(page.getByText(/数值已保存，尚未应用/)).toBeVisible()
  expect(calls('POST /skillScheme/v1/activate')).toHaveLength(0)
  await button(page,'重新下发').click()
  await accept(page)
  await expect.poll(() => calls('POST /skillScheme/v1/activate')).toEqual([{schemeId:2}])
})
test('sidebar stale revision refuses to publish and keeps the local draft',async ({page}) => {
  const item = {id:'test',kind:'leaf',parentId:null,title:'Example',enabled:true,action:'Builtin',arg:'test',order:1}
  const calls = await open(page,'/game/sideMenu',{
    'GET /sideMenu/v1/get': () => ({revision:7,jsonText:JSON.stringify({schemaVersion:1,items:[item],features:[],icons:[]})}),
    'GET /sideMenu/v1/feature/list': () => [], 'GET /sideMenu/v1/icon/list': () => [], 'GET /sideMenu/v1/npc-script/list': () => [],
    'GET /sideMenu/v1/revision': () => ({revision:8}) })
  await page.locator('.op-tools .el-switch').click()
  await button(page,'保存并发布').click()
  await accept(page)
  await expect(page.getByText('菜单版本已变化，请重载核对。')).toBeVisible()
  await expect(page.getByText('草稿未发布')).toBeVisible()
  expect(calls('POST /sideMenu/v1/save')).toHaveLength(0)
})
test('first sidebar publish checks the receipt and reads back the stored menu beyond seed v3',async ({page}) => {
  const key = 'POST /sideMenu/v1/save'
  const item = {id:'test',kind:'leaf',parentId:null,title:'Example',enabled:true,action:'Builtin',arg:'test',order:1,iconKey:'Daily'}
  const doc = {schemaVersion:1,revision:3,items:[item],features:[],icons:[]}
  let published = false
  const calls = await open(page,'/game/sideMenu',{
    'GET /sideMenu/v1/get': () => published
      ? {revision:4,jsonText:JSON.stringify({...doc,revision:4,items:[{...item,enabled:false}]})}
      : {revision:1,jsonText:JSON.stringify(doc)},
    'GET /sideMenu/v1/feature/list': () => [], 'GET /sideMenu/v1/icon/list': () => ['Daily'], 'GET /sideMenu/v1/npc-script/list': () => [],
    'GET /sideMenu/v1/revision': () => ({revision:1}), [key]: () => { published = true; return { revision:4 } } })
  await page.locator('.op-tools .el-switch').click()
  await button(page,'保存并发布').click()
  await accept(page)
  await expect(page.locator('.op-tools').getByText('v4',{exact:true})).toBeVisible()
  expect(calls(key)).toEqual([{ expectedRevision:1,remark:'web-edit',jsonText:JSON.stringify({...doc,revision:2,items:[{...item,enabled:false}]}) }])
  expect(calls('GET /sideMenu/v1/get')).toHaveLength(2)
})
