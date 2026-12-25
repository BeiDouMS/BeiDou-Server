<template>
  <audio ref="audio" data-town-player preload="none" loop @pause="player.syncPause" @error="player.fail" />
  <router-view />
</template>

<script setup lang="ts">
import { provideTownPlayer } from '@/towns/player'
import useSettingsStore from '@/store/modules/settings'
import { handleThemeStyle } from '@/utils/theme'

const audio = ref<HTMLAudioElement>()
const player = provideTownPlayer(audio)

onMounted(() => {
  nextTick(() => {
    // 初始化主题样式
    handleThemeStyle(useSettingsStore().theme)
  })
})
</script>
