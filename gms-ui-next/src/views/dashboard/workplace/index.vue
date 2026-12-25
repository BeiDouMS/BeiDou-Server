<template>
  <div class="workplace">
    <section class="page-panel status parchment">
      <div class="state">
        <GameIcon kind="map" width="36" />
        <div>
          <span>{{ locale === 'en-US' ? 'Game world' : '游戏世界' }}</span>
          <strong :class="{ running: online === true, stopped: online === false }">
            {{ t(online === undefined ? (loading ? 'loading' : 'unknown') : online ? 'online' : 'offline') }}
          </strong>
        </div>
      </div>
      <div class="metric"><span>{{ t('version') }}</span><strong>{{ version || t('unknown') }}</strong></div>
      <div class="metric"><span>{{ t('checked') }}</span><strong>{{ lastCheck || '—' }}</strong></div>
      <div class="status-actions">
        <el-button :icon="Refresh" :loading="loading" @click="refresh">{{ t('refresh') }}</el-button>
        <ServerControls />
      </div>
    </section>
    <section>
      <div class="tool-heading"><h2>{{ t('tools') }}</h2>
        <button class="maple-button" @click="planning = true"><GameIcon kind="book" width="17" />{{ t('road') }}</button>
      </div>
      <Roadmap v-model="planning" />
      <div v-if="quick.length" class="tools">
        <router-link v-for="item in quick" :key="item.path" :to="menuPath(item.path)" class="page-panel">
          <div class="slot"><GameIcon :kind="item.icon" width="26" /></div>
          <div><strong>{{ t(item.key) }}</strong><p>{{ t(details[item.view.name].tip) }}</p></div>
          <el-icon><ArrowRight /></el-icon>
        </router-link>
      </div>
    </section>
    <section class="page-panel directory">
      <header>
        <h2>{{ t('directory') }} <small>{{ results.length }}</small></h2>
        <el-input v-model="query" :placeholder="t('searchTip')" :prefix-icon="Search" clearable />
      </header>
      <el-tabs v-model="group">
        <el-tab-pane v-for="key in ['all', ...permissions.groups]" :key="key" :name="key" :label="t(key)" />
      </el-tabs>
      <div class="entries">
        <MenuLink v-for="item in results" :key="item.path" :item="item">
          <GameIcon :kind="item.icon" width="18" />
        </MenuLink>
      </div>
      <el-empty v-if="!results.length" :image-size="56" :description="t('empty')" />
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onActivated, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowRight, Refresh, Search } from '@element-plus/icons-vue'
import { menuPath } from '@maple/router/catalog'
import { usePermissionStore } from '@maple/store/modules/permission'
import GameIcon from '@maple/components/GameIcon.vue'
import Roadmap from './Roadmap.vue'
import ServerControls from './ServerControls.vue'
import MenuLink from '@maple/components/MenuLink.vue'
import request from '@maple/utils/request'

defineOptions({ name: 'Workplace' })
const { t, locale } = useI18n()
const permissions = usePermissionStore()
const group = ref('all')
const query = ref('')
const planning = ref(false)
const details: Record<string, { tip: string }> = {
  AccountList: { tip: 'accountsTip' }, CommandInfo: { tip: 'commandsTip' }, PartyQuest: { tip: 'partyTip' },
  Orders: { tip: 'ordersTip' }, Content: { tip: 'contentTip' }, Products: { tip: 'productsTip' },
  Access: { tip: 'accessTip' }, Audit: { tip: 'auditTip' }
}
const quick = computed(() => permissions.menus.filter(item => details[item.view.name]).slice(0,3))
const results = computed(() => permissions.filter(query.value, group.value === 'all' ? '' : group.value))
const loading = ref(false)
const online = ref<boolean>()
const version = ref('')
const lastCheck = ref('')
async function refresh() {
  if (loading.value) return
  loading.value = true
  const [state, build] = await Promise.allSettled([
    request.get<boolean>('/server/v1/online'), request.get<string>('/server/v1/version')
  ])
  online.value = state.status === 'fulfilled' && typeof state.value === 'boolean' ? state.value : undefined
  version.value = build.status === 'fulfilled' ? build.value : ''
  lastCheck.value = new Date().toLocaleTimeString('en-GB')
  loading.value = false
}
onMounted(refresh)
onActivated(refresh)
</script>

<style scoped>
.tool-heading { display: flex; justify-content: space-between; align-items: center; }
.slot { flex-shrink: 0; display: grid; place-items: center; width: 32px; }
.workplace { display: grid; gap: 14px; grid-template-columns: minmax(0,1fr); }
.status,.state,.tools a,header { display: flex; align-items: center; }
.status { gap: 12px 4%; padding-block: 14px; flex-wrap: wrap; }
.status-actions { margin-left: auto; display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.status-actions :deep(.el-button + .el-button) { margin-left: 0; }
.state { gap: 16px; }
.metric { border-left: 1px solid var(--line); padding-left: 6%; min-width: 0; }
.status span:not(.el-button *) { color: var(--muted); font-size: 13px; }
.status strong { display: block; margin-top: 3px; font-size: 15px; font-weight: 600; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.running::before,.stopped::before { display: inline-block; content: ''; width: 8px; height: 8px; border-radius: 50%; background: #19af82; margin-right: 8px; vertical-align: 2px; }
.stopped::before { background: #e08830; }
.tools,.entries { display: grid; grid-template-columns: repeat(3,minmax(0,1fr)); gap: 12px; margin-top: 8px; }
.tools a { padding: 14px 16px; gap: 12px; font-size: 14px; color: var(--ink); }
.tools a .el-icon:last-child { margin-left: auto; color: var(--muted); }
.tools a:hover { border-color: var(--edge); background: var(--soft); color: var(--accent); }
p { margin-top: 3px; color: var(--muted); font-size: 13px; line-height: 1.55; }
header { justify-content: space-between; margin-bottom: 10px; gap: 10px; }
header .el-input { width: min(45%,250px); }
small { font-weight: 500; color: var(--muted); margin-left: 5px; }
.entries { grid-template-columns: repeat(4,minmax(0,1fr)); margin: 0 -8px; gap: 1px 16px; }
.entries a { border-bottom: 1px solid var(--line); padding: 8px; font-size: 13px; color: var(--ink); }
.entries .el-icon { color: var(--muted); font-size: 16px; }
.entries a:hover { background: var(--soft); color: var(--accent); }
@media (max-width: 1200px) { .entries { grid-template-columns: repeat(3,minmax(0,1fr)); } .tools a { padding: 14px; gap: 10px; } }
@media (max-width: 820px) {
  .tools { grid-template-columns: 1fr; gap: 8px; }
  .entries { grid-template-columns: repeat(2,minmax(0,1fr)); }
  .status { display: grid; grid-template-columns: 1fr auto; gap: 18px; }
  .metric { border: none; padding: 0; }
  .status-actions { grid-column: 1 / -1; margin-left: 0; }
}
@media (max-width: 520px) {
  .entries { grid-template-columns: 1fr; }
  header { flex-wrap: wrap; }
  header .el-input { width: 100%; }
}
</style>
