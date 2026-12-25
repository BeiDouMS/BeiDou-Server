<script setup lang="ts">
import { computed, ref } from 'vue'
const props = withDefaults(defineProps<{ id?: number, kind?: 'item' | 'npc' | 'mob' | 'skill' }>(), { kind: 'item' })
const base = String(import.meta.env.VITE_API_BASE || (import.meta.env.DEV ? '/api' : '')).replace(/\/$/, '') + '/game-assets/'
const url = computed(() => base + props.kind + '/' + props.id + '.png')
const failed = ref('')
</script>

<template>
  <img v-if="id && id > 0 && failed !== url" :key="url" loading="lazy" :src="url" alt="" width="26" height="26" @error="failed = url" />
</template>

<style scoped>
img { object-fit: contain; flex-shrink: 0; vertical-align: middle; }
</style>
