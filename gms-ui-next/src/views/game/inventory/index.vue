<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh, Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import GameIcon from '@maple/components/GameIcon.vue'
import { categories, characters, inventory, update, expirationText,
  type Character, type Item, type Category, type Change, type Operation } from '@maple/api/inventory'
import ItemDialog from './ItemDialog.vue'
import messages from './messages'

defineOptions({ name: 'InventoryManagement' })
const { t, locale } = useI18n({ useScope: 'local', messages })
import { useNativeAction } from '@maple/utils/operation'
const native = useNativeAction('inventory')
const allowed = computed(() => native('list', 'game:inventory:list'))
const id = ref(''), name = ref(''), filter = ref('')
const invalid = ref(false), finding = ref(false), failed = ref(false)
const loading = ref(false), readFailed = ref(false), saving = ref(false), uncertain = ref(false)
const players = ref<Character[]>([]), total = ref(0), page = ref(1)
const selected = ref<Character>()
const tab = ref<Category>(-1)
const items = ref<Item[]>([])
const missing = ref(new Set<number>())
const dialog = ref<{ item: Item; action: Operation }>()
const icons = String(import.meta.env.VITE_API_BASE || (import.meta.env.DEV ? '/api' : '')).replace(/\/$/, '') + '/game-assets/item/'
const results = computed(() => {
  const q = filter.value.trim().toLowerCase()
  return q ? items.value.filter(row => row.itemName?.toLowerCase().includes(q) || String(row.itemId).includes(q)) : items.value
})
const grid = ref(false)
const gridPage = ref(1)
const picked = ref<Item>()
// Preserve real positions for normal inventories. Worn items use negative, non-contiguous slots.
const cells = computed(() => {
  const rows = results.value
  if (tab.value < 0 || filter.value.trim() || rows.some(x => x.position < 1 || x.position > 1000) ||
    new Set(rows.map(x => x.position)).size !== rows.length) return rows
  const slots: Item[] = []
  for (const row of rows) slots[row.position - 1] = row
  return slots
})
const visibleSlots = computed(() => Array.from({ length: 24 }, (_, i) => cells.value[(gridPage.value - 1) * 24 + i]))
watch([items, filter, grid], () => { gridPage.value = 1; picked.value = undefined })
watch(gridPage, () => { picked.value = undefined })
let query: { characterId?: number; characterName: string } = { characterName: '' }
let directory: AbortController | undefined, book: AbortController | undefined
let active = true

function clearItems() {
  book?.abort()
  dialog.value = undefined
  items.value = []
  loading.value = readFailed.value = false
}
function search(reset = false) {
  if (reset) id.value = name.value = ''
  invalid.value = !!id.value && (!/^[1-9]\d*$/.test(id.value) || Number(id.value) > 2147483647)
  if (invalid.value) return
  query = { characterId: id.value ? Number(id.value) : undefined, characterName: name.value.trim() }
  void find(1)
}
async function find(next: number) {
  if (!allowed.value || saving.value) return
  directory?.abort()
  directory = new AbortController()
  const { signal } = directory
  clearItems()
  selected.value = undefined
  players.value = []
  failed.value = false
  finding.value = true
  page.value = next
  try {
    const data = await characters(query, next, signal)
    if (signal.aborted) return
    if (!data.records.length && next > 1) return find(1)
    total.value = data.total
    players.value = data.records
    if (players.value.length === 1) select(players.value[0])
  } catch {
    if (!signal.aborted) { total.value = 0; failed.value = true }
  } finally {
    if (!signal.aborted) finding.value = false
  }
}
function select(player: Character) {
  if (saving.value) return
  selected.value = player
  filter.value = ''
  void reload()
}
async function reload() {
  if (!allowed.value || saving.value || !selected.value) return
  const player = selected.value
  clearItems()
  book = new AbortController()
  const { signal } = book
  loading.value = true
  try {
    const data = await inventory(player.characterId, tab.value, signal)
    if (signal.aborted) return
    player.online = data.online
    items.value = data.items
  } catch {
    if (!signal.aborted) readFailed.value = true
  } finally {
    if (!signal.aborted) loading.value = false
  }
}
function changeTab(value: string | number) {
  if (saving.value || tab.value === value) return
  tab.value = Number(value) as Category
  filter.value = ''
  void reload()
}
function fallback(row: Item) {
  if (row.equipment) return Math.floor(row.itemId / 10000) === 100 ? 'helm' : 'sword'
  if (row.inventoryType === 2) return row.itemId < 2030000 ? 'potion' : 'scroll'
  return row.inventoryType === 5 ? 'gift' : row.inventoryType === 3 ? 'chest' : 'bag'
}
function may(row: Item, action: Operation) {
  if (!allowed.value || !selected.value || row.characterId !== selected.value.characterId ||
    row.inventoryType !== tab.value || loading.value || saving.value || readFailed.value || !items.value.includes(row)) return false
  if (action === 'view') return true
  if (selected.value.online) return false
  if (action === 'remove') return row.removable && native('remove', 'game:inventory:remove')
  if (action === 'equipment') return row.editable && !!row.equipment && native('equipment', 'game:equipment:edit')
  return row.editable && Math.abs(tab.value) !== 1 && !row.equipment && native('edit', 'game:inventory:edit')
}
function show(item: Item, action: Operation) {
  if (may(item, action)) dialog.value = { item, action }
}
async function confirm(change: Change) {
  const current = dialog.value
  if (!current || current.action !== change.action || !may(current.item, change.action)) return
  saving.value = true
  uncertain.value = false
  try {
    await update(current.item, change)
    if (active && allowed.value) ElMessage.success(t('success'))
  } catch {
    uncertain.value = true
  } finally {
    saving.value = false
    dialog.value = undefined
    if (active && allowed.value) void reload()
  }
}
watch(allowed, ok => {
  if (ok) void find(1)
  else { directory?.abort(); clearItems(); selected.value = undefined; players.value = [] }
})
onMounted(() => void find(1))
onBeforeUnmount(() => { active = false; directory?.abort(); book?.abort() })
</script>

