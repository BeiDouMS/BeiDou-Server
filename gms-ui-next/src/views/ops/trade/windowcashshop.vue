<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { menuPath } from '@maple/router/catalog'
import { useCatalog } from './windowCatalog'
import WindowStock from './WindowStock.vue'
defineOptions({ name: 'TradeWindowCashShop' })

const { t, can, canOpen, busy, invalid, read, tree, selectedId, selected, stock, selectedItems, editing, draft, parents, reload,
  edit, save, remove, move, report, reportTitle, warning, reportValues, execute } = useCatalog()
const filter = ref('')
const filtered = computed(() => tree.value.filter(({ cat }) => !filter.value ||
  (cat.name + ' ' + cat.id).toLowerCase().includes(filter.value.toLowerCase())))
const jobs = computed(() => [
  ['importTsv?onlyIfEmpty=true', t('导入 TSV','Import TSV'), t('仅限空目录，导入后重载。','Requires an empty catalog. Reloads after import.')],
  ['refreshNamesFromWz', t('刷新名称','Refresh names'), t('用 WZ 覆盖已有商品中文名并重载。','Overwrite product names from WZ and reload.')],
  ['seedDefaults', t('初始化默认目录','Seed defaults'), t('写入基础分类和坐骑商品并重载，S9 跳过 XY 玩法入口。','Seed categories and mounts, then reload. XY is skipped on S9.')],
  ['seedMountCatalog', t('同步坐骑目录','Sync mounts'), t('写入坐骑、鞍具、消耗品，清理错链并重载。','Update mounts, saddles and consumables. Remove incorrect links and reload.')]
])
const iconScope = ref<'items' | 'category' | 'all'>('category')
const force = ref(false)
watch(selectedId, () => { selectedItems.value = [] }, { flush: 'sync' })
function syncIcons() {
  const data: { mode: string; itemIds?: number[]; categoryId?: number } = { mode: force.value ? 'force' : 'fillEmpty' }
  let label = t('全部商品','All products')
  if (iconScope.value === 'category') {
    if (!selected.value) return invalid()
    data.categoryId = selected.value.id
    label = '#' + data.categoryId + ' ' + selected.value.name
  } else if (iconScope.value === 'items') {
    if (!selectedItems.value.length) return invalid(t('请先选择商品','Select products first'))
    data.itemIds = [...selectedItems.value]
    label = t('所选商品','Selected items') + ' × ' + data.itemIds.length
  }
  return execute('publish', 'syncIcons', (force.value ? t('强制覆盖图标','Overwrite icons') : t('补齐缺失图标','Fill missing icons')) + ' · ' + label, data)
}
</script>

