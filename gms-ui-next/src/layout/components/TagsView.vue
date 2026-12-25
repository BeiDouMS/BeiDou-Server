<template>
  <div class="tabs">
    <nav ref="nav">
      <div v-for="item in tags.visitedViews" :key="item.path" :class="{ active: route.path === item.path }">
        <router-link :to="item.path">{{ t(item.key) }}</router-link>
        <button v-if="item.path !== home.path" :aria-label="t('closeTab') + ' ' + t(item.key)" @click="close(item.path)">
          <el-icon><Close /></el-icon>
        </button>
      </div>
    </nav>
    <el-dropdown @command="reset">
      <button class="icon-button" :aria-label="t('more')"><el-icon><ArrowDown /></el-icon></button>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item command="others">{{ t('closeOthers') }}</el-dropdown-item>
          <el-dropdown-item command="all">{{ t('closeAll') }}</el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ArrowDown, Close } from '@element-plus/icons-vue'
import { home } from '@/router/catalog'
import { useTagsViewStore } from '@/store/modules/tagsView'
const tags = useTagsViewStore()
const { t } = useI18n()
const router = useRouter()
const route = useRoute()
const nav = ref<HTMLElement>()
function close(path: string) {
  const dest = tags.close(path, route.path)
  if (dest !== route.path) void router.push(dest)
}
function reset(command: string) {
  if (command === 'others') return tags.reset(route.path)
  tags.reset()
  void router.push(home.path)
}
watch(() => route.path, async () => {
  await nextTick()
  nav.value?.querySelector('.active')?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
}, { immediate: true })
</script>

<style scoped>
.tabs,nav,nav div,nav button { display: flex; align-items: center; }
.tabs { padding: 0 14px 0 22px; border-block: 1px solid var(--line); background: var(--el-bg-color); }
nav { flex: 1; overflow-x: auto; gap: 8px; padding-block: 7px; scrollbar-width: thin; }
nav div { white-space: nowrap; border: 1px solid var(--line); border-radius: 5px; font-size: 13px; color: var(--muted); }
nav div.active { background: var(--soft); border-color: transparent; color: var(--accent); font-weight: 600; }
.active::before { content: ''; background: currentColor; margin-left: 10px; width: 6px; height: 6px; border-radius: 50%; }
a { padding: 5px 10px; line-height: 17px; color: inherit; }
nav button { margin-right: 5px; padding: 3px; border-radius: 50%; }
nav button:hover { background: var(--line); }
</style>
