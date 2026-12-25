<template>
  <section class="journal">
    <el-tabs v-model="active">
      <el-tab-pane v-for="tab in tabs" :name="tab" :key="tab" :label="t(tab)" />
    </el-tabs>
    <article>
      <GameIcon :kind="active === 'news' ? 'scroll' : active === 'play' ? 'map' : 'book'" width="40" />
      <div><h3>{{ t('sections.' + active + '.0') }}</h3><p>{{ t('sections.' + active + '.1') }}</p></div>
    </article>
  </section>
</template>
<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { messages } from './portal'
import GameIcon from '@/components/GameIcon.vue'
const tabs = ['news', 'play', 'guide']
const active = ref(tabs[0])
const { t } = useI18n({ useScope: 'local', messages })
</script>
<style scoped>
article { display: flex; align-items: flex-start; gap: 14px; padding: 4px 6px 8px; min-height: 120px; }
h3 { margin-bottom: 6px; font-size: 16px; }
p { font-size: 14px; line-height: 1.65; color: var(--muted); }
</style>
