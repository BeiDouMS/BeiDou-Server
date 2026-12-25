<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useNativeAction } from '@maple/utils/operation'
import request from '@maple/utils/request'
import { useOperations, type Page } from './operations'

const native = useNativeAction('content')
defineOptions({ name: 'Content' })
interface Article {
  id?: number; version?: number; category: string; locale: string; sortOrder: number
  title: string; body: string; enabled: boolean; createdBy?: string; updatedBy?: string; updatedAt?: string
}
const base = '/management/v1/content/'
const categories = ['notice', 'play', 'guide']
const languages = ['zh-CN', 'en-US']
const filter = reactive({ page: 1, size: 20, category: '', locale: '' })
const list = ref<Page<Article>>({ records: [], totalRow: 0 })
const draft = ref<Article>()
const reading = ref(false)
const { user, t, label, loading, failed, pending, refresh, submit } = useOperations(async signal => {
  list.value = await request.get<Page<Article>>(base + 'list', { params: { ...filter }, signal })
}, () => draft.value = undefined)
function open(row?: Article, readOnly = false) {
  if (!readOnly && !native('edit', 'game:content:edit')) return
  reading.value = readOnly
  draft.value = row ? { ...row } : { title: '', body: '', enabled: false, sortOrder: 0,
    category: filter.category || 'notice', locale: filter.locale || 'zh-CN' }
}
function save(row: Article) {
  if (reading.value || !native('edit', 'game:content:edit')) return
  const { id, version, category, locale, title, body, sortOrder } = row
  void submit(base + 'save', { id, version, category, locale, title, body, sortOrder })
}
function change(row: Article, remove = false) {
  if (remove ? !native('remove', 'game:content:remove') : !native('publish', 'game:content:publish')) return
  const action = remove ? t('archive') : row.enabled ? t('withdraw') : t('publish')
  void submit(base + (remove ? 'delete' : 'publish'), { id: row.id, version: row.version,
    enabled: remove ? undefined : !row.enabled }, action + ' «' + row.title + '» ?')
}
function search() { filter.page = 1; void refresh() }
</script>
<template>
  <section class="page-panel ops">
    <div class="ops-heading">
      <h2>{{ t('content') }}</h2>
      <el-button v-if="native('edit', 'game:content:edit')" type="primary" @click="open()">{{ t('newDraft') }}</el-button>
    </div>
    <p class="muted">{{ t('publishEachLanguageSeparatelyASecond') }}</p>
    <div class="filters">
      <el-select v-model="filter.category" clearable :placeholder="t('allCategories')" @change="search">
        <el-option v-for="key in categories" :key="key" :label="label(key)" :value="key" />
      </el-select>
      <el-select v-model="filter.locale" clearable :placeholder="t('allLanguages')" @change="search">
        <el-option v-for="key in languages" :key="key" :value="key" />
      </el-select>
      <el-button :loading="loading" @click="refresh">{{ t('refresh') }}</el-button>
    </div>
    <el-alert v-if="failed" type="error" :closable="false" :title="t('loadFailedRefreshToRetry')" />
    <el-table v-else v-loading="loading" :data="list.records" row-key="id" stripe>
      <el-table-column :label="t('title')" min-width="210">
        <template #default="{ row }"><el-button link type="primary" @click="open(row as Article, true)">{{ row.title }}</el-button></template>
      </el-table-column>
      <el-table-column :label="t('channel')" width="120">
        <template #default="{ row }">{{ label(row.category) }} · {{ row.locale }}</template>
      </el-table-column>
      <el-table-column :label="t('status')" width="104">
        <template #default="{ row }"><el-tag :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? t('live') : t('draft') }}</el-tag></template>
      </el-table-column>
      <el-table-column :label="t('lastEdit')" width="190">
        <template #default="{ row }">{{ row.updatedBy }}<div class="muted">{{ row.updatedAt }}</div></template>
      </el-table-column>
      <el-table-column :label="t('actions')" min-width="190">
        <template #default="{ row }">
          <el-button link @click="open(row as Article, true)">{{ t('read') }}</el-button>
          <template v-if="!row.enabled">
            <el-button v-if="native('edit', 'game:content:edit')" link type="primary" @click="open(row as Article)">{{ t('edit') }}</el-button>
            <el-button v-if="native('remove', 'game:content:remove')" link type="danger" :disabled="pending" @click="change(row as Article,true)">{{ t('archive') }}</el-button>
          </template>
          <el-button v-if="native('publish', 'game:content:publish')" link type="primary"
            :disabled="pending || (!row.enabled && [row.createdBy,row.updatedBy].includes(user.name))" @click="change(row as Article)">
            {{ row.enabled ? t('withdraw') : t('publish') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="filter.page" :page-size="20" :total="list.totalRow" layout="prev,pager,next,total" @current-change="refresh" />
    <el-dialog class="ops-dialog" :model-value="!!draft" :title="reading ? t('article') : t('editDraft')" :close-on-click-modal="false" @close="draft = undefined">
      <el-form v-if="draft" class="ops-form" label-position="top" :disabled="pending || reading">
        <div class="fields">
          <el-form-item :label="t('channel')"><el-select v-model="draft.category"><el-option v-for="k in categories" :key="k" :value="k" :label="label(k)" /></el-select></el-form-item>
          <el-form-item :label="t('language')"><el-select v-model="draft.locale"><el-option v-for="k in languages" :key="k" :value="k" /></el-select></el-form-item>
          <el-form-item :label="t('sort')"><el-input-number v-model="draft.sortOrder" :min="0" :max="9999" :precision="0" /></el-form-item>
        </div>
        <el-form-item :label="t('title')"><el-input v-model="draft.title" maxlength="100" show-word-limit /></el-form-item>
        <el-form-item :label="t('text')"><el-input v-model="draft.body" type="textarea" :rows="10" maxlength="12000" show-word-limit /></el-form-item>
        <el-button v-if="!reading" type="primary" :disabled="!draft.title.trim() || !draft.body.trim() || draft.sortOrder == null" :loading="pending" @click="save(draft)">{{ t('saveDraft') }}</el-button>
      </el-form>
    </el-dialog>
  </section>
</template>