<template>
  <section class="page-panel inventory" data-testid="inventory">
    <el-alert v-if="!allowed" type="error" :closable="false" :title="t('denied')" />
    <template v-else>
      <form class="filters" @submit.prevent="search()">
        <label>{{ t('cid') }}<el-input v-model.trim="id" id="inv-cid" inputmode="numeric" maxlength="10" clearable /></label>
        <label>{{ t('name') }}<el-input v-model="name" id="inv-name" maxlength="32" clearable /></label>
        <div><el-button type="primary" native-type="submit" :icon="Search" :loading="finding" :disabled="saving">{{ t('search') }}</el-button>
          <el-button :disabled="saving" @click="search(true)">{{ t('reset') }}</el-button></div>
      </form>
      <p v-if="invalid" role="alert" class="error">{{ t('invalid') }}</p>
      <el-alert v-if="uncertain" type="warning" :title="t('failed')" @close="uncertain = false" />
      <div class="workspace">
        <div v-loading="finding" class="directory">
          <h3>{{ t('characters') }} <span>{{ total }}</span></h3>
          <el-button v-if="failed" @click="find(page)">{{ t('retry') }}</el-button>
          <p v-else-if="!finding && !players.length">{{ t('empty') }}</p>
          <div v-else class="roster">
            <button v-for="c in players" :key="c.characterId" class="character" :disabled="saving"
              :data-testid="'inv-player-' + c.characterId" :aria-pressed="selected?.characterId === c.characterId" @click="select(c)">
              <strong>{{ c.characterName }}</strong>
              <small :class="{ online: c.online }">{{ t(c.online ? 'active' : 'inactive') }}</small>
              <span>#{{ c.characterId }} · {{ t('world', { id: c.world }) }}</span>
            </button>
          </div>
          <el-pagination v-if="total > 10 && !failed" small layout="prev, slot, next" :page-size="10" :total="total"
            :current-page="page" :disabled="saving || finding" @current-change="find">
            <span>{{ t('page', { n: page }) }}</span>
          </el-pagination>
        </div>
        <div v-if="!selected" class="choose"><GameIcon kind="bag" width="36" />{{ t('choose') }}</div>
        <div v-else class="sheet">
          <header><h2>{{ selected.characterName }} <small>#{{ selected.characterId }} · {{ t('world', { id: selected.world }) }}</small></h2>
            <el-button data-testid="inv-refresh" :icon="Refresh" :loading="loading" :disabled="saving" @click="reload">{{ t('refresh') }}</el-button>
          </header>
          <el-tabs :model-value="tab" @update:model-value="changeTab">
            <el-tab-pane v-for="[key, label] in categories" :key="key" :name="key" :label="t(label)" :disabled="saving" />
          </el-tabs>
          <el-alert v-if="readFailed" type="error" :closable="false" :title="t('unavailable')" />
          <div v-else v-loading="loading" class="contents">
            <el-alert v-if="selected.online" :title="t('persisted')" type="warning" :closable="false" />
            <div class="tools">
              <span>{{ t('count', { n: items.length }) }} · {{ selected.online ? t('active') : t('offline') }}</span>
              <el-radio-group v-model="grid" size="small" data-testid="inv-mode">
                <el-radio-button :value="false">{{ t('table') }}</el-radio-button>
                <el-radio-button :value="true">{{ t('grid') }}</el-radio-button>
              </el-radio-group>
              <el-input v-model="filter" data-testid="inv-filter" :prefix-icon="Search" :placeholder="t('filter')" clearable />
            </div>
            <div v-if="grid" class="bag-layout">
              <div class="slot-panel">
                <div class="slots" data-testid="inv-grid">
                  <button v-for="(cell, i) in visibleSlots" :key="i" class="slot" :disabled="!cell"
                    :title="cell ? cell.itemName || String(cell.itemId) : t('blank')"
                    :data-testid="cell ? 'inv-slot-' + cell.id : undefined"
                    :aria-pressed="!!cell && picked?.id === cell.id" @click="picked = cell">
                    <template v-if="cell">
                      <img v-if="!missing.has(cell.itemId)" :src="icons + cell.itemId + '.png'" :alt="cell.itemName"
                        width="32" height="32" @error="missing.add(cell.itemId)" />
                      <GameIcon v-else :kind="fallback(cell)" width="30" />
                      <small v-if="cell.quantity > 1">{{ cell.quantity }}</small>
                    </template>
                  </button>
                </div>
                <el-pagination v-if="cells.length > 24" v-model:current-page="gridPage" :total="cells.length"
                  :page-size="24" layout="prev, slot, next" small><span>{{ t('page',{ n:gridPage }) }}</span></el-pagination>
              </div>
              <div v-if="picked" class="summary">
                <h3>{{ picked.itemName || t('notNamed') }}</h3>
                <p>{{ t('itemId') }} {{ picked.itemId }} · {{ t('slot') }} {{ picked.position }}</p>
                <p>{{ t('quantity') }} {{ picked.quantity }} · {{ expirationText(picked,locale,t('permanent')) }}</p>
                <el-button type="primary" @click="show(picked,'view')">{{ t('view') }}</el-button>
                <el-button v-if="picked.equipment && native('equipment', 'game:equipment:edit')" :disabled="!may(picked,'equipment')"
                  @click="show(picked,'equipment')">{{ t('gear') }}</el-button>
                <el-button v-else-if="Math.abs(tab) !== 1 && native('edit', 'game:inventory:edit')" :disabled="!may(picked,'edit')"
                  @click="show(picked,'edit')">{{ t('edit') }}</el-button>
                <el-button v-if="native('remove', 'game:inventory:remove')" type="danger" plain :disabled="!may(picked,'remove')"
                  @click="show(picked,'remove')">{{ t('remove') }}</el-button>
              </div>
              <p v-else>{{ t(results.length ? 'pick' : items.length ? 'noMatch' : 'noItems') }}</p>
            </div>
            <el-table v-else :data="results" row-key="id" border max-height="540" :empty-text="t(items.length ? 'noMatch' : 'noItems')">
              <el-table-column prop="position" :label="t('slot')" width="64" />
              <el-table-column :label="t('item')" min-width="180">
                <template #default="{ row }">
                  <button class="item" :data-testid="'inv-item-' + row.id" @click="show(row as Item, 'view')">
                    <img v-if="!missing.has(row.itemId)" :src="icons + row.itemId + '.png'" alt="" width="30" height="30"
                      loading="lazy" @error="missing.add(row.itemId)" />
                    <GameIcon v-else :kind="fallback(row as Item)" width="28" />
                    <span>{{ row.itemName || t('notNamed') }}<small>{{ row.itemId }}</small></span>
                  </button>
                </template>
              </el-table-column>
              <el-table-column prop="quantity" :label="t('quantity')" width="72" />
              <el-table-column :label="t('expiration')" min-width="148">
                <template #default="{ row }">{{ expirationText(row as Item, locale, t('permanent')) }}</template>
              </el-table-column>
              <el-table-column :label="t('actions')" :min-width="locale === 'en-US' ? 200 : 170" align="center">
                <template #default="{ row }">
                  <el-button link type="primary" @click="show(row as Item, 'view')">{{ t('view') }}</el-button>
                  <el-button v-if="row.equipment && native('equipment', 'game:equipment:edit')" link type="primary" :disabled="!may(row as Item,'equipment')"
                    :data-testid="'inv-equip-' + row.id" @click="show(row as Item,'equipment')">{{ t('gear') }}</el-button>
                  <el-button v-else-if="Math.abs(tab) !== 1 && native('edit', 'game:inventory:edit')" link type="primary"
                    :disabled="!may(row as Item,'edit')" :data-testid="'inv-edit-' + row.id" @click="show(row as Item,'edit')">{{ t('edit') }}</el-button>
                  <el-button v-if="native('remove', 'game:inventory:remove')" link type="danger" :disabled="!may(row as Item,'remove')"
                    :data-testid="'inv-delete-' + row.id" @click="show(row as Item,'remove')">{{ t('remove') }}</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
        </div>
      </div>
      <ItemDialog v-if="selected && dialog" v-bind="dialog" :player="selected" :saving="saving"
        @cancel="dialog = undefined" @confirm="confirm" />
    </template>
  </section>
