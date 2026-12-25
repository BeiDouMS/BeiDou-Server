import { computed, inject, onBeforeUnmount, provide, reactive, ref, watch, watchEffect } from 'vue'
import type { InjectionKey, Ref } from 'vue'
import { findTown, findTrack, type Town } from './catalog'

const key = 'bd.towns.v1'
interface Preferences {
  town: string
  track: string
  follow: boolean
  muted: boolean
  volume: number
  strength: number
}

function clamp(value: unknown, fallback: number, max: number) {
  return typeof value === 'number' && Number.isFinite(value) ? Math.max(0, Math.min(value, max)) : fallback
}

function readPreferences(): Preferences {
  let saved: Partial<Preferences> = {}
  try {
    saved = JSON.parse(localStorage.getItem(key) || '{}') ?? {}
  } catch { /* 禁用存储时只使用当前页面的偏好。 */ }
  return {
    town: findTown(saved.town).id,
    track: findTrack(saved.track).id,
    follow: saved.follow !== false,
    muted: saved.muted === true,
    volume: clamp(saved.volume, 30, 100),
    strength: clamp(saved.strength, 36, 70)
  }
}

const townKey: InjectionKey<ReturnType<typeof createPlayer>> = Symbol('town-player')

function createPlayer(audio: Ref<HTMLAudioElement | undefined>) {
  const preferences = reactive(readPreferences())
  const town = computed(() => findTown(preferences.town))
  const track = computed(() => preferences.follow ? town.value : findTrack(preferences.track))
  const active = ref(false)
  const error = ref('')
  let request = 0

  watch(preferences, () => {
    try { localStorage.setItem(key, JSON.stringify(preferences)) } catch { /* 存储不可用不影响登录。 */ }
  })

  watchEffect(() => {
    const style = document.documentElement.style
    style.setProperty('--town-image', 'url("' + town.value.image + '")')
    style.setProperty('--town-cover', 100 - preferences.strength + '%')
    style.setProperty('--town-work', preferences.strength ? 'var(--town-image)' : 'none')
  })
  watchEffect(() => {
    if (!audio.value) return
    audio.value.volume = preferences.volume / 100
    audio.value.muted = preferences.muted
  })

  function pause() {
    ++request
    active.value = false
    audio.value?.pause()
  }

  function syncPause() {
    // 更换音轨也可能排入 pause 事件，只有当前节点确实暂停才更新按钮。
    if (audio.value?.paused && !audio.value.error && active.value) pause()
  }

  function fail() {
    if (!active.value) return
    pause()
    error.value = '音乐暂时无法播放，请重试或换一座城镇。'
  }

  async function play() {
    const node = audio.value
    if (!node) return
    const id = ++request
    error.value = ''
    active.value = true
    try {
      if (node.dataset.track !== track.value.id || node.error) {
        node.dataset.track = track.value.id
        node.src = track.value.music
      }
      await node.play()
    } catch {
      if (id === request) fail()
    }
  }

  watch(track, () => {
    error.value = ''
    if (active.value) void play()
  }, { flush: 'sync' })

  function select(item: Town) {
    preferences.town = item.id
  }

  function setFollow(follow: boolean) {
    if (!follow) preferences.track = track.value.id
    preferences.follow = follow
  }

  function toggle() {
    if (active.value) pause()
    else void play()
  }

  function changeVolume(volume: number) {
    preferences.volume = volume
    preferences.muted = false
  }

  function toggleMute() {
    if (!preferences.volume) changeVolume(30)
    else preferences.muted = !preferences.muted
  }

  return reactive({ preferences, town, track, active, error, select, setFollow, changeVolume, toggleMute, toggle, pause, syncPause, fail })
}

/** 由 App 持有唯一的播放器，路由及后台标签切换不会重建它。 */
export function provideTownPlayer(audio: Ref<HTMLAudioElement | undefined>) {
  const player = createPlayer(audio)
  provide(townKey, player)
  const route = useRoute()
  watch(() => route.matched, records => {
    // 管理区路由嵌在带导航栏的 Layout 下，独立页面只有登录页提供播放器。
    if (route.path !== '/login' && records.length < 2) player.pause()
  })
  onBeforeUnmount(() => {
    player.pause()
    for (const name of ['--town-image', '--town-cover', '--town-work']) document.documentElement.style.removeProperty(name)
  })
  return player
}

export function useTownPlayer() {
  return inject(townKey)!
}
