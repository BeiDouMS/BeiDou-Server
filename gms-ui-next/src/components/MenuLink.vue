<template>
  <router-link v-if="item.view" :to="item.path" class="menu-link"><slot />{{ t(item.key) }}</router-link>
  <a v-else :href="legacyUrl(item.path)" :title="t(deepLinks ? 'legacyHint' : 'oldHome')" target="_blank" rel="noopener noreferrer" class="menu-link">
    <slot />{{ t(item.key) }}
    <span class="legacy">{{ t('old') }} ↗</span>
  </a>
</template>
<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { legacyUrl, deepLinks } from '@/utils/legacy'
import type { MenuItem } from '@/router/catalog'
defineProps<{ item: MenuItem }>()
const { t } = useI18n()
</script>
<style scoped>
.menu-link { display: flex; align-items: center; gap: 8px; color: inherit; line-height: 1.45; }
.legacy { font-size: 12px; white-space: nowrap; margin-left: auto; color: var(--muted); }
</style>
