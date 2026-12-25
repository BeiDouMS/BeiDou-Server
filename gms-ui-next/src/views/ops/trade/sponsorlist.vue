<script setup lang="ts">
import { computed, ref } from 'vue'
import { integer, rows, useRead, useTrade } from './trade'
defineOptions({ name: 'TradeSponsorList' })
type Character = { characterId: number; characterName: string; total: number }
type Account = { accountId: number; accountName: string; total: number; characters?: Character[] | Record<string, Character> }
type Line = { id: number; characterId?: number; characterName?: string; amount: number; source?: string; action?: string; detail?: string; createTime: string }
type Summary = { count: number; total: number; rows: Line[] }
const { api, can, t } = useTrade('sponsorlist')
const base = '/sponsor-admin/v1/'
const accounts = useRead<Account[]>()
const summary = useRead<Summary>()
const audit = useRead<Line[]>()
const query = ref('')
const period = ref('month')
const periods = [['day','日','Day'],['week','周','Week'],['month','月','Month'],['quarter','季','Quarter'],['year','年','Year'],['all','全部','All']]
const account = ref<Account>()
const character = ref<Character>()
const tab = ref('summary')
const current = ref(1)
const detailPage = ref(1)
const filtered = computed(() => (accounts.data.value ?? []).filter(row =>
  [row.accountName, row.accountId, ...Object.values(row.characters ?? {}).flatMap(c => [c.characterName, c.characterId])]
    .some(field => String(field).toLowerCase().includes(query.value.toLowerCase()))))
const details = computed(() => tab.value === 'summary' ? summary.data.value?.rows ?? [] : audit.data.value ?? [])
function load() {
  if (!can('list')) return
  current.value = 1
  account.value = undefined
  character.value = undefined
  summary.clear()
  audit.clear()
  void accounts.load(async signal => rows(await api.get<Account[]>(base + 'accounts', { signal })))
}
function loadSummary() {
  if (!account.value) return
  detailPage.value = 1
  const params = { accountId: account.value.accountId, characterId: character.value?.characterId, period: period.value }
  void summary.load(async signal => {
    const data = await api.get<Summary>(base + 'summary', { params, signal })
    rows(data.rows)
    return data
  })
}
function pick(row: Account, hero?: Character) {
  if (!integer(row.accountId, 1) || (hero && !integer(hero.characterId, 1))) return
  account.value = row
  character.value = hero
  tab.value = 'summary'
  loadSummary()
  const params = hero ? { characterId: hero.characterId } : { accountId: row.accountId }
  void audit.load(async signal => rows(await api.get<Line[]>(base + 'audit', { params, signal })))
}
load()
</script>

<template>
  <section class="page-panel trade-panel" data-testid="sponsorlist">
    <div class="trade-bar">
      <el-input v-model.trim="query" clearable :placeholder="t('账号或角色', 'Account or character')" @input="current = 1" />
      <el-button type="primary" :loading="accounts.loading.value" @click="load">{{ t('刷新', 'Refresh') }}</el-button>
    </div>
    <el-alert v-if="accounts.failed.value" type="error" :closable="false" :title="t('读取失败，请刷新', 'Unable to load. Refresh to retry.')" />
    <el-table v-loading="accounts.loading.value" :data="filtered.slice((current - 1) * 10, current * 10)" size="small" border stripe>
      <el-table-column :label="t('账号', 'Account')" min-width="145"><template #default="{ row }">
        <el-link type="primary" @click="pick(row as Account)">{{ row.accountName }} · {{ row.accountId }}</el-link>
      </template></el-table-column>
      <el-table-column prop="total" :label="t('累计赞助', 'Total')" width="112" />
      <el-table-column :label="t('角色与金额', 'Characters and totals')" min-width="182">
        <template #default="{ row }"><div class="trade-bar">
          <el-link v-for="c in (row as Account).characters" :key="c.characterId" @click="pick(row as Account, c)">{{ c.characterName }} #{{ c.characterId }} ({{ c.total }})</el-link>
        </div></template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="current" small layout="total,prev,pager,next" :pager-count="5" :total="filtered.length" />
    <template v-if="account">
      <div class="trade-bar"><h3>{{ account.accountName }} · {{ character?.characterName || t('全部角色', 'All characters') }}</h3>
        <el-button @click="pick(account, character)">{{ t('刷新明细','Refresh details') }}</el-button>
      </div>
      <el-tabs v-model="tab" @tab-change="detailPage = 1">
        <el-tab-pane name="summary" :label="t('赞助明细', 'Ledger')" /><el-tab-pane name="audit" :label="t('操作审计', 'Audit')" />
      </el-tabs>
      <div v-if="tab === 'summary'" class="trade-bar">
        <el-select v-model="period" @change="loadSummary"><el-option v-for="[key, zh, en] in periods" :key="key" :value="key" :label="t(zh, en)" /></el-select>
        <el-tag v-if="summary.data.value">{{ t('金额','Amount') }} {{ summary.data.value.total }} · {{ t('笔数','Entries') }} {{ summary.data.value.count }}</el-tag>
      </div>
      <el-alert v-if="tab === 'summary' ? summary.failed.value : audit.failed.value" :closable="false" type="error" :title="t('明细读取失败', 'Could not load details')" />
      <el-table v-loading="tab === 'summary' ? summary.loading.value : audit.loading.value" :data="details.slice((detailPage - 1) * 20, detailPage * 20)" stripe border size="small">
        <el-table-column prop="accountId" :label="t('账号 ID', 'Account ID')" width="106" />
        <el-table-column prop="characterId" :label="t('角色 ID','Character ID')" width="118" />
        <el-table-column v-if="tab === 'summary'" prop="characterName" :label="t('角色名称','Character')" min-width="122" />
        <el-table-column prop="amount" :label="t('金额','Amount')" width="105" />
        <el-table-column v-if="tab === 'summary'" prop="source" :label="t('来源','Source')" min-width="114" />
        <el-table-column v-else prop="action" :label="t('操作','Action')" min-width="112" />
        <el-table-column v-if="tab === 'audit'" prop="detail" :label="t('详情','Detail')" min-width="168" show-overflow-tooltip />
        <el-table-column prop="createTime" :label="t('时间', 'Time')" width="180" />
      </el-table>
      <el-pagination v-model:current-page="detailPage" small :page-size="20" layout="total,prev,pager,next" :pager-count="5" :total="details.length" />
    </template>
    <el-empty v-else :image-size="48" :description="t('选择账号或角色查看流水和审计', 'Choose an account or character to inspect transactions')" />
  </section>
</template>
