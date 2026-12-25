<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import Fields from './Fields.vue'
import { fieldsOnly, useWorld, type Field, type Row, type Slug } from './world'

const p = defineProps<{
  slug: Slug; path: string; title: string; fields: Field[]
  noDelete?: boolean; noAdd?: boolean; check?: (data: Row) => string | undefined
}>()
const { api, can, t, write, writing, valid, query } = useWorld(p.slug)
const { result, loading, failed, load } = query(() => api.get<Row[]>(p.path + '/list'))
const dialog = ref(false)
const draft = ref<Row>({})
const filter = ref('')
const page = ref(1)
const filtered = computed(() => (result.value ?? []).filter(row => !filter.value ||
  p.fields.some(f => display(f, row).toLowerCase().includes(filter.value.toLowerCase()))))

function display(f: Field, row: Row) {
  const value = row[f.key]
  if (value == null || value === '') return '—'
  if (f.kind === 'rgb') return '#' + Number(value).toString(16).padStart(6, '0')
  if (f.kind === 'switch') return value === 1 ? t('启用', 'On') : t('停用', 'Off')
  return f.options?.find(o => o.value === value)?.label ?? String(value)
}
function start(row?: Row) {
  if (!can('edit') || writing.value || (row && row.id == null)) return
  draft.value = fieldsOnly(p.fields, row)
  dialog.value = true
}
function summary(row: Row) {
  return [p.title, row.id == null ? t('新增', 'New') : '#' + row.id, ...p.fields.slice(0, 3).map(f => display(f, row))].join(' · ')
}
async function save() {
  const row = { ...draft.value }
  if (!valid(p.fields, row)) return
  const error = p.check?.(row)
  if (error) return ElMessage.warning(error)
  await write('edit', t('保存并应用', 'Save and apply') + ' · ' + summary(row),
    () => api.post(p.path + '/save', row), async () => { dialog.value = false; await load() })
}
function remove(row: Row) {
  if (!Number.isSafeInteger(row.id) || Number(row.id) < 1) return
  void write('remove', t('确认删除', 'Delete') + ' · ' + summary(row),
    () => api.delete(p.path + '/delete/' + row.id), load)
}
onMounted(load)
defineExpose({ load })
</script>

<template>
  <section class="world-ops">
    <div class="world-bar">
      <strong>{{ title }}</strong>
      <el-input v-model.trim="filter" clearable :placeholder="t('搜索全部字段', 'Search all fields')" @input="page = 1" />
      <el-button :loading="loading" :disabled="writing" @click="load">{{ t('刷新', 'Refresh') }}</el-button>
      <el-button v-if="!noAdd && can('edit')" type="primary" :disabled="loading || writing || failed" @click="start()">{{ t('新增', 'Add') }}</el-button>
    </div>
    <el-alert v-if="failed" type="error" :closable="false" :title="t('加载失败，请刷新', 'Load failed. Refresh to retry.')" />
    <el-table v-loading="loading" :data="filtered.slice((page-1)*20, page*20)" size="small" border stripe>
      <el-table-column v-for="f in fields" :key="f.key" :label="f.label" :min-width="f.kind === 'text' ? 160 : 110" show-overflow-tooltip>
        <template #default="{ row }">{{ display(f, row) }}</template>
      </el-table-column>
      <el-table-column v-if="can('edit') || (!noDelete && can('remove'))" fixed="right" :label="t('操作', 'Actions')" width="130">
        <template #default="{ row }">
          <el-button v-if="can('edit')" link type="primary" :disabled="writing || failed || row.id == null" @click="start(row)">{{ t('编辑', 'Edit') }}</el-button>
          <el-button v-if="!noDelete && can('remove')" link type="danger" :disabled="writing || failed || row.id == null" @click="remove(row)">{{ t('删除', 'Delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-if="filtered.length > 20" v-model:current-page="page" :total="filtered.length" :page-size="20" layout="total,prev,pager,next" />
    <el-dialog v-model="dialog" :title="title" width="min(680px, 94vw)" :show-close="!writing" :close-on-click-modal="false"
      :close-on-press-escape="!writing" append-to-body destroy-on-close>
      <div class="world-ops"><Fields :fields="fields" :row="draft" :disabled="writing" /></div>
      <template #footer>
        <el-button :disabled="writing" @click="dialog = false">{{ t('取消', 'Cancel') }}</el-button>
        <el-button v-if="can('edit')" type="primary" :loading="writing" @click="save">{{ t('保存', 'Save') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>
