<template>
  <aside>
    <router-link :to="home.path" class="brand">
      <img src="@/assets/xiao.svg" alt="" width="42" height="42" />{{ t('product') }}
    </router-link>
    <nav>
      <el-menu :default-active="route.path" :default-openeds="expanded" background-color="transparent"
        text-color="var(--ink)" active-text-color="white">
        <el-menu-item :index="home.path">
          <MenuLink :item="home"><GameIcon kind="star" width="24" /></MenuLink>
        </el-menu-item>
        <el-sub-menu v-for="group in permissions.groups.filter(group => byGroup(group).length)" :key="group" :index="group">
          <template #title><GameIcon :kind="groups[group].icon" width="23" />{{ t(group) }}</template>
          <el-menu-item v-for="item in byGroup(group)" :key="item.path" :index="item.path">
            <MenuLink :item="item" />
          </el-menu-item>
        </el-sub-menu>
      </el-menu>
    </nav>
    <a v-if="user.root" class="foot" :href="legacyUrl(home.path)" target="_blank" rel="noopener noreferrer">
      <el-icon><Link /></el-icon>{{ t('legacy') }} ↗
    </a>
  </aside>
</template>
<script setup lang="ts">
import { useUserStore } from '@/store/modules/user'
const user = useUserStore()
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { Link } from '@element-plus/icons-vue'
import { usePermissionStore } from '@/store/modules/permission'
import { legacyUrl } from '@/utils/legacy'
import GameIcon from '@/components/GameIcon.vue'
import { home, groups } from '@/router/catalog'
import MenuLink from '@/components/MenuLink.vue'

const { t } = useI18n()
const route = useRoute()
const permissions = usePermissionStore()
const expanded = computed(() => ['players', 'operations', 'world',
  permissions.menus.find(row => row.path === route.path && row.path !== home.path)?.group || 'players'])
function byGroup(group: string) {
  return permissions.filter('', group).filter(row => row.path !== home.path)
    .sort((a, b) => Number(!!b.view) - Number(!!a.view))
}
</script>
<style scoped>
aside { display: flex; flex-direction: column; height: 100dvh; background: var(--frame); border-right: 1px solid var(--rim); box-shadow: inset -2px 0 var(--shine), 2px 0 6px #1b437138; }
.brand,.foot { display: flex; align-items: center; gap: 9px; flex-shrink: 0; color: var(--ink); }
.brand { height: 62px; padding-left: 14px; font-size: 18px; font-weight: 800; border-bottom: 1px solid var(--rim); background: var(--title); }
.foot { margin: 6px 8px 9px; justify-content: center; font-size: 13px; height: 34px; color: white; background: var(--blue-button); border: 1px solid var(--rim); border-radius: 5px; text-shadow: 0 1px #12416b; }
nav { flex: 1; overflow-y: auto; padding: 8px; scrollbar-width: thin; }
.el-menu { border: none; --el-menu-item-height: 41px; }
:deep(.el-menu-item), :deep(.el-sub-menu__title) { border-radius: 4px; margin-bottom: 3px; }
:deep(.el-sub-menu__title) { padding-left: 11px!important; background: var(--title); gap: 8px; font-weight: bold; border: 1px solid var(--edge); box-shadow: inset 0 0 0 1px var(--shine); }
:deep(.el-menu-item) { padding: 0 !important; height: auto; white-space: normal; }
:deep(.el-sub-menu__title:hover), :deep(.el-menu-item:hover) { background: var(--paper); }
:deep(.el-menu-item:has(.router-link-active)) { color: white; background: var(--blue-button); box-shadow: inset 0 0 0 1px #26537d; text-shadow: 0 1px #173b66; }
:deep(.el-menu-item:not(:has(.router-link-active))) { color: var(--ink); }
.menu-link { width: 100%; min-height: 41px; padding: 7px 12px; font-weight: bold; }
.el-sub-menu .menu-link { min-height: 32px; padding: 5px 10px 5px 21px; font-size: 13px; font-weight: 500; }
.el-sub-menu .menu-link::before { content: ''; width: 5px; height: 5px; background: currentColor; flex-shrink: 0; opacity: .6; transform: rotate(45deg); }
</style>
