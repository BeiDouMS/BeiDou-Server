<template>
  <section class="town-deck" aria-label="城镇与音乐">
    <div class="town-map">
      <el-icon aria-hidden="true"><Location /></el-icon>
      <div class="town-tabs" role="group" aria-label="选择城镇">
        <button v-for="item of towns" :key="item.id" type="button"
          :aria-pressed="item.id === player.town.id" @click="player.select(item)">
          {{ item.name }}
        </button>
      </div>
    </div>
    <div class="town-song">
      <button type="button" class="town-play" :aria-label="playLabel" :title="playLabel" @click="player.toggle">
        <el-icon><VideoPause v-if="player.active" /><VideoPlay v-else /></el-icon>
      </button>
      <span class="town-title" aria-live="polite" :title="player.track.track">{{ player.track.track }}</span>
      <button type="button" :aria-label="muteLabel" :title="muteLabel" @click="player.toggleMute">
        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" aria-hidden="true">
          <path d="M3 9h4l5-4v14l-5-4H3z" />
          <path v-if="silent" d="m16 10 5 5m0-5-5 5" />
          <path v-else d="M16 9q3 3 0 6m3-9q6 6 0 12" />
        </svg>
      </button>
      <input type="range" min="0" max="100" :value="prefs.volume" aria-label="音乐音量"
        :title="'音量 ' + prefs.volume + '%'" @input="player.changeVolume(($event.target as HTMLInputElement).valueAsNumber)" />
      <button v-if="!compact" type="button" aria-label="场景选项" title="场景选项" :aria-expanded="expanded" @click="expanded = !expanded">
        <el-icon><Setting /></el-icon>
      </button>
    </div>
    <div v-if="compact || expanded" class="town-options">
      <label>
        <input type="checkbox" :checked="prefs.follow" @change="player.setFollow(($event.target as HTMLInputElement).checked)" />
        音乐跟随城镇
      </label>
      <label v-if="!prefs.follow">固定曲目
        <select v-model="prefs.track" aria-label="固定曲目">
          <option v-for="item of tracks" :key="item.id" :value="item.id">{{ item.track }} · {{ item.name }}</option>
        </select>
      </label>
      <label>后台背景浓度
        <input v-model.number="prefs.strength" type="range" min="0" max="70" aria-label="后台背景浓度" />
        <output>{{ prefs.strength ? prefs.strength + '%' : '关闭' }}</output>
      </label>
    </div>
    <p v-if="player.error" role="status">{{ player.error }}</p>
  </section>
</template>

<script setup lang="ts">
import { Location, Setting, VideoPause, VideoPlay } from '@element-plus/icons-vue'
import { towns, tracks } from './catalog'
import { useTownPlayer } from './player'
import './towns.css'

defineProps<{ compact?: boolean }>()
const player = useTownPlayer()
const prefs = player.preferences
const expanded = ref(false)
const silent = computed(() => prefs.muted || !prefs.volume)
const muteLabel = computed(() => silent.value ? '取消静音' : '静音')
const playLabel = computed(() => player.active ? '暂停音乐' : '播放音乐')
</script>