</template>

<style scoped>
.inventory { container-type: inline-size; }
.filters, header, .tools { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; }
.filters { align-items: end; margin-bottom: 16px; }
.filters label { display: grid; gap: 4px; min-width: 0; width: min(100%,220px); }
.workspace { display: grid; grid-template-columns: 214px minmax(0,1fr); gap: 18px; margin-top: 12px; }
.sheet, .directory, .contents { min-width: 0; }
.directory { min-height: 110px; border: 1px solid var(--line); align-self: start; border-radius: 3px; overflow: hidden; }
.directory h3, .directory p { margin: 0; padding: 10px 12px; font-size: 14px; }
.directory h3 { background: var(--frame); display: flex; justify-content: space-between; }
.character, .item { border: 0; font: inherit; color: var(--ink); background: transparent; text-align: left; cursor: pointer; }
.character { width: 100%; display: grid; grid-template-columns: minmax(0,1fr) auto; align-items: center;
  padding: 9px 12px; gap: 3px; border-bottom: 1px solid var(--line); }
.character:hover, .character[aria-pressed=true] { background: var(--soft); }
.character[aria-pressed=true] { box-shadow: inset 3px 0 var(--tab-rose); }
.character strong { overflow-wrap: anywhere; }
.character span, small, .tools { color: var(--muted); font-size: 12px; font-weight: 400; }
.character span { grid-column: 1/-1; }
.online { color: var(--el-color-success); }
.el-pagination { justify-content: center; padding: 6px 0; }
.choose { display: flex; justify-content: center; align-items: center; flex-direction: column; gap: 10px;
  min-height: 180px; color: var(--muted); background: var(--paper); border: 1px solid var(--line); }
