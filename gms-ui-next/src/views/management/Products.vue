<script setup lang="ts">
import { computed, ref } from 'vue'
import { useNativeAction } from '@maple/utils/operation'
import request from '@maple/utils/request'
import { commerce, kinds, amountText, useOperations } from './operations'
const native = useNativeAction('products')
defineOptions({ name: 'Products' })

interface Product {
  id?: number; kind: string; title: string; description: string; price: number; amount: number
  durationDays: number; giftBagId: number | null; version: number; enabled: boolean
}
const products = ref<Product[]>([])
const draft = ref<Product>()
const wasLive = ref(false)
const canPublish = computed(() => native('publish', 'game:product:publish'))
const filter = ref('')
const visible = computed(() => products.value.filter(row => !filter.value || filter.value === row.kind))
const { t, label, loading, pending, failed, refresh, submit } = useOperations(async signal => {
  products.value = await request.get<Product[]>(commerce + 'products', { signal })
}, () => draft.value = undefined)
function open(row?: Product) {
  if (!native('edit', 'game:product:edit')) return
  if (row?.enabled && !canPublish.value) return
  wasLive.value = !!row?.enabled
  draft.value = row ? { ...row } : { title: '', description: '', price: 0, amount: 0, durationDays: 0,
    giftBagId: null, enabled: false, version: 0, kind: filter.value || 'GIFT' }
}
const bag = (kind: string) => ['GIFT','EXCHANGE'].includes(kind)
const valid = computed(() => {
  const p = draft.value
  if (!p || !p.title.trim() || (p.kind !== 'GIFT' && !(p.price > 0))) return false
  if (bag(p.kind)) return Number(p.giftBagId) > 0
  return p.kind === 'MEMBER' ? p.durationDays > 0 : p.amount > 0
})
function save(row: Product) {
  if (!valid.value || !native('edit', 'game:product:edit')) return
  const publish = row.enabled || wasLive.value
  if (publish && !canPublish.value) return
  const data = { ...row, giftBagId: bag(row.kind) ? row.giftBagId : null, price: row.kind === 'GIFT' ? 0 : row.price,
    durationDays: row.kind === 'MEMBER' ? row.durationDays : 0, amount: row.kind === 'TOPUP' ? row.amount : 0 }
  const change = row.enabled ? t('saveAndPublish') : t('saveAsUnpublished')
  const price = row.kind === 'TOPUP' ? amountText(data.price) : data.price + t('pointsLabel')
  void submit(commerce + (publish ? 'products/publish' : 'products'), data, change + ' · ' + row.title + ' · ' + price + '?')
}
</script>
<template>
  <section class="page-panel ops">
    <div class="ops-heading"><h2>{{ t('products') }}</h2>
      <el-button v-if="native('edit', 'game:product:edit')" type="primary" @click="open()">{{ t('newProduct') }}</el-button>
    </div>
    <p class="muted">{{ t('linkGiftsToEnabledGameBundles') }}</p>
    <div class="filters">
      <el-select v-model="filter" clearable :placeholder="t('allTypes')"><el-option v-for="k in kinds" :key="k" :value="k" :label="label(k)" /></el-select>
      <el-button :loading="loading" @click="refresh">{{ t('refresh') }}</el-button>
    </div>
    <el-alert v-if="failed" type="error" :closable="false" :title="t('loadFailedRefreshToRetryLabel')" />
    <el-table v-else v-loading="loading" :data="visible" stripe row-key="id">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column :label="t('product')" min-width="210">
        <template #default="{ row }">{{ row.title }}<div class="muted">{{ row.description }}</div></template>
      </el-table-column>
      <el-table-column :label="t('type')" width="135"><template #default="{ row }">{{ label(row.kind) }}</template></el-table-column>
      <el-table-column :label="t('price')" width="135">
        <template #default="{ row }">{{ row.kind === 'TOPUP' ? amountText(row.price) : row.price + t('pts') }}</template>
      </el-table-column>
      <el-table-column :label="t('reward')" min-width="140">
        <template #default="{ row }">{{ bag(row.kind) ? t('bundle') + row.giftBagId : row.kind === 'MEMBER' ? row.durationDays + t('days') : row.amount + t('pointsLabel') }}</template>
      </el-table-column>
      <el-table-column :label="t('status')" width="120"><template #default="{ row }">
        <el-tag :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? t('liveLabel') : t('offline') }}</el-tag>
      </template></el-table-column>
      <el-table-column v-if="native('edit', 'game:product:edit')" :label="t('actions')" width="90"><template #default="{ row }">
        <el-button v-if="!row.enabled || canPublish" link type="primary" @click="open(row as Product)">{{ t('edit') }}</el-button>
      </template></el-table-column>
    </el-table>
    <el-dialog class="ops-dialog" :model-value="!!draft" :title="t('productSettings')" :close-on-click-modal="false" @close="draft = undefined">
      <el-form v-if="draft" class="ops-form" :disabled="pending" label-position="top">
        <div class="fields">
          <el-form-item :label="t('type')">
            <el-select v-model="draft.kind" :disabled="!!draft.id" @change="draft.price = 0"><el-option v-for="k in kinds" :key="k" :value="k" :label="label(k)" /></el-select>
          </el-form-item>
          <el-form-item :label="t('titleLabel')"><el-input v-model="draft.title" maxlength="80" /></el-form-item>
        </div>
        <el-form-item :label="t('description')"><el-input v-model="draft.description" type="textarea" maxlength="300" :rows="3" show-word-limit /></el-form-item>
        <div class="fields">
          <el-form-item v-if="draft.kind !== 'GIFT'" :label="draft.kind === 'TOPUP' ? t('priceCNYCents') : t('costInPoints')">
            <el-input-number v-model="draft.price" :min="1" :max="2147483647" :precision="0" />
          </el-form-item>
          <el-form-item v-if="bag(draft.kind)" :label="t('bundleID')"><el-input-number v-model="draft.giftBagId" :min="1" :precision="0" /></el-form-item>
          <el-form-item v-if="draft.kind === 'MEMBER'" :label="t('membershipDays')"><el-input-number v-model="draft.durationDays" :min="1" :max="3660" :precision="0" /></el-form-item>
          <el-form-item v-if="draft.kind === 'TOPUP'" :label="t('pointsCredited')"><el-input-number v-model="draft.amount" :min="1" :max="2147483647" :precision="0" /></el-form-item>
        </div>
        <el-form-item v-if="canPublish"><el-switch v-model="draft.enabled" :active-text="t('publishInPlayerCenter')" /></el-form-item>
        <el-button type="primary" :loading="pending" :disabled="!valid" @click="save(draft)">{{ t('saveProduct') }}</el-button>
      </el-form>
    </el-dialog>
  </section>
</template>
