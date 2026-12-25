<script setup lang="ts">
import { computed, ref } from 'vue'
import { integer, pageData, rows, usePage, useRead, useTrade, type Page } from './trade'
import TradeIcon from './TradeIcon.vue'
defineOptions({ name: 'TradeGachapon' })
type Pool = { id?: number; name: string; isPublic: boolean; gachaponId?: number; gachaponName?: string; weight: number;
  prob: number; realProb?: number; startTime?: string; endTime?: string; notification: boolean; comment?: string }
type Reward = { id?: number; poolId: number; itemId?: number; itemName?: string; quantity: number; comment?: string }
const { api, can, busy, commit, invalid, t } = useTrade('gachapon')
const base = '/gachapon/v1/'
const filter = ref<number>()
const applied = ref<number>()
const page = usePage<Pool>((pageNo, pageSize, signal) => api.post<Page<Pool>>(base + 'getPools', { pageNo, pageSize, gachaponId: applied.value }, { signal }))
function search() {
  if (!can('list')) return
  applied.value = filter.value
  page.reload(1)
}
function blank(): Pool {
  return { name: '', gachaponId: applied.value, isPublic: false, weight: 1, prob: 0, notification: false }
}
const draft = ref<Pool>(blank())
const open = ref(false)
const peers = useRead<Pool[]>()
const preview = computed(() => {
  const pools = [...(peers.data.value ?? []), draft.value]
  const reserved = pools.reduce((n, row) => n + (row.isPublic ? Number(row.prob) : 0), 0)
  const weights = pools.reduce((n, row) => n + (!row.isPublic ? Number(row.weight) : 0), 0)
  return pools.map(row => ({
    name: row.name || t('当前奖池', 'Current pool'),
    weight: row.isPublic ? '—' : row.weight,
    percent: (row.isPublic ? row.prob / 100 : weights ? Math.round((1000000 - reserved * 100) * row.weight / weights) / 10000 : 0) + '%'
  }))
})
function compare() {
  const { id, isPublic, gachaponId } = draft.value
  peers.clear()
  if (isPublic || !integer(gachaponId, 1)) return
  void peers.load(async signal => {
    const list = pageData(await api.post<Page<Pool>>(base + 'getPools', { gachaponId, pageNo: 1, pageSize: 9999 }, { signal }))
    if (list.records.length !== list.totalRow) throw new Error('Incomplete pool list')
    return list.records.filter(p => p.id !== id)
  })
}
function edit(row?: Pool) {
  if (row && !integer(row.id, 1)) return invalid()
  draft.value = row ? { ...row } : blank()
  open.value = true
  compare()
}
function save() {
  const { id, name, isPublic, gachaponId, weight, prob, startTime, endTime, notification, comment } = draft.value
  if (!name.trim() || !startTime || (endTime && startTime >= endTime) || (isPublic ? !integer(prob, 0, 10000) : !integer(gachaponId, 1) || !integer(weight, 0, 10000))) return invalid()
  const data = { id, name: name.trim(), isPublic, gachaponId: isPublic ? -1 : gachaponId,
    weight: isPublic ? 0 : weight, prob: isPublic ? prob : 0, startTime, endTime: endTime || null, notification, comment: comment ?? '' }
  const effect = isPublic ? t('公共奖池', 'Shared pool') + ' ' + prob / 100 + '%' : 'NPC ' + gachaponId + ' · ' + t('权重', 'Weight') + ' ' + weight
  return commit('edit', t('保存奖池', 'Save pool') + ' ' + name + ' · ' + effect + ' · ' + startTime + ' – ' + (endTime || '∞'),
    () => api.post(base + 'updatePool', data), () => { open.value = false; page.reload() })
}
function deletePool(row: Pool) {
  if (!integer(row.id, 1)) return invalid()
  return commit('remove', t('永久删除奖池和其中所有奖品', 'Permanently delete the pool and all its rewards') + ' #' + row.id + ' · ' + row.name,
    () => api.post(base + 'deletePool', { id: row.id }), () => page.reload())
}
const active = ref<Pool>()
const rewardPage = ref(1)
const reward = ref<Reward>()
const rewards = useRead<Reward[]>()
function list(row: Pool) {
  const { id } = row
  if (!integer(id, 1)) return invalid()
  active.value = row
  rewardPage.value = 1
  void rewards.load(async signal => rows(await api.post<Reward[]>(base + 'getRewards', { id }, { signal })))
}
function modify(row: Reward, remove = false) {
  const { id, itemId, quantity, poolId, comment } = row
  const pool = active.value
  if (!pool || pool.id !== poolId || (remove && !integer(id, 1)) || (!remove && (!integer(itemId, 1) || !integer(quantity, 1, 32767)))) return invalid()
  const desc = (remove ? t('移除奖品', 'Remove reward') : t('保存奖品', 'Save reward')) + ' · ' + pool.name + ' · ' + itemId + ' × ' + quantity
  return commit(remove ? 'remove' : 'edit', desc, () => api.post(base + (remove ? 'deleteReward' : 'updateReward'),
    remove ? { id } : { id, poolId, itemId, quantity, comment: comment ?? '' }), () => {
    reward.value = undefined
    if (active.value?.id === poolId) list(pool)
  })
}
search()
</script>

