<template>
  <header>
    <Hamburger :is-active="collapsed" :aria-label="t('menu')" @toggle-click="emit('toggle')" />
    <el-breadcrumb v-if="current" separator="/">
      <el-breadcrumb-item :to="home.path">{{ t(current.group) }}</el-breadcrumb-item>
      <el-breadcrumb-item>{{ t(current.key) }}</el-breadcrumb-item>
    </el-breadcrumb>
    <button class="icon-button search" :title="t('search')" :aria-label="t('search')" @click="open = true">
      <el-icon><Search /></el-icon><span>{{ t('search') }}</span><kbd>Ctrl K</kbd>
    </button>
    <router-link class="portal-link" to="/portal" :title="t('enterPortal')" :aria-label="t('enterPortal')">
      <GameIcon kind="bag" width="19" /><span>{{ t('portal') }}</span>
    </router-link>
    <Appearance />
    <button v-if="canFullscreen" class="icon-button wide" :title="t('fullscreen')" :aria-label="t('fullscreen')" @click="fullscreen">
      <el-icon><FullScreen /></el-icon>
    </button>
    <el-dropdown @command="signOut">
      <button class="profile" :aria-label="user.name">
        <span>{{ user.name.slice(0,1).toUpperCase() }}</span><b>{{ user.name }}</b><el-icon><ArrowDown /></el-icon>
      </button>
      <template #dropdown><el-dropdown-menu>
        <el-dropdown-item command="logout" :disabled="leaving" :icon="SwitchButton">{{ t('logout') }}</el-dropdown-item>
      </el-dropdown-menu></template>
    </el-dropdown>
  </header>
  <el-dialog v-model="open" :title="t('search')" width="min(540px,94vw)" append-to-body
    @open="query = ''" @opened="input?.focus()">
    <el-input ref="input" v-model="query" :placeholder="t('searchTip')" :prefix-icon="Search" clearable
      @keydown.enter="selectFirst" />
    <div class="results">
      <MenuLink v-for="item in matches" :key="item.path" :item="item" @click="open = false">
        <small>{{ t(item.group) }} /</small>
      </MenuLink>
      <el-empty v-if="!matches.length" :description="t('empty')" :image-size="70" />
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ArrowDown, FullScreen, Search, SwitchButton } from '@element-plus/icons-vue'
import { ElMessage, type InputInstance } from 'element-plus'
import { home } from '@/router/catalog'
import { legacyUrl } from '@/utils/legacy'
import { useUserStore } from '@/store/modules/user'
import { usePermissionStore } from '@/store/modules/permission'
import Hamburger from '@/components/Hamburger/index.vue'
import GameIcon from '@/components/GameIcon.vue'
import Appearance from '@/components/Appearance.vue'
import MenuLink from '@/components/MenuLink.vue'

defineProps<{ collapsed: boolean }>()
const emit = defineEmits<{ toggle: [] }>()
const { t } = useI18n()
const user = useUserStore()
const permissions = usePermissionStore()
const router = useRouter()
const route = useRoute()
const current = computed(() => permissions.menus.find(item => item.path === route.path))
const open = ref(false)
const input = ref<InputInstance>()
const query = ref('')
const matches = computed(() => permissions.filter(query.value))
const canFullscreen = document.fullscreenEnabled
const leaving = ref(false)
function selectFirst(event: Event) {
  const first = matches.value[0]
  if (!first || !query.value.trim() || (event instanceof KeyboardEvent && event.isComposing)) return
  event.preventDefault()
  open.value = false
  if (first.view) void router.push(first.path)
  else window.open(legacyUrl(first.path), '_blank', 'noopener,noreferrer')
}
function shortcut(event: KeyboardEvent) {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    open.value = true
  }
}
onMounted(() => window.addEventListener('keydown', shortcut))
onUnmounted(() => window.removeEventListener('keydown', shortcut))
async function fullscreen() {
  try {
    if (document.fullscreenElement) await document.exitFullscreen()
    else await document.documentElement.requestFullscreen()
  } catch { ElMessage.error(t('failed')) }
}
async function signOut() {
  if (leaving.value) return
  leaving.value = true
  user.logout()
  await router.replace('/login')
}
</script>
<style scoped>
.portal-link { display: flex; align-items: center; gap: 5px; margin: 0 6px; font-size: 13px; font-weight: 500; }
@media (max-width: 1100px) { .portal-link span { display: none; } }
@media (max-width: 400px) { .portal-link { margin: 0; } .profile { padding-left: 6px !important; margin-left: 0 !important; } }
header { display: flex; align-items: center; padding: 0 20px 0 14px; height: 54px; background: var(--el-bg-color); gap: 4px; }
.el-breadcrumb { margin-left: 8px; }
.search { margin-left: auto; }
.search span { font-size: 13px; }
kbd { font-size: 11px; border: 1px solid var(--line); border-radius: 2px; padding: 1px 4px; }
.profile { padding-left: 18px; margin-left: 10px; display: flex; align-items: center; gap: 8px; border-left: 1px solid var(--line); }
.profile span { background: var(--soft); color: var(--accent); width: 28px; line-height: 28px; font-weight: 600; border-radius: 3px; }
.profile b { max-width: 120px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; color: var(--ink); }
.results { margin-top: 10px; max-height: 45vh; overflow: auto; }
.results a { padding: 10px; border-radius: 5px; }
.results a:hover,.results a:focus { background: var(--soft); color: var(--accent); }
.results small { color: var(--muted); }
@media (min-width: 861px) { .search { padding: 0 9px; margin-right: 8px; border: 1px solid var(--line); height: 31px; background: var(--el-bg-color); } }
@media (max-width: 860px) { .el-breadcrumb,.profile b,.search span,kbd { display: none; } header { padding: 0 12px; height: 54px; } }
@media (max-width: 400px) { .wide { display: none; } }
</style>
