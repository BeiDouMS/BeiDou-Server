<template>
  <div class="maple-page">
    <el-result v-if="!entry || !allowed" icon="warning" title="此岗位没有该游戏菜单权限" />
    <el-skeleton v-else-if="restoring" :rows="5" animated />
    <section v-else-if="!game.isAdmin" class="game-connect page-panel">
      <h2>连接游戏管理服务</h2>
      <p>若依账号 {{ admin.name }} 已登录。首次进入游戏管理，请验证已有的游戏后台账号。游戏内的岗位和操作权限仍单独生效。</p>
      <form @submit.prevent="connect">
        <label for="game-admin-name">游戏后台账号</label>
        <el-input id="game-admin-name" v-model.trim="username" autocomplete="username" :disabled="busy" />
        <label for="game-admin-password">游戏后台密码</label>
        <el-input id="game-admin-password" v-model="password" type="password" autocomplete="current-password" show-password :disabled="busy" />
        <el-button type="primary" native-type="submit" :loading="busy" :disabled="!username || !password">验证并进入</el-button>
      </form>
    </section>
    <template v-else>
      <header class="game-account">
        <span>游戏后台 · {{ game.name }}</span>
        <el-button text type="primary" @click="game.logout()">断开游戏账号</el-button>
      </header>
      <el-result v-if="!game.canOpen(entry.path)" icon="warning" title="游戏后台账号没有该岗位权限" />
      <component v-else :is="view" :key="entry.path + ':' + game.id" />
    </template>
  </div>
</template>
<script setup lang="ts">
import { computed, defineAsyncComponent, onBeforeUnmount, onMounted, ref } from 'vue'
import { onBeforeRouteLeave, useRoute } from 'vue-router'
import { catalog, menuPath } from '@maple/router/catalog'
import { useUserStore as useGameStore } from '@maple/store/modules/user'
import useUserStore from '@/store/modules/user'
import { canOpenGamePage } from '@/maple'

const route = useRoute()
const admin = useUserStore()
const game = useGameStore()
const entry = computed(() => catalog.find(item => menuPath(item.path) === route.path))
const view = computed(() => entry.value ? defineAsyncComponent(entry.value.view.component) : null)
const allowed = computed(() => !!entry.value && canOpenGamePage(entry.value.path))
const restoring = ref(true)
const username = ref('')
const password = ref('')
const busy = ref(false)
const controller = new AbortController()
onBeforeRouteLeave(() => controller.abort())
onBeforeUnmount(() => controller.abort())
onMounted(async () => {
  try {
    if (allowed.value) await game.restore()
  } finally { restoring.value = false }
})
async function connect() {
  if (busy.value || !allowed.value || !username.value || !password.value) return
  busy.value = true
  try {
    await game.login(username.value, password.value, controller.signal)
  } catch { /* The game API reports errors without exposing credentials. */ }
  finally { busy.value = false; password.value = '' }
}
</script>
<style scoped>
.maple-page { padding: 16px; color: var(--ink); }
.game-connect { max-width: 440px; margin: 6vh auto; padding: 24px; }
.game-connect p { color: var(--muted); line-height: 1.7; margin: 12px 0 20px; }
.game-connect form { display: grid; gap: 10px; }
.game-connect button { margin: 12px 0 0; }
.game-account { display: flex; align-items: center; justify-content: flex-end; gap: 8px; font-size: 13px; margin-bottom: 8px; }
</style>
