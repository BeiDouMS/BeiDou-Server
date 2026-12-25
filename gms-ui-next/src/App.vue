<template>
  <el-config-provider :locale="locale === 'en-US' ? en : zh">
    <router-view />
  </el-config-provider>
</template>

<script setup lang="ts">
import { watchEffect } from 'vue'
import zh from 'element-plus/es/locale/lang/zh-cn'
import en from 'element-plus/es/locale/lang/en'
import { useI18n } from 'vue-i18n'
import { useRoute } from 'vue-router'
import { catalog } from '@maple/router/catalog'

const { locale, t } = useI18n()
const route = useRoute()
document.documentElement.classList.toggle('dark', localStorage.getItem('bd.theme') === 'dark')
watchEffect(() => {
  const item = catalog.find(row => row.path === route.path)
  document.documentElement.lang = locale.value
  localStorage.setItem('bd.lang', locale.value)
  document.title = route.meta.portal ? t('portal') + (route.meta.preview ? ' · ' + t('preview') : '') : (item ? t(item.key) : t('login')) + ' · ' + t('product')
})
</script>
