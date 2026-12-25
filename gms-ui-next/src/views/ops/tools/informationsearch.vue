<script setup lang="ts">
import { computed, onBeforeUnmount, onDeactivated, reactive, ref } from 'vue'
import { menuPath } from '@maple/router/catalog'
import { useUserStore } from '@maple/store/modules/user'
import { usePlayerGrantStore } from '@maple/store/modules/playerGrant'
import { equipmentDefaults, integer, players, stats, type Grant, type OnlinePlayer, type Equipment, type Stat } from '@maple/api/playerManagement'
import { useTool } from './useTool'
import ToolPane from './ToolPane.vue'
import ToolIcon from './ToolIcon.vue'

defineOptions({ name: 'MapleOpsInformationsearch' })
type Row = { id: number; type: string; name: string; desc: string }
const { t, can, api, canOpen, busy, failed, run, warn } = useTool('informationsearch')
const user = useUserStore()
const grants = usePlayerGrantStore()
const allowed = computed(() => can('list') && user.root && canOpen('/account/player'))
const labels = computed<Record<string, string>>(() => ({
  cash: t('现金', 'Cash'), consume: t('消耗', 'Use'), eqp: t('装备', 'Equipment'), etc: t('其他', 'Etc'),
  ins: t('设置', 'Setup'), map: t('地图', 'Map'), mob: t('怪物', 'Mob'), npc: 'NPC', pet: t('宠物', 'Pets'), skill: t('技能', 'Skills')
}))
const names = ['力量','敏捷','智力','运气','生命','魔法','物攻','魔攻','物防','魔防','命中','回避','手技','速度','跳跃','升级次数','有效分钟']
const filter = ref('')
const types = ref<string[]>([])
const rows = ref<Row[]>([])
const page = ref(1)
const selected = ref<Row>()
const target = ref<OnlinePlayer>()
const query = reactive({ id: '', name: '' })
const people = ref<OnlinePlayer[]>([])
const playerTotal = ref(0)
const playerPage = ref(1)
const qty = ref('1')
const gear = ref<Record<Stat,string>>()
let pending: AbortController | undefined
function close() {
  pending?.abort()
  selected.value = target.value = gear.value = undefined
  people.value = []
  playerTotal.value = 0
  playerPage.value = 1
  query.name = query.id = ''
  qty.value = '1'
}
onBeforeUnmount(close)
onDeactivated(close)
function search() {
  if (!filter.value.trim()) return warn(t('请输入编号或名称。', 'Enter an ID or name.'))
  void run(async () => {
    page.value = 1
    rows.value = []
    rows.value = await api.post<Row[]>('/common/v1/informationSearch', { types: [...types.value], filter: filter.value.trim() })
  })
}
function eligible(row: Row) {
  return row.type === 'eqp' ? integer(String(row.id), 1000000, 1999999)
    : ['consume','etc','ins'].includes(row.type) && integer(String(row.id), 2000000, 4999999)
}
function list(no = 1) {
  if (!allowed.value || !selected.value) return
  if (query.id && !integer(query.id, 1)) return warn(t('角色编号无效', 'Invalid player ID'))
  void run(async () => {
    pending = new AbortController()
    target.value = undefined
    people.value = []
    playerPage.value = no
    const data = await players(no, 10, { id: query.id ? Number(query.id) : undefined, name: query.name.trim() || undefined }, pending.signal)
    people.value = data.records
    playerTotal.value = data.totalRow
  })
}
function select(row: Row) {
  if (!allowed.value || !eligible(row) || grants.sending || busy.value) return
  close()
  selected.value = row
  void grants.refresh()
  list()
}
function choose(player: OnlinePlayer) {
  const item = selected.value
  if (!allowed.value || !item || grants.locked) return
  void run(async () => {
    pending = new AbortController()
    gear.value = item.type === 'eqp' ? await equipmentDefaults(Number(item.id), pending.signal) : undefined
    target.value = player
  })
}
function give() {
  const item = selected.value
  const recipient = target.value
  if (!item || !recipient || !eligible(item) || !allowed.value || grants.locked) return
  const base = { playerId: recipient.id, player: recipient.name, worldId: recipient.world, id: Number(item.id) }
  let grant: Grant
  if (item.type === 'eqp') {
    const fields = {} as Equipment
    if (!gear.value) return
    for (const k of stats) {
      const value = gear.value[k]
      if (!(k === 'expire' ? integer(value, -1) : k === 'upgradeSlot' ? integer(value, 0, 127) : integer(value, -32768, 32767))) {
        return warn(t('请核对装备整数属性', 'Check equipment attributes') + ' · ' + k)
      }
      fields[k] = Number(value)
    }
    grant = { ...base, type: 6, ...fields }
  } else {
    if (!integer(qty.value, 1, 32767)) return warn(t('数量必须是 1 到 32767 的整数', 'Enter an integer from 1 to 32767'))
    grant = { ...base, type: 5, quantity: Number(qty.value) }
  }
  const detail = grant.type === 5 ? '× ' + grant.quantity : stats.map(k => k + '=' + gear.value?.[k]).join(', ')
  void run(async () => {
    if (!allowed.value || grants.locked || selected.value !== item || target.value !== recipient) return
    await grants.send(grant)
    close()
  }, undefined, t('确认发放给在线角色？', 'Grant to this online character?') + ' ' + recipient.name + ' #' + recipient.id + ' · ' + item.name + ' #' + item.id + ' · ' + detail)
}
</script>

