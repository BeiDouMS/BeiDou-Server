<template>
  <div v-if="user.isAdmin" class="app-wrapper" :class="{ collapsed }" @keydown.esc="mobile && (collapsed = true)">
    <Sidebar v-if="!collapsed" class="sidebar" @click="select" />
    <button v-if="mobile && !collapsed" class="mask" :aria-label="t('menu')" @click="collapsed = true" />
    <div class="main">
      <div class="sticky">
        <Navbar :collapsed="collapsed" @toggle="collapsed = !collapsed" />
        <TagsView />
      </div>
      <AppMain />
    </div>
  </div>
</template>
<script setup lang="ts">
import { ref, onUnmounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { useUserStore } from '@maple/store/modules/user'
import Sidebar from './components/Sidebar.vue'
import Navbar from './components/Navbar.vue'
import TagsView from './components/TagsView.vue'
import AppMain from './components/AppMain.vue'

const user = useUserStore()
const { t } = useI18n()
const query = matchMedia('(max-width: 991px)')
const mobile = ref(query.matches)
const collapsed = ref(mobile.value)
function resize() { collapsed.value = mobile.value = query.matches }
function select(event: MouseEvent) {
  if (mobile.value && (event.target as Element).closest('a')) collapsed.value = true
}
query.addEventListener('change', resize)
onUnmounted(() => query.removeEventListener('change', resize))
</script>
<style scoped>
.app-wrapper { --width: 228px; }
.sidebar { position: fixed; inset: 0 auto 0 0; width: var(--width); z-index: 20; }
.main { margin-left: var(--width); min-width: 0; }
.sticky { position: sticky; top: 0; z-index: 10; }
.collapsed .main { margin-left: 0; }
.mask { position: fixed; inset: 0; background: #09152977; z-index: 19; }
@media (max-width: 991px) { .main { margin-left: 0; } }
</style>
