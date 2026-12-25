<template>
  <div class="container">
    <Breadcrumb />
    <a-card class="general-card" :title="$t('giftbag.title')">
      <a-alert style="margin-bottom:12px" type="info">{{ $t('giftbag.tip') }}</a-alert>
      <a-space style="margin-bottom:12px">
        <a-button type="primary" @click="openCreate">{{ $t('giftbag.add') }}</a-button>
        <a-button @click="load">{{ $t('button.search') }}</a-button>
      </a-space>
      <a-table row-key="id" :loading="loading" :data="rows" :pagination="{ pageSize: 20 }" :bordered="{ cell: true }">
        <template #columns>
          <a-table-column title="ID" data-index="id" :width="70" />
          <a-table-column :title="$t('giftbag.name')" data-index="name" />
          <a-table-column :title="$t('giftbag.mode')" data-index="exchangeMode">
            <template #cell="{ record }">{{ record.exchangeMode === 2 ? $t('giftbag.limited') : $t('giftbag.permanent') }}</template>
          </a-table-column>
          <a-table-column :title="$t('giftbag.price')" data-index="sponsorPrice" />
          <a-table-column :title="$t('giftbag.enabled')" data-index="enabled">
            <template #cell="{ record }">{{ record.enabled === 1 ? $t('giftbag.on') : $t('giftbag.off') }}</template>
          </a-table-column>
          <a-table-column :title="$t('giftbag.remark')" data-index="remark" />
          <a-table-column :title="$t('giftbag.operate')">
            <template #cell="{ record }">
              <a-space>
                <a-button size="mini" :disabled="!validId(record.id)" @click="openEdit(record)">{{ $t('button.edit') }}</a-button>
                <a-button size="mini" @click="doToggle(record.id)">{{ $t('giftbag.toggle') }}</a-button>
                <a-popconfirm :content="$t('giftbag.delete.confirm')" @confirm="doDelete(record.id)">
                  <a-button size="mini" status="danger">{{ $t('button.delete') }}</a-button>
                </a-popconfirm>
              </a-space>
            </template>
          </a-table-column>
        </template>
      </a-table>
    </a-card>
    <a-modal v-model:visible="dialog" :title="editing ? $t('giftbag.edit') : $t('giftbag.add')"
             :on-before-ok="submit" :on-before-cancel="canCancel" :ok-loading="saving" width="720px">
      <a-form ref="formRef" :model="form" :rules="rules" layout="vertical" :disabled="saving">
        <a-form-item :label="$t('giftbag.name')" field="name" required>
          <a-input v-model="form.name" :placeholder="$t('giftbag.name.ph')" />
        </a-form-item>
        <a-form-item :label="$t('giftbag.remark')" field="remark"><a-input v-model="form.remark" /></a-form-item>
        <a-form-item :label="$t('giftbag.mode')" field="exchangeMode">
          <a-select v-model="form.exchangeMode" @change="onModeChange">
            <a-option :value="1">{{ $t('giftbag.permanent') }}</a-option>
            <a-option :value="2">{{ $t('giftbag.limited') }}</a-option>
          </a-select>
        </a-form-item>
        <template v-if="form.exchangeMode === 2">
          <a-form-item :label="$t('giftbag.start')" field="exchangeStart" required>
            <a-date-picker v-model="form.exchangeStart" show-time format="YYYY-MM-DD HH:mm:ss"
                           value-format="YYYY-MM-DD HH:mm:ss" style="width:100%" />
          </a-form-item>
          <a-form-item :label="$t('giftbag.end')" field="exchangeEnd" required>
            <a-date-picker v-model="form.exchangeEnd" show-time format="YYYY-MM-DD HH:mm:ss"
                           value-format="YYYY-MM-DD HH:mm:ss" style="width:100%" />
          </a-form-item>
        </template>
        <a-form-item :label="$t('giftbag.price')" field="sponsorPrice">
          <a-input-number v-model="form.sponsorPrice" :min="0" style="width:100%" />
        </a-form-item>
        <a-form-item :label="$t('giftbag.reward')" :disabled="invalidJson || saving">
          <a-space direction="vertical" style="width:100%">
            <a-space>
              <span>{{ $t('giftbag.nx') }}</span><a-input-number v-model="reward.nx" :min="0" />
              <span>{{ $t('giftbag.maple') }}</span><a-input-number v-model="reward.maple" :min="0" />
              <span>{{ $t('giftbag.meso') }}</span><a-input-number v-model="reward.meso" :min="0" />
            </a-space>
            <div v-for="(it, idx) in reward.items" :key="idx" style="display:flex;gap:8px;align-items:center">
              <a-input-number v-model="it.id" :min="0" :placeholder="$t('giftbag.itemId')" />
              <a-input-number v-model="it.qty" :min="1" :placeholder="$t('giftbag.qty')" />
              <a-input-number v-model="it.period" :min="0" :placeholder="$t('giftbag.period')" />
              <a-button size="mini" status="danger" :disabled="saving" @click="reward.items.splice(idx,1)">{{ $t('button.delete') }}</a-button>
            </div>
            <a-button size="mini" :disabled="invalidJson || saving" @click="reward.items.push({id:0,qty:1,period:0})">{{ $t('giftbag.addItem') }}</a-button>
          </a-space>
        </a-form-item>
        <a-form-item :label="$t('giftbag.rewardJson')">
          <a-textarea :model-value="form.rewardJson" :rows="4" :error="invalidJson" @update:model-value="setRewardJson" />
          <span class="help">{{ $t(invalidJson ? 'giftbag.json.invalid' : 'giftbag.json.sync') }}</span>
        </a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>
