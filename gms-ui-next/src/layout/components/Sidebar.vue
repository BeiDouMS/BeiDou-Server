<template>
  <aside>
    <router-link :to="home.path" class="brand">
      <img src="@/assets/xiao.svg" alt="" width="32" height="32" />{{ t('product') }}
    </router-link>
    <nav>
      <el-menu :default-active="route.path" :default-openeds="expanded" background-color="transparent"
        text-color="var(--ink)" active-text-color="var(--accent)">
        <el-menu-item :index="home.path">
          <MenuLink :item="home"><GameIcon kind="star" width="19" /></MenuLink>
        </el-menu-item>
        <el-sub-menu v-for="group in permissions.groups.filter(group => byGroup(group).length)" :key="group" :index="group">
          <template #title><GameIcon :kind="groups[group].icon" width="19" />{{ t(group) }}</template>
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
aside { display: flex; flex-direction: column; height: 100dvh; background: var(--el-bg-color); border-right: 1px solid var(--line); }
.brand,.foot { display: flex; align-items: center; gap: 9px; flex-shrink: 0; }
.brand { height: 54px; padding-left: 16px; font-size: 16px; font-weight: 600; color: var(--ink); border-bottom: 1px solid var(--line); }
.foot { min-height: 42px; padding: 8px 18px; font-size: 13px; border-top: 1px solid var(--line); }
.foot:hover { background: var(--soft); }
nav { flex: 1; overflow-y: auto; padding: 8px 0; scrollbar-width: thin; }
.el-menu { border: none; --el-menu-item-height: 38px; }
:deep(.el-sub-menu__title) { padding-left: 16px!important; gap: 9px; font-weight: 500; }
:deep(.el-menu-item) { padding: 0 !important; height: auto; white-space: normal; }
:deep(.el-sub-menu__title:hover), :deep(.el-menu-item:hover) { background: var(--frame); }
:deep(.el-menu-item:has(.router-link-active)) { color: var(--selection-text); background: var(--selection-bg); box-shadow: inset 3px 0 var(--tab-rose); }
:deep(.el-menu-item:not(:has(.router-link-active))) { color: var(--ink); }
.menu-link { width: 100%; min-height: 38px; padding: 6px 16px; font-weight: 500; gap: 9px; }
.el-sub-menu .menu-link { padding: 6px 16px 6px 44px; font-size: 13px; min-height: 32px; font-weight: 400; }
.el-sub-menu .router-link-active { font-weight: 600; }
</style>
