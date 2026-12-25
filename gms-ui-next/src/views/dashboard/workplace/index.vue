<template>
  <div class="workplace">
    <section class="page-panel status parchment">
      <div class="state">
        <GameIcon kind="map" width="50" />
        <div>
          <span>{{ t('status') }}</span>
          <strong :class="{ running: online === true, stopped: online === false }">
            {{ t(online === undefined ? (loading ? 'loading' : 'unknown') : online ? 'online' : 'offline') }}
          </strong>
        </div>
      </div>
      <div class="metric"><span>{{ t('version') }}</span><strong>{{ version || t('unknown') }}</strong></div>
      <div class="metric"><span>{{ t('checked') }}</span><strong>{{ lastCheck || '—' }}</strong></div>
      <el-button :icon="Refresh" :loading="loading" @click="refresh">{{ t('refresh') }}</el-button>
    </section>
    <section>
      <div class="tool-heading"><h2>{{ t('tools') }}</h2>
        <button class="maple-button" @click="planning = true"><GameIcon kind="book" width="19" />{{ t('road') }}</button>
      </div>
      <Roadmap v-model="planning" />
      <div v-if="quick.length" class="tools">
        <router-link v-for="item in quick" :key="item.path" :to="item.path" class="page-panel">
          <div class="slot"><GameIcon :kind="item.icon" width="33" /></div>
          <div><strong>{{ t(item.key) }}</strong><p>{{ t(details[item.view!.name].tip) }}</p></div>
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
          <GameIcon :kind="item.icon" width="21" />
        </MenuLink>
      </div>
      <el-empty v-if="!results.length" :image-size="56" :description="t('empty')" />
      <footer v-if="user.root">{{ t(deepLinks ? 'legacyHint' : 'oldHome') }}</footer>
    </section>
  </div>
</template>

<script setup lang="ts">
import { useUserStore } from '@/store/modules/user'
const user = useUserStore()
import { computed, onActivated, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowRight, Refresh, Search } from '@element-plus/icons-vue'
import { usePermissionStore } from '@/store/modules/permission'
import GameIcon from '@/components/GameIcon.vue'
import Roadmap from './Roadmap.vue'
import MenuLink from '@/components/MenuLink.vue'
import request from '@/utils/request'
import { deepLinks } from '@/utils/legacy'

defineOptions({ name: 'Workplace' })
const { t } = useI18n()
const permissions = usePermissionStore()
const group = ref('all')
const query = ref('')
const planning = ref(false)
const details: Record<string, { tip: string }> = {
  AccountList: { tip: 'accountsTip' }, CommandInfo: { tip: 'commandsTip' }, PartyQuest: { tip: 'partyTip' },
  Orders: { tip: 'ordersTip' }, Content: { tip: 'contentTip' }, Products: { tip: 'productsTip' },
  Access: { tip: 'accessTip' }, Audit: { tip: 'auditTip' }
}
const quick = computed(() => permissions.menus.filter(item => item.view && details[item.view.name]).slice(0,3))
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
onActivated(refresh)
</script>

<style scoped>
.tool-heading { display: flex; justify-content: space-between; align-items: center; }
.slot { flex-shrink: 0; display: grid; place-items: center; width: 49px; height: 49px; border: 1px solid var(--edge); border-radius: 6px; background: var(--title); box-shadow: inset 0 2px 5px #1c374829; }
.workplace .status { background: var(--speckle),var(--paper); }
.workplace .tools a { background: var(--title); }
.workplace .tools a:hover { outline: 2px solid #ffac44; }
.workplace .entries a { border-bottom: 1px solid var(--line); border-radius: 0; padding: 8px; }
.workplace { display: grid; gap: 16px; grid-template-columns: minmax(0,1fr); }
.status,.state,.tools a,header { display: flex; align-items: center; }
.status { gap: 5%; }
.status .el-button { margin-left: auto; }
.state { gap: 16px; }
.metric { border-left: 1px solid var(--line); padding-left: 6%; min-width: 0; }
.status span:not(.el-button *) { color: var(--muted); font-size: 13px; }
.status strong { display: block; margin-top: 6px; font-size: 17px; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.running::before,.stopped::before { display: inline-block; content: ''; width: 8px; height: 8px; border-radius: 50%; background: #19af82; margin-right: 8px; vertical-align: 2px; }
.stopped::before { background: #e08830; }
.tools,.entries { display: grid; grid-template-columns: repeat(3,minmax(0,1fr)); gap: 16px; margin-top: 12px; }
.tools a { padding: 19px; gap: 14px; font-size: 15px; color: var(--ink); }
.tools a .el-icon:last-child { margin-left: auto; color: var(--muted); }
.tools a:hover { border-color: var(--accent); color: var(--accent); }
p,footer { margin-top: 6px; color: var(--muted); font-size: 13px; line-height: 1.55; }
header { justify-content: space-between; margin-bottom: 10px; gap: 10px; }
header .el-input { width: min(45%,250px); }
small { font-weight: 500; color: var(--muted); margin-left: 5px; }
.entries { grid-template-columns: repeat(4,minmax(0,1fr)); margin: 0 -8px; gap: 1px 16px; }
.entries a { padding: 10px; border-radius: 6px; font-size: 13px; }
.entries .el-icon { color: var(--muted); font-size: 16px; }
.entries a:hover { background: var(--soft); color: var(--accent); }
footer { border-top: 1px solid var(--line); padding-top: 14px; margin-top: 16px; }
@media (max-width: 1200px) { .entries { grid-template-columns: repeat(3,minmax(0,1fr)); } .tools a { padding: 14px; gap: 10px; } }
@media (max-width: 820px) {
  .tools { grid-template-columns: 1fr; gap: 8px; }
  .entries { grid-template-columns: repeat(2,minmax(0,1fr)); }
  .status { display: grid; grid-template-columns: 1fr auto; gap: 18px; }
  .metric { border: none; padding: 0; }
  .status .el-button { grid-column: 2; grid-row: 1; }
}
@media (max-width: 520px) {
  .entries { grid-template-columns: 1fr; }
  header { flex-wrap: wrap; }
  header .el-input { width: 100%; }
}
</style>
