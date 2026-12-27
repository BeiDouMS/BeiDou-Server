import test from 'node:test'
import assert from 'node:assert/strict'
import { buildPlan, fieldRange, limit, releaseChanges, risky, writable } from './skillSchemePlan'
import type { Adjustment, Diff, Entries, Scheme } from './skillSchemePlan'

const spec: Adjustment = { field:'damage', first:'1', last:'3', mode:'percent', value:'10' }
const data = { 10:{ 1:{damage:115,x:20}, 2:{x:1} }, 20:{ 1:{damage:80}, 2:{damage:0} }, 30:{1:{x:-5}} }
const change = (skillId:number,before:number,after:number) => ({ skillId, level:1, field:'damage', before, after })

test('active, baseline and historical versions are read-only', () => {
  const draft: Scheme = { id:1,name:'D',active:0,locked:0,kind:'EDITABLE' }
  assert.ok(writable(draft))
  assert.ok(!writable({ ...draft, active:1 }))
  assert.ok(!writable({ ...draft, locked:1 }))
  assert.ok(!writable({ ...draft, kind:'CLIENT_BASELINE' }))
})
test('preview only changes the selected field at existing levels, with stable rounding', () => {
  const result = buildPlan(data,[10,10,20,30],spec)
  assert.deepEqual(result.rows,[change(10,115,127),change(20,80,88)])
  assert.equal(result.skipped,6)
  assert.equal(result.unchanged,1)
  assert.deepEqual(result.missing,[30])
  assert.equal(data[10][1].damage,115)
  const x = buildPlan(data,[30],{ ...spec,field:'x' }).rows?.[0]
  assert.equal(x?.after,-6)
  assert.ok(x && risky(x))
  assert.equal(buildPlan(data,[10],{...spec,mode:'add',value:'-10'}).rows?.[0].after,105)
  assert.equal(buildPlan(data,[10],{...spec,mode:'set',value:'0'}).rows?.[0].after,0)
  assert.equal(buildPlan(data,[10],{...spec,first:'2'}).rows?.length,0)
})
test('invalid or excessive plans never return partial rows', () => {
  for (const value of ['', ' ', '1e3', '0x20', '10.5', 'NaN', '2147483648', '-2147483649'])
    assert.equal(buildPlan(data,[10],{...spec,value}).error,'invalid')
  for (const field of ['unknown','__proto__','toString']) assert.equal(buildPlan(data,[10],{...spec,field}).error,'invalid')
  for (const first of ['0','4','-1','1.1','']) assert.equal(buildPlan(data,[10],{...spec,first}).error,'invalid')
  assert.equal(buildPlan({ 1:{ 1:{damage:null} } } as unknown as Entries,[1],spec).error,'invalid')
  assert.equal(buildPlan(data,[10,20],{...spec,mode:'add',value:'-90'}).error,'range')
  assert.equal(buildPlan(data,[10],{...spec,value:'2147483647'}).error,'range')
  assert.equal(buildPlan(data,[10],{...spec,last:'256'}).error,'invalid')
  assert.equal(releaseChanges({}, {10:{256:{damage:[1,2]}}}),null)
  const ids = Array.from({length:limit+1},(_,i) => i+1)
  const many = Object.fromEntries(ids.map(id => [id,{1:{damage:100}}]))
  const full = (n:number) => buildPlan(many,ids.slice(0,n),spec)
  assert.equal(full(limit).rows?.length,limit)
  assert.equal(full(limit+1).error,'limit')
  assert.equal(full(limit+1).rows,undefined)
})
test('field bounds match the S9 wire widths', () => {
  const names = ['damage','attackCount','mobCount','mpCon','hpCon','bulletCount','bulletConsume','matk','watk','cooltime','time','fixdamage','x','y']
  for (const field of names) {
    const [lo,hi] = fieldRange(field)!
    const adjust = (value:number) => buildPlan({ 1:{1:{[field]:2}} },[1],{...spec,field,mode:'set',value:String(value)})
    assert.equal(adjust(lo).error,undefined)
    assert.equal(adjust(hi).error,undefined)
    assert.ok(adjust(lo-1).error && adjust(hi+1).error)
  }
  assert.deepEqual(fieldRange('attackCount'),[1,15])
  assert.deepEqual(fieldRange('bulletCount'),[0,15])
  assert.deepEqual(fieldRange('cooltime'),[0,32767])
  assert.deepEqual(fieldRange('time'),[-1,2147483647])
})
test('global comparison includes removed overrides, additions and baseline rollback', () => {
  const live: Diff = { 10:{1:{damage:[50,60]}},20:{1:{damage:[10,12]}} }
  const next: Diff = { 10:{1:{damage:[50,80]}},30:{1:{damage:[15,16]}} }
  assert.deepEqual(releaseChanges(live,next),[change(10,60,80),change(20,12,10),change(30,15,16)])
  assert.deepEqual(releaseChanges(live,{}),[change(10,60,50),change(20,12,10)])
  assert.deepEqual(releaseChanges(live,live),[])
  assert.equal(releaseChanges(live,{10:{1:{damage:[51,63]}}}),null)
  assert.equal(releaseChanges(live,{10:{1:{damage:[50,null]}}}),null)
  assert.equal(releaseChanges({}, {10:{1:{attackCount:[1,16]}}}),null)
})

test('a projectile-based hit count must stay positive at the affected level', () => {
  const zero: Adjustment = { ...spec, field:'bulletCount', mode:'set', value:'0' }
  for (const id of [23001000,23101000,5321012]) {
    const rows = {[id]:{1:{bulletCount:3},2:{bulletCount:3,attackCount:1}}}
    assert.equal(buildPlan(rows,[id],zero).error,'range')
    assert.equal(buildPlan(rows,[id],{ ...zero,first:'2' }).rows?.[0].after,0)
    assert.equal(releaseChanges({}, {[id]:{1:{bulletCount:[3,0]}}}, rows),null)
    assert.equal(releaseChanges({}, {[id]:{2:{bulletCount:[3,0]}}}, rows)?.[0].after,0)
  }
  assert.equal(buildPlan({1:{1:{bulletCount:3}}},[1],zero).rows?.[0].after,0)
})
test('rollback can remove an override even if the baseline would fail the custom range', () => {
  const live: Diff = {23001000:{1:{bulletCount:[0,3],cooltime:[86400,120]}}}
  assert.deepEqual(releaseChanges(live,{}),[
    {skillId:23001000,level:1,field:'bulletCount',before:3,after:0},
    {skillId:23001000,level:1,field:'cooltime',before:120,after:86400}
  ])
  assert.equal(releaseChanges({}, {10:{1:{cooltime:[120,86400]}}}),null)
  assert.equal(releaseChanges({10:{1:{cooltime:[null,120]}}}, {}),null)
  assert.ok(risky({skillId:10,level:1,field:'x',before:100,after:101}))
})
