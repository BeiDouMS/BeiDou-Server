<script setup lang="ts">
import { useUserStore } from '@/store/modules/user'
const user = useUserStore()
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Link } from '@element-plus/icons-vue'
import { legacyUrl } from '@/utils/legacy'
import { listCharacters, type Account, type Character } from './api'
import messages from './messages'

const props = defineProps<{ account: Account }>()
defineEmits<{ closed: [] }>()
const { t } = useI18n({ useScope: 'local', messages })
const visible = ref(true)
const characters = ref<Character[]>([])
const loading = ref(false)
const failed = ref(false)
const pending = new AbortController()
const fields = [
  'id', 'name', 'nick', 'characterslots', 'createdat', 'lastlogin',
  'nxCredit', 'maplePoint', 'nxPrepaid', 'rewardpoints', 'votepoints'
] as const

async function loadCharacters() {
  loading.value = true
  failed.value = false
  try {
    characters.value = await listCharacters(props.account.id, pending.signal)
  } catch {
    if (!pending.signal.aborted) failed.value = true
  } finally {
    loading.value = false
  }
}
onMounted(loadCharacters)
onBeforeUnmount(() => pending.abort())
</script>

<template>
  <el-drawer v-model="visible" append-to-body size="min(760px, 100%)"
    :title="t('detailTitle') + ' · ' + account.name" @closed="$emit('closed')">
    <dl class="summary">
      <div v-for="key in fields" :key="key">
        <dt>{{ t(key) }}</dt>
        <dd>{{ account[key] === '' ? '—' : account[key] ?? '—' }}</dd>
      </div>
      <div>
        <dt>{{ t('status') }}</dt>
        <dd><el-tag :type="account.banned ? 'danger' : 'success'" size="small">
          {{ t(account.banned ? 'banned' : 'normal') }}
        </el-tag></dd>
      </div>
      <div v-if="account.banned" class="reason">
        <dt>{{ t('reason') }}</dt>
        <dd>{{ account.banreason || '—' }}</dd>
      </div>
    </dl>
    <h3>{{ t('characters') }}</h3>
    <el-alert v-if="failed" type="error" :closable="false" show-icon :title="t('characterError')">
      <el-button type="primary" link @click="loadCharacters">{{ t('retry') }}</el-button>
    </el-alert>
    <el-table v-else v-loading="loading" :data="characters" :empty-text="t('noCharacters')" row-key="id" size="small" stripe>
      <el-table-column prop="name" :label="t('characterName')" fixed width="122" show-overflow-tooltip />
      <el-table-column prop="id" :label="t('characterId')" width="104" />
      <el-table-column :label="t('login')" width="102">
        <template #default="{ row }">
          <el-tag :type="row.online ? 'success' : 'info'" size="small">{{ t(row.online ? 'online' : 'offline') }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="level" :label="t('level')" width="60" />
      <el-table-column prop="jobName" :label="t('job')" min-width="110" show-overflow-tooltip />
      <el-table-column prop="worldName" :label="t('world')" min-width="100" show-overflow-tooltip />
      <el-table-column prop="gm" :label="t('gm')" width="80" />
      <el-table-column prop="meso" :label="t('meso')" width="112" />
      <el-table-column prop="fame" :label="t('fame')" width="82" />
      <el-table-column prop="createdate" :label="t('created')" width="175" />
    </el-table>
    <template #footer>
      <p v-if="user.root">{{ t('legacyHint') }}</p>
      <el-link v-if="user.root" :href="legacyUrl('/account/list')" target="_blank" rel="noopener noreferrer" :icon="Link" type="primary">
        {{ t('legacy') }}
      </el-link>
    </template>
  </el-drawer>
</template>

<style scoped>
.summary {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(184px, 100%), 1fr));
  gap: 16px;
  padding: 16px;
  margin: 0;
  border-radius: var(--el-border-radius-base);
  background: var(--el-fill-color-light);
}
dt, p { color: var(--el-text-color-secondary); font-size: 13px; }
dd { margin: 6px 0 0; overflow-wrap: anywhere; color: var(--el-text-color-primary); }
.reason { grid-column: 1 / -1; }
h3 { font-size: 16px; margin: 24px 0 12px; }
p { margin: 0 0 8px; }
</style>