<template>
  <section class="page-panel trade-panel" data-testid="gachapon">
    <form class="trade-bar" @submit.prevent="search">
      <el-input-number v-model="filter" :min="-1" :precision="0" :controls="false" :placeholder="t('百宝箱 ID','Gachapon ID')" />
      <el-button type="primary" native-type="submit">{{ t('查询','Search') }}</el-button>
      <el-button @click="filter = undefined; search()">{{ t('重置','Reset') }}</el-button>
      <el-button v-if="can('edit')" :disabled="busy" @click="edit()">{{ t('新增奖池','Add pool') }}</el-button>
      <span class="trade-sub">{{ t('按百宝箱 ID 查询时包含公共奖池。','Filtering by machine includes shared pools.') }}</span>
    </form>
    <el-alert v-if="page.failed.value" type="error" :title="t('奖池加载失败，请重新查询', 'Could not load pools. Try again.')" />
    <el-table v-loading="page.loading.value" :data="page.records.value" size="small" border stripe>
      <el-table-column prop="id" label="ID" width="76" />
      <el-table-column prop="name" :label="t('奖池','Pool')" min-width="132" />
      <el-table-column :label="t('百宝箱','Gachapon')" min-width="160"><template #default="{ row }">
        <el-link @click="filter = row.gachaponId; search()"><TradeIcon kind="npc" :id="row.gachaponId" />
          {{ row.isPublic ? t('公共池','Shared') : row.gachaponName }} · {{ row.gachaponId }}</el-link>
      </template></el-table-column>
      <el-table-column :label="t('权重 / 概率','Weight / Chance')" width="144"><template #default="{ row }">
        {{ row.isPublic ? '—' : row.weight }} / {{ row.isPublic ? row.prob / 100 + '%' : row.realProb == null ? '—' : row.realProb / 10000 + '%' }}
      </template></el-table-column>
      <el-table-column :label="t('开放时段','Active period')" min-width="172"><template #default="{ row }">
        <div>{{ row.startTime || '—' }}</div><div class="trade-sub">{{ row.endTime || t('长期','No end date') }}</div>
      </template></el-table-column>
      <el-table-column :label="t('全服通知','Broadcast')" width="94"><template #default="{ row }">{{ row.notification ? t('开启','On') : t('关闭','Off') }}</template></el-table-column>
      <el-table-column prop="comment" :label="t('备注','Notes')" min-width="116" show-overflow-tooltip />
      <el-table-column :label="t('操作','Actions')" fixed="right" width="188"><template #default="{ row }">
        <el-button type="primary" link @click="list(row as Pool)">{{ t('奖品','Rewards') }}</el-button>
        <el-button v-if="can('edit')" :disabled="busy" type="primary" link @click="edit(row as Pool)">{{ t('编辑','Edit') }}</el-button>
        <el-button v-if="can('remove')" :disabled="busy" type="danger" link @click="deletePool(row as Pool)">{{ t('删除','Delete') }}</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination small :current-page="page.pageNo.value" :total="page.total.value" :page-size="page.pageSize.value" :page-sizes="[20,40,60,100]"
      :pager-count="5" layout="total,sizes,prev,pager,next" @size-change="page.resize" @current-change="page.reload" />
    <el-dialog v-model="open" append-to-body class="trade-dialog" :close-on-click-modal="false" :title="draft.id ? t('编辑奖池','Edit pool') : t('新增奖池','Add pool')">
      <el-form label-position="top" class="trade-form" :disabled="busy">
        <el-form-item :label="t('奖池名称','Pool name')"><el-input v-model="draft.name" maxlength="100" /></el-form-item>
        <el-form-item :label="t('公共池','Shared pool')"><el-switch v-model="draft.isPublic" @change="compare" /></el-form-item>
        <template v-if="!draft.isPublic">
          <el-form-item :label="t('百宝箱 ID','Gachapon ID')"><el-input-number v-model="draft.gachaponId" :min="1" :precision="0" @change="compare" /></el-form-item>
          <el-form-item :label="t('权重','Weight')"><el-input-number v-model="draft.weight" :min="0" :max="10000" :precision="0" /></el-form-item>
          <el-form-item class="full"><el-slider v-model="draft.weight" :max="10000" /></el-form-item>
        </template>
        <el-form-item v-else :label="t('固定中奖率（万分之一）', 'Fixed rate per 10,000') + ' · ' + draft.prob / 100 + '%'"><el-input-number v-model="draft.prob" :min="0" :max="10000" :precision="0" /></el-form-item>
        <el-form-item :label="t('生效时间','Starts')"><el-date-picker v-model="draft.startTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" /></el-form-item>
        <el-form-item :label="t('结束时间（可选）','Ends (optional)')"><el-date-picker v-model="draft.endTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" /></el-form-item>
        <el-form-item :label="t('全服通知','Broadcast')"><el-switch v-model="draft.notification" /></el-form-item>
        <el-form-item :label="t('备注','Notes')"><el-input v-model="draft.comment" maxlength="255" /></el-form-item>
      </el-form>
      <el-alert v-if="peers.failed.value" type="warning" :title="t('概率估算不可用','Preview unavailable')" />
      <template v-if="peers.data.value">
        <p class="trade-sub">{{ t('按此机器的全部配置估算，不计生效时间。', 'Estimate across configured pools, ignoring active dates.') }}</p>
        <el-table size="small" :data="preview" max-height="180" border>
          <el-table-column prop="name" :label="t('奖池','Pool')" /><el-table-column prop="weight" :label="t('权重','Weight')" />
          <el-table-column prop="percent" :label="t('预计概率','Estimate')" />
        </el-table>
      </template>
      <template #footer><el-button :disabled="busy" @click="open = false">{{ t('取消','Cancel') }}</el-button>
        <el-button v-if="can('edit')" type="primary" :loading="busy" @click="save">{{ t('保存','Save') }}</el-button></template>
    </el-dialog>
    <el-dialog :model-value="!!active" :title="active?.name + ' · ' + t('奖品列表','Rewards')" append-to-body class="trade-dialog wide" :close-on-click-modal="false"
      @close="active = undefined; rewards.clear()">
      <div class="trade-panel" v-if="active?.id">
        <div class="trade-bar">
          <el-button v-if="can('edit')" type="primary" :disabled="busy" @click="reward = { poolId: active.id, quantity: 1 }">{{ t('新增奖品','Add reward') }}</el-button>
          <el-button @click="list(active)">{{ t('刷新','Refresh') }}</el-button>
        </div>
        <el-alert v-if="rewards.failed.value" type="error" :title="t('奖品加载失败','Could not load rewards')" />
        <el-table v-loading="rewards.loading.value" :data="(rewards.data.value || []).slice((rewardPage - 1) * 20, rewardPage * 20)" border stripe size="small">
          <el-table-column label="ID" prop="id" width="74" />
          <el-table-column :label="t('奖品','Reward')" min-width="182"><template #default="{ row }">
            <TradeIcon :id="row.itemId" /> {{ row.itemName }} · {{ row.itemId }}
          </template></el-table-column>
          <el-table-column :label="t('数量','Quantity')" prop="quantity" width="86" />
          <el-table-column :label="t('备注','Notes')" prop="comment" min-width="120" />
          <el-table-column v-if="can('edit') || can('remove')" :label="t('操作','Actions')" fixed="right" width="126"><template #default="{ row }">
            <el-button v-if="can('edit')" :disabled="busy" link type="primary" @click="reward = { ...(row as Reward) }">{{ t('编辑','Edit') }}</el-button>
            <el-button v-if="can('remove')" :disabled="busy" link type="danger" @click="modify(row as Reward, true)">{{ t('删除','Delete') }}</el-button>
          </template></el-table-column>
        </el-table>
        <el-pagination v-model:current-page="rewardPage" small layout="total,prev,pager,next" :page-size="20" :total="rewards.data.value?.length || 0" :pager-count="5" />
      </div>
    </el-dialog>
    <el-dialog :model-value="!!reward" @close="reward = undefined" :title="t('奖品设置','Reward settings')" class="trade-dialog" append-to-body :close-on-click-modal="false">
      <el-form v-if="reward" label-position="top" class="trade-form" :disabled="busy">
        <el-form-item :label="t('物品 ID','Item ID')"><el-input-number v-model="reward.itemId" :min="1" :precision="0" /></el-form-item>
        <el-form-item :label="t('数量','Quantity')"><el-input-number v-model="reward.quantity" :min="1" :max="32767" :precision="0" /></el-form-item>
        <el-form-item class="full" :label="t('备注','Notes')"><el-input v-model="reward.comment" maxlength="255" /></el-form-item>
      </el-form>
      <template #footer><el-button :disabled="busy" @click="reward = undefined">{{ t('取消','Cancel') }}</el-button>
        <el-button v-if="reward && can('edit')" type="primary" :loading="busy" @click="modify(reward)">{{ t('保存','Save') }}</el-button></template>
    </el-dialog>
  </section>
</template>