header, .tools { justify-content: space-between; margin-bottom: 12px; }
h2 { font-size: 16px; margin: 0; overflow-wrap: anywhere; }
.tools { margin-top: 10px; }
.tools .el-input { width: min(100%,225px); }
.item { display: flex; align-items: center; gap: 9px; padding: 0; overflow-wrap: anywhere; }
.item img { object-fit: contain; image-rendering: pixelated; }
.item small { display: block; }
.item:hover { color: var(--el-color-primary); }
.bag-layout { display: flex; align-items: flex-start; flex-wrap: wrap; gap: 18px; }
.slot-panel { width: min(100%,228px); }
.slots { display: grid; grid-template-columns: repeat(4,minmax(0,1fr)); gap: 4px; padding: 8px; border: 1px solid var(--edge); background: var(--frame); border-radius: 4px; }
.slot { display: grid; place-items: center; position: relative; padding: 2px; aspect-ratio: 1;
  border: 1px solid var(--edge); background: var(--paper); border-radius: 3px; cursor: pointer; }
.slot:disabled { background: var(--soft); cursor: default; }
.slot:not(:disabled):hover { border-color: var(--accent); }
.slot[aria-pressed=true] { box-shadow: inset 0 0 0 2px var(--tab-rose); }
.slot img { object-fit: contain; image-rendering: pixelated; }
.slot small { position: absolute; right: 1px; bottom: 1px; padding: 0 2px; background: var(--paper); font-size: 11px; }
.summary { min-width: 0; flex: 1 1 225px; padding: 12px; border: 1px solid var(--line); background: var(--paper); overflow-wrap: anywhere; }
.summary h3 { margin: 0; }
.summary .el-button { margin: 3px; }
.error { color: var(--el-color-danger); }
@container (max-width: 830px) {
  .workspace { grid-template-columns: minmax(0,1fr); }
  .roster { display: flex; overflow-x: auto; }
  .character { min-width: 168px; flex: 1; border-right: 1px solid var(--line); }
  .filters label { flex: 1 1 125px; }
}
</style>