<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import { useI18n } from 'vue-i18n';
import Breadcrumb from '@/components/breadcrumb/index.vue';
import { deleteGiftBag, listGiftBags, saveGiftBag, toggleGiftBag, GiftBagRecord } from '@/api/sponsorAdmin';
const { t } = useI18n();
const loading = ref(false);
const rows = ref<GiftBagRecord[]>([]);
const dialog = ref(false);
const editingId = ref<number>();
const editing = computed(() => editingId.value !== undefined);
const saving = ref(false);
const canCancel = () => !saving.value;
const formRef = ref();
interface RewardItem { id: number; qty: number; period: number }
const emptyReward = () => ({ nx: 0, maple: 0, meso: 0, items: [] as RewardItem[] });
const reward = ref(emptyReward());
const invalidJson = ref(false);
const form = ref<GiftBagRecord>({ name: '' });
const rules = {
  name: [{ required: true, message: t('giftbag.name.required') }],
  exchangeStart: [{ required: true, message: t('giftbag.start.required') }],
  exchangeEnd: [{ required: true, message: t('giftbag.end.required') }],
};
const onModeChange = () => {
  if (form.value.exchangeMode === 1) {
    form.value.exchangeStart = '';
    form.value.exchangeEnd = '';
  }
};

// 读取表格或手填 JSON 时必须替换整个奖励对象。仅用户修改数值控件才重写原文，
// 避免只改备注就改变关联商品已保存的奖励摘要。
watch(reward, (value, previous) => {
  if (value === previous && !invalidJson.value) {
    // 数量清空后写入 0 让服务端拒绝，不能省略该键而被默认为 1。
    form.value.rewardJson = JSON.stringify({
      nx: value.nx ?? 0, maple: value.maple ?? 0, meso: value.meso ?? 0,
      items: value.items.map(item => ({ id: item.id ?? 0, qty: item.qty ?? 0, period: item.period ?? 0 })),
    });
  }
}, { deep: true, flush: 'sync' });

