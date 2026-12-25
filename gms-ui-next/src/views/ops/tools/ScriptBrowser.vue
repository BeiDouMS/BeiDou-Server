<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useTool } from './useTool'
import type { ScriptFile } from './scripts'

type Node = { key: string; title: string; isLeaf: boolean }
const props = defineProps<{ slug: 'file' | 'lowcodescript'; disabled: boolean }>()
const emit = defineEmits<{ select: [file: ScriptFile] }>()
const { t, api, run, busy, failed } = useTool(props.slug)
const trail = ref<Node[]>([])
const rows = ref<Node[]>([])
const search = ref('')
const visible = computed(() => rows.value.filter(n => n.title.toLowerCase().includes(search.value.toLowerCase())))
const page = ref(1)
function enter(path: Node[]) {
  void run(async () => {
    const data = await api.post<Node[]>('/file/v1/tree', { currentKey: path.at(-1)?.key ?? '' })
    rows.value = data.filter(n => !path.length ? ['scripts', 'scripts-zh-CN'].includes(n.title)
      : !n.isLeaf || (props.slug === 'file' ? /\.(?:js|txt|json|md|properties|ts|yml|yaml)$/i : /\.js$/).test(n.title))
      .sort((a, b) => Number(a.isLeaf) - Number(b.isLeaf) || a.title.localeCompare(b.title, undefined, { numeric: true }))
    trail.value = path
    page.value = 1
    search.value = ''
  })
}
function select(row: Node) {
  if (!row.isLeaf) return enter([...trail.value, row])
  emit('select', { currentKey: row.key, title: row.title, path: [...trail.value, row].map(n => n.title).join('/') })
}
onMounted(() => enter([]))
</script>

<template>
  <aside class="tool-box">
    <div class="tool-row">
      <el-button :disabled="disabled || busy || !trail.length" @click="enter(trail.slice(0,-1))">{{ t('上一级', 'Up') }}</el-button>
      <el-button :disabled="disabled || busy" @click="enter(trail)">{{ t('刷新目录', 'Refresh') }}</el-button>
    </div>
    <code>/{{ trail.map(n => n.title).join('/') }}</code>
    <el-input v-model="search" clearable :placeholder="t('筛选当前目录', 'Filter here')" @input="page = 1" />
    <el-alert v-if="failed" :title="failed" type="error" :closable="false" />
    <div v-loading="busy" class="files">
      <button v-for="row in visible.slice((page - 1) * 60, page * 60)" :key="row.key" :disabled="disabled || busy" @click="select(row)">
        <span>{{ row.isLeaf ? '·' : '▸' }}</span> {{ row.title }}
      </button>
      <p v-if="!visible.length && !busy" class="tool-note">{{ t('没有可显示的文件', 'No matching files') }}</p>
    </div>
    <el-pagination v-if="visible.length > 60" v-model:current-page="page" :total="visible.length" :page-size="60" layout="prev,slot,next" small>
      {{ page }} / {{ Math.ceil(visible.length / 60) }}
    </el-pagination>
  </aside>
</template>

<style scoped>
.files { display: grid; max-height: min(55vh, 600px); overflow: auto; }
.files button { padding: 7px; line-height: 1.4; text-align: left; overflow-wrap: anywhere; border: 0; background: none; color: var(--ink); cursor: pointer; }
.files button:hover { background: var(--el-bg-color); color: var(--accent); }
.files button:disabled { opacity: .6; cursor: wait; }
.files span { color: var(--accent); }
@media(max-width: 800px) { .files { max-height: 170px; } }
</style>
