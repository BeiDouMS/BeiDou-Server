<template>
  <div v-loading="loading" class="tool-wrap">
    <iframe v-if="authorized" :src="base + path" :title="title" referrerpolicy="no-referrer" />
    <el-result v-else-if="!loading" icon="warning" :title="title" sub-title="服务未启用或当前账号无权访问">
      <template #extra><el-button type="primary" @click="renew">重试</el-button></template>
    </el-result>
  </div>
</template>
<script setup lang="ts">
import { onActivated, onDeactivated, onMounted, onBeforeUnmount, ref } from 'vue'
import request from '@/utils/request'

const props = defineProps<{ tool: 'druid' | 'swagger', title: string }>()
const base = import.meta.env.VITE_APP_BASE_API
const path = props.tool === 'druid' ? '/druid/index.html' : '/swagger-ui/index.html'
const loading = ref(false)
const authorized = ref(false)
let timer: number | undefined
let active = false
let controller: AbortController | undefined
async function renew() {
  if (!active || controller) return
  const current = controller = new AbortController()
  loading.value = !authorized.value
  try {
    await request({ method: 'post', headers: { repeatSubmit: false }, url: '/maple/tools/ticket/' + props.tool, signal: current.signal })
    if (!current.signal.aborted) {
      authorized.value = true
      timer = window.setTimeout(renew, 240000)
    }
  } catch {
    if (!current.signal.aborted) authorized.value = false
  } finally {
    if (controller === current) { loading.value = false; controller = undefined }
  }
}
function start() { if (!active) { active = true; void renew() } }
function stop() {
  active = false
  window.clearTimeout(timer)
  controller?.abort()
  controller = undefined
  authorized.value = false
}
onMounted(start)
onActivated(start)
onDeactivated(stop)
onBeforeUnmount(stop)
</script>
<style scoped>
.tool-wrap, iframe { border: 0; width: 100%; min-height: calc(100vh - 108px); }
</style>
