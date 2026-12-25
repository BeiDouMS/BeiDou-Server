<template>
  <main class="app-main">
    <router-view v-slot="{ Component, route }">
      <keep-alive :include="tagsViewStore.cachedViews">
        <component :is="Component" :key="route.path" />
      </keep-alive>
    </router-view>
  </main>
</template>
<script setup lang="ts">
import { useTagsViewStore } from '@maple/store/modules/tagsView'
const tagsViewStore = useTagsViewStore()
</script>
<style scoped>
.app-main { padding: 20px 24px 32px; max-width: 1800px; margin: auto; }
@media (max-width: 640px) { .app-main { padding: 12px; } }
</style>
