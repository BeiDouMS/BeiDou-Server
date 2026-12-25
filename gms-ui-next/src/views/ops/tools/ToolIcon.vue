<script setup lang="ts">
import { computed } from 'vue'
const props = defineProps<{ category: string; id: number; version?: number }>()
const root = String(import.meta.env.VITE_API_BASE || (import.meta.env.DEV ? '/api' : '')).replace(/\/$/, '') + '/game-assets/'
const src = computed(() => /^[a-z]+$/.test(props.category) && Number.isInteger(props.id) && props.id > 0
  ? root + props.category + '/' + props.id + '.png' + (props.version ? '?v=' + props.version : '') : '')
</script>
<template>
  <el-image v-if="src" :key="src" :src="src" fit="contain" loading="lazy" style="width:32px;height:32px;vertical-align:middle">
    <template #error><span>—</span></template>
  </el-image>
</template>
