<template>
  <router-link :to="menuPath(item.path)" class="menu-link"><slot />{{ t(item.key) }}</router-link>
</template>
<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { menuPath, type MenuItem } from '@maple/router/catalog'
defineProps<{ item: MenuItem }>()
const { t } = useI18n()
</script>
<style scoped>
.menu-link { display: flex; align-items: center; gap: 8px; color: inherit; line-height: 1.45; }
</style>