function readReward(text: string) {
  const source = JSON.parse(text);
  const number = (n: unknown) => Number.isInteger(n) && Number(n) >= 0;
  if (!source || typeof source !== 'object' || Array.isArray(source)
    || Object.keys(source).some(key => !['nx', 'maple', 'meso', 'items'].includes(key))) return undefined;
  const { nx = 0, maple = 0, meso = 0, items = [] } = source;
  if (![nx, maple, meso].every(number) || !Array.isArray(items)) return undefined;
  const entries: RewardItem[] = [];
  for (const item of items) {
    if (!item || typeof item !== 'object' || Array.isArray(item)
      || Object.keys(item).some(key => !['id', 'qty', 'period'].includes(key))) return undefined;
    const { id, qty = 1, period = 0 } = item;
    if (![id, qty, period].every(number)) return undefined;
    entries.push({ id, qty, period });
  }
  return { nx, maple, meso, items: entries };
}

function setRewardJson(text: string) {
  form.value.rewardJson = text;
  let parsed;
  try { parsed = readReward(text); } catch { parsed = undefined; }
  invalidJson.value = !parsed;
  reward.value = parsed ?? emptyReward();
}

const load = async () => { loading.value = true; try { const { data } = await listGiftBags(); rows.value = data; } finally { loading.value = false; } };
const validId = (id?: number) => id !== undefined && Number.isSafeInteger(id) && id > 0;
function openForm(row?: GiftBagRecord) {
  if (saving.value || (row && !validId(row.id))) return;
  editingId.value = row?.id;
  // 每次打开都新建表单，ID、启停状态和创建人等服务端字段不进入表单。
  form.value = {
    name: row?.name ?? '', remark: row?.remark ?? '', sponsorPrice: row?.sponsorPrice ?? 0,
    exchangeMode: row?.exchangeMode ?? 1,
    exchangeStart: row?.exchangeMode === 2 ? row.exchangeStart ?? '' : '',
    exchangeEnd: row?.exchangeMode === 2 ? row.exchangeEnd ?? '' : '',
  };
  setRewardJson(row?.rewardJson ?? JSON.stringify(emptyReward()));
  dialog.value = true;
  nextTick(() => formRef.value?.clearValidate());
}
const openCreate = () => openForm();
const openEdit = (row: GiftBagRecord) => openForm(row);

async function submit() {
  if (saving.value || !dialog.value || !formRef.value) return false;
  saving.value = true;
  try {
    if (await formRef.value.validate()) return false;
    const { name, remark, sponsorPrice, exchangeMode, exchangeStart, exchangeEnd, rewardJson } = form.value;
    if (invalidJson.value || !rewardJson) {
      Message.error(t('giftbag.json.invalid'));
      return false;
    }
    if (exchangeMode === 2 && (!exchangeStart || !exchangeEnd || exchangeStart >= exchangeEnd)) {
      Message.error(t('giftbag.time.order'));
      return false;
    }
    // Axios 拦截器统一包装 requestId 和 data。永久礼包不提交历史日期。
    const payload: GiftBagRecord = { name, remark, sponsorPrice, exchangeMode, rewardJson };
    if (editingId.value !== undefined) payload.id = editingId.value;
    if (exchangeMode === 2) {
      payload.exchangeStart = exchangeStart;
      payload.exchangeEnd = exchangeEnd;
    }
    await saveGiftBag(payload);
    Message.success(t('message.success'));
    void load();
    return true;
  } catch {
    // 请求拦截器已显示服务端错误，保留当前表单便于核对。
    return false;
  } finally {
    saving.value = false;
  }
}
const doToggle = async (id: number) => { await toggleGiftBag(id); load(); };
const doDelete = async (id: number) => { try { await deleteGiftBag(id); Message.success(t('message.success')); load(); } catch (e: any) { Message.error(e?.response?.data?.message || e?.message || 'error'); } };
onMounted(load);
</script>
<script lang="ts">export default { name: 'GiftBag' };</script>
<style lang="less" scoped>
.help { color: var(--color-text-3); font-size: 12px; }
</style>