<template>
  <section class="page-panel trade-panel">
    <div class="trade-bar">
      <el-button :disabled="busy" :loading="read.loading.value" @click="reload">{{ t('刷新','Refresh') }}</el-button>
      <el-button v-if="can('edit')" type="primary" :disabled="busy || !read.data.value" @click="edit()">{{ t('新增分类','Add category') }}</el-button>
      <el-button v-if="can('publish')" :disabled="busy || !read.data.value" @click="execute('publish', 'reload', t('用数据库内容重载整个在线商城','Reload the entire live shop from the database'))">{{ t('全量热重载','Reload shop') }}</el-button>
      <router-link v-if="canOpen('/client/windowCashShopSync')" :to="menuPath('/client/windowCashShopSync')">{{ t('客户端同步','Client sync') }}</router-link>
      <router-link v-if="canOpen('/client/assetHub')" :to="menuPath('/client/assetHub')">{{ t('资源管理','Assets') }}</router-link>
    </div>
    <el-collapse v-if="can('publish')">
      <el-collapse-item :title="t('目录维护与图标同步','Catalog maintenance and icon sync')" name="tools">
        <div class="trade-bar">
          <el-button v-for="[path,label,detail] in jobs" :key="path" :disabled="busy || !read.data.value" @click="execute('publish', path, label + ' · ' + detail)">{{ label }}</el-button>
        </div>
        <div class="trade-bar icons">
          <el-select v-model="iconScope" :disabled="busy" :aria-label="t('图标同步范围','Icon scope')">
            <el-option value="items" :label="t('勾选商品','Selection') + ' (' + selectedItems.length + ')'" />
            <el-option value="category" :label="t('当前分类','Current category')" />
            <el-option value="all" :label="t('全部商品','All products')" />
          </el-select>
          <el-checkbox v-model="force" :disabled="busy">{{ t('覆盖已有图标','Overwrite existing icons') }}</el-checkbox>
          <el-button :disabled="busy || !read.data.value" @click="syncIcons">{{ t('同步图标','Sync icons') }}</el-button>
        </div>
      </el-collapse-item>
    </el-collapse>
    <el-alert v-if="report" :type="warning ? 'warning' : 'info'" :title="t('上次操作回执','Last report') + ' · ' + reportTitle" :description="reportValues" @close="report=undefined" />
    <el-alert v-if="read.failed.value" type="error" :closable="false" :title="t('读取商城数据失败，请刷新','Failed to load the shop. Refresh to retry.')" />
    <div v-loading="read.loading.value" class="shop-grid">
      <aside>
        <el-input v-model.trim="filter" :placeholder="t('搜索分类名称或 ID','Filter by name or ID')" clearable />
        <nav :aria-label="t('商城分类','Categories')">
          <template v-for="({cat, depth}, index) in filtered" :key="cat.id">
            <div v-if="!index || filtered[index-1].cat.legacyTab !== cat.legacyTab" class="tab"> {{ t('页签','Tab') }} {{ cat.legacyTab ?? '—' }}</div>
            <button type="button" :aria-pressed="selectedId === cat.id" :disabled="busy" :style="{paddingInlineStart: (8 + Math.min(4,depth)*12) + 'px'}" @click="selectedId = cat.id">
              {{ cat.name }} {{ cat.isHot ? '★' : '' }} <span>#{{ cat.id }} {{ cat.enabled ? '' : t('已停用','Off') }}</span>
            </button>
          </template>
          <el-empty v-if="!filtered.length" :image-size="50" :description="t('暂无分类','No categories')" />
        </nav>
      </aside>
      <div v-if="selected" class="stock">
        <div class="trade-bar">
          <h3>{{ selected.name }}</h3>
          <span class="trade-sub">#{{ selected.id }} · {{ selected.clickType }} · {{ selected.legacyTab ?? '—' }} / {{ selected.legacyCategory ?? '—' }}</span>
          <template v-if="can('edit')">
            <el-button link type="primary" :disabled="busy" @click="edit(selected)">{{ t('编辑分类','Edit category') }}</el-button>
            <el-button link :disabled="busy" @click="move(selected,-1)">{{ t('上移','Up') }}</el-button>
            <el-button link :disabled="busy" @click="move(selected,1)">{{ t('下移','Down') }}</el-button>
            <el-button link :disabled="busy" @click="save({...selected,enabled:selected.enabled ? 0 : 1})">{{ selected.enabled ? t('停用分类','Disable category') : t('启用分类','Enable category') }}</el-button>
          </template>
          <el-button v-if="can('remove')" link type="danger" :disabled="busy" @click="remove(selected)">{{ t('删除分类','Delete category') }}</el-button>
          <el-button v-if="can('publish')" link type="primary" :disabled="busy" @click="execute('publish','reloadCategory',t('重载在线商城分类','Reload live category') + ' #' + selected.id + ' ' + selected.name,selected.id)">{{ t('分类热重载','Reload category') }}</el-button>
        </div>
        <WindowStock :key="selected.id" :category="selected" :stock="stock" @selection="selectedItems = $event" @reload="reload"
          @import="(description, data) => execute('edit','importItems',description,data)" />
      </div>
    </div>
    <el-dialog v-model="editing" :title="t('分类设置','Category settings')" class="trade-dialog" append-to-body :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy">
      <el-form label-position="top" :disabled="busy" class="trade-form">
        <el-form-item :label="t('分类名称','Category name')"><el-input v-model="draft.name" /></el-form-item>
        <el-form-item :label="t('上级分类','Parent')">
          <el-select v-model="draft.parentId" filterable clearable :placeholder="t('顶级','Root')">
            <el-option v-for="cat in parents" :key="cat.id" :value="cat.id" :label="'#' + cat.id + ' ' + cat.name" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('点击行为','Click action')">
          <el-select v-model="draft.clickType" filterable><el-option v-for="item in read.data.value?.clicks" :key="item" :value="item" /></el-select>
        </el-form-item>
        <el-form-item :label="t('点击参数','Action parameter')"><el-input v-model="draft.clickParam" /></el-form-item>
        <el-form-item :label="t('准入道具 ID','Required item ID')"><el-input-number v-model="draft.gateItemId" :controls="false" :min="0" /></el-form-item>
        <el-form-item :label="t('排序','Order')"><el-input-number v-model="draft.sort" :min="0" /></el-form-item>
        <el-form-item :label="t('原页签 ID','Legacy tab')"><el-input-number v-model="draft.legacyTab" :min="0" /></el-form-item>
        <el-form-item :label="t('原分类 ID','Legacy category')"><el-input-number v-model="draft.legacyCategory" :min="0" /></el-form-item>
        <el-form-item class="full">
          <el-checkbox v-model="draft.enabled" :true-value="1" :false-value="0">{{ t('启用分类','Enabled') }}</el-checkbox>
          <el-checkbox v-model="draft.isHot" :true-value="1" :false-value="0">{{ t('热门','Hot') }}</el-checkbox>
        </el-form-item>
        <el-form-item :label="t('备注','Notes')" class="full"><el-input v-model="draft.remark" type="textarea" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="busy" @click="editing=false">{{ t('取消','Cancel') }}</el-button>
        <el-button v-if="can('edit')" type="primary" :loading="busy" @click="save(draft)">{{ t('保存','Save') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.icons { margin-top: 8px; }
a { color: var(--el-color-primary); font-size: 13px; }
.shop-grid { display: grid; gap: 12px; grid-template-columns: minmax(155px, 21%) minmax(0, 1fr); }
nav { margin-top: 6px; max-height: 63vh; overflow: auto; border: 1px solid var(--el-border-color); border-radius: 4px; }
nav button, .tab { display: block; width: 100%; text-align: left; padding: 8px; font: inherit; font-size: 13px; color: var(--el-text-color-primary); border: 0; overflow-wrap: anywhere; background: var(--el-bg-color); }
.tab { background: var(--el-fill-color); font-weight: bold; }
nav button span { font-size: 11px; opacity: .85; }
nav button:hover { cursor: pointer; background: var(--el-color-primary-light-9); }
nav button[aria-pressed=true] { background: #ee6688; color: #2c1420; }
.stock { display: grid; gap: 10px; grid-template-columns: minmax(0,1fr); align-content: start; }
@media (max-width: 760px) {
  .shop-grid { grid-template-columns: minmax(0,1fr); }
  nav { max-height: 145px; }
}
</style>
