<template>
  <button class="icon-button lang" :aria-label="t('language')" :title="t('language')" @click="locale = locale === 'zh-CN' ? 'en-US' : 'zh-CN'">
    {{ locale === 'zh-CN' ? 'EN' : '中' }}
  </button>
  <button class="icon-button" :aria-label="t('theme')" :title="t('theme')" @click="toggleTheme">
    <el-icon><Sunny v-if="dark" /><Moon v-else /></el-icon>
  </button>
</template>
<script lang="ts" setup>
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Sunny, Moon } from '@element-plus/icons-vue'
const { locale, t } = useI18n()
const dark = ref(document.documentElement.classList.contains('dark'))
function toggleTheme() {
  dark.value = document.documentElement.classList.toggle('dark')
  localStorage.setItem('bd.theme', dark.value ? 'dark' : 'light')
}
</script>
<style scoped>
.lang { font-weight: 600; font-size: 14px; }
</style>