<template>
  <ToolPane :title="t('游戏资料查询', 'Game information')" :busy="busy" :failed="failed">
    <div class="tool-row">
      <el-select v-model="types" multiple collapse-tags clearable :placeholder="t('全部类型', 'All types')" :disabled="busy">
        <el-option v-for="(label, key) in labels" :key="key" :value="key" :label="label" />
      </el-select>
      <el-input v-model="filter" clearable :disabled="busy" :placeholder="t('编号或名称', 'ID or name')" @keyup.enter="search" />
      <el-button type="primary" :disabled="busy" @click="search">{{ t('查询', 'Search') }}</el-button>
      <el-button :disabled="busy" @click="filter = ''; types = []; rows = []">{{ t('重置', 'Reset') }}</el-button>
      <el-link v-if="allowed" type="primary" :href="$router.resolve(menuPath('/account/player')).href">{{ t('发放回执核查', 'Review grant receipts') }}</el-link>
    </div>
    <el-alert v-if="allowed && grants.outcome" :closable="false" :type="grants.outcome.state === 'accepted' ? 'success' : 'warning'"
      :title="(grants.outcome.state === 'accepted' ? t('已受理，需核对到账', 'Accepted. Verify delivery') : t('请在玩家管理核实发放结果，勿重发', 'Check the result in Player management before retrying')) + ' ' + (grants.outcome.requestId || '')" />
    <el-table :data="rows.slice((page-1)*30,page*30)" stripe>
      <el-table-column width="54"><template #default="{ row }"><ToolIcon :category="['cash','consume','eqp','etc','ins','pet'].includes(row.type) ? 'item' : row.type" :id="Number(row.id)" /></template></el-table-column>
      <el-table-column :label="t('类型', 'Type')" width="107"><template #default="{ row }">{{ labels[row.type] || row.type }}</template></el-table-column>
      <el-table-column prop="id" label="ID" width="108" />
      <el-table-column prop="name" :label="t('名称', 'Name')" min-width="146" />
      <el-table-column prop="desc" :label="t('说明', 'Description')" min-width="240" />
      <el-table-column v-if="allowed" fixed="right" width="85" :label="t('操作', 'Action')">
        <template #default="{ row }"><el-button v-if="eligible(row as Row)" link type="primary" :disabled="busy || grants.sending" @click="select(row as Row)">{{ t('发放', 'Give') }}</el-button></template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" :total="rows.length" :page-size="30" layout="total,prev,pager,next" />
    <el-dialog v-if="selected && allowed" :model-value="true" :title="selected.name + ' #' + selected.id" width="min(95vw,630px)" :show-close="!busy"
      :close-on-click-modal="false" :close-on-press-escape="!busy" @close="close">
      <el-alert v-if="grants.locked" :title="t('暂不可发放，请核查上次回执或稍后重试。', 'Grants paused. Check the last receipt or retry later.')" type="warning" :closable="false" />
      <template v-if="!target">
        <div class="tool-row">
          <el-input v-model="query.id" :placeholder="t('角色编号', 'Character ID')" clearable @keyup.enter="list()" />
          <el-input v-model="query.name" :placeholder="t('角色名', 'Character name')" clearable @keyup.enter="list()" />
          <el-button :disabled="busy" @click="list()">{{ t('查找在线角色', 'Find online') }}</el-button>
        </div>
        <el-table :data="people">
          <el-table-column prop="id" label="ID" /><el-table-column prop="name" :label="t('角色名', 'Character')" />
          <el-table-column width="90"><template #default="{ row }"><el-button link type="primary" :disabled="busy || grants.locked" @click="choose(row as OnlinePlayer)">{{ t('选择', 'Select') }}</el-button></template></el-table-column>
        </el-table>
        <el-pagination :current-page="playerPage" :disabled="busy" :page-size="10" :total="playerTotal" layout="prev,pager,next" @current-change="list" />
      </template>
      <template v-else>
        <p>{{ t('发放对象', 'Recipient') }} · {{ target.name }} #{{ target.id }} · {{ t('世界', 'World') }} {{ target.world }}</p>
        <el-form :disabled="busy || grants.locked" label-position="top" @submit.prevent>
          <div v-if="gear" class="attrs">
            <el-form-item v-for="(key,i) in stats" :key="key" :label="t(names[i], key)"><el-input v-model="gear[key]" /></el-form-item>
          </div>
          <el-form-item v-else :label="t('数量', 'Quantity')"><el-input v-model="qty" /></el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button :disabled="busy" @click="close">{{ t('取消', 'Cancel') }}</el-button>
        <el-button v-if="target" :disabled="busy || grants.locked" type="primary" @click="give">{{ t('核对发放', 'Review grant') }}</el-button>
      </template>
    </el-dialog>
  </ToolPane>
</template>

<style scoped>
.attrs { display: grid; grid-template-columns: repeat(auto-fit, minmax(115px,1fr)); gap: 0 12px; }
</style>
