<template>
  <div class="top-right-btn" :style="style">
    <el-row>
      <el-tooltip class="item" effect="dark" :content="showSearch ? '隐藏搜索' : '显示搜索'" placement="top" v-if="search">
        <el-button circle icon="Search" @click="toggleSearch()" />
      </el-tooltip>
      <el-tooltip class="item" effect="dark" content="刷新" placement="top">
        <el-button circle icon="Refresh" @click="refresh()" />
      </el-tooltip>
      <el-tooltip class="item" effect="dark" content="显隐列" placement="top" v-if="Object.keys(columns).length > 0">
        <el-button circle icon="Menu" @click="showColumn()" v-if="showColumnsType == 'transfer'"/>
        <el-dropdown trigger="click" :hide-on-click="false" style="padding-left: 12px" v-if="showColumnsType == 'checkbox'">
          <el-button circle icon="Menu" />
          <template #dropdown>
            <el-dropdown-menu>
              <!-- 全选/反选 按钮 -->
              <el-dropdown-item>
                <el-checkbox :indeterminate="isIndeterminate" :model-value="isChecked" @change="toggleCheckAll"> 列展示 </el-checkbox>
              </el-dropdown-item>
              <div class="check-line"></div>
              <template v-for="[key, item] in columnEntries" :key="key">
                <el-dropdown-item>
                  <el-checkbox v-model="item.visible" @change="saveStorage()" :label="item.label" />
                </el-dropdown-item>
              </template>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </el-tooltip>
    </el-row>
    <el-dialog :title="title" v-model="open" append-to-body>
      <el-transfer
        :titles="['显示', '隐藏']"
        v-model="value"
        :data="transferData"
        @change="dataChange"
      ></el-transfer>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import cache from '@/plugins/cache'
import type { TableShowColumns } from '@/types/api/common'

const props = defineProps({
  /* 是否显示检索条件 */
  showSearch: {
    type: Boolean,
    default: true
  },
  /* 显隐列信息（数组格式、对象格式） */
  columns: {
    type: [Array, Object] as PropType<TableShowColumns[] | Record<string, TableShowColumns>>,
    default: () => ({})
  },
  /* 是否显示检索图标 */
  search: {
    type: Boolean,
    default: true
  },
  /* 显隐列类型（transfer穿梭框、checkbox复选框） */
  showColumnsType: {
    type: String,
    default: "checkbox"
  },
  /* 右外边距 */
  gutter: {
    type: Number,
    default: 10
  },
  /* 列显隐状态记忆的 localStorage key（传入则启用记忆，不传则不记忆） */
  storageKey: {
    type: String,
    default: ""
  }
})

const emits = defineEmits(['update:showSearch', 'queryTable'])

// 显隐数据
const value = ref<number[]>([])
// 弹出层标题
const title = ref("显示/隐藏")
// 是否显示弹出层
const open = ref(false)

const style = computed(() => {
  const ret: Record<string, string> = {}
  if (props.gutter) {
    ret.marginRight = `${props.gutter / 2}px`
  }
  return ret
})

// 对数组与具名列使用同一套显隐逻辑，持久化时保留原键名。
const columnEntries = computed(() => Object.entries<TableShowColumns>(props.columns))
const isChecked = computed(() => columnEntries.value.every(([, col]) => col.visible))
const isIndeterminate = computed(() => !isChecked.value && columnEntries.value.some(([, col]) => col.visible))
const transferData = computed(() => columnEntries.value.map(([, col], key) => ({ key, label: col.label })))

// 搜索
const { proxy } = getCurrentInstance()!
function toggleSearch(): void {
  let el: HTMLElement | null = proxy!.$el
  let formEl: HTMLElement | null = null
  while ((el = el!.parentElement) && el !== document.body) {
    if ((formEl = el.querySelector('.el-form'))) break
  }
  if (!formEl) return emits('update:showSearch', !props.showSearch)
  animateSearch(formEl, props.showSearch)
}
function animateSearch(el: HTMLElement, isHide: boolean): void {
  const DURATION = 260
  const TRANSITION = 'max-height 0.25s ease, opacity 0.2s ease'
  const clear = () => Object.assign(el.style, { transition: '', maxHeight: '', opacity: '', overflow: '' })
  Object.assign(el.style, { overflow: 'hidden', transition: '' })
  if (isHide) {
    Object.assign(el.style, { maxHeight: el.scrollHeight + 'px', opacity: '1', transition: TRANSITION })
    requestAnimationFrame(() => Object.assign(el.style, { maxHeight: '0', opacity: '0' }))
    setTimeout(() => { emits('update:showSearch', false); clear() }, DURATION)
  } else {
    emits('update:showSearch', true)
    nextTick(() => {
      Object.assign(el.style, { maxHeight: '0', opacity: '0' })
      requestAnimationFrame(() => requestAnimationFrame(() => {
        Object.assign(el.style, { transition: TRANSITION, maxHeight: el.scrollHeight + 'px', opacity: '1' })
      }))
      setTimeout(clear, DURATION)
    })
  }
}

// 刷新
function refresh(): void {
  emits("queryTable")
}

// 右侧列表元素变化
function dataChange(data: (string | number)[]): void {
  columnEntries.value.forEach(([, col], index) => { col.visible = !data.includes(index) })
  saveStorage()
}

function showColumn(): void {
  open.value = true
}

if (props.storageKey) {
  try {
    const saved = cache.local.getJSON(props.storageKey)
    columnEntries.value.forEach(([key, col]) => {
      if (typeof saved?.[key] === 'boolean') col.visible = saved[key]
    })
  } catch { /* 已损坏的偏好不应阻止渲染 */ }
}
if (props.showColumnsType === 'transfer') {
  value.value = columnEntries.value.flatMap(([, col], index) => col.visible ? [] : [index])
}

function toggleCheckAll(): void {
  const next = !isChecked.value
  columnEntries.value.forEach(([, col]) => { col.visible = next })
  saveStorage()
}

function saveStorage(): void {
  if (!props.storageKey) return
  const state = Object.fromEntries(columnEntries.value.map(([key, col]) => [key, col.visible]))
  try { cache.local.setJSON(props.storageKey, state) } catch { /* 禁用本地存储时仍可操作 */ }
}
</script>

<style lang='scss' scoped>
:deep(.el-transfer__button) {
  border-radius: 50%;
  display: block;
  margin-left: 0px;
}
:deep(.el-transfer__button:first-child) {
  margin-bottom: 10px;
}
:deep(.el-dropdown-menu__item) {
  line-height: 30px;
  padding: 0 17px;
}
.check-line {
  width: 90%;
  height: 1px;
  background-color: #ccc;
  margin: 3px auto;
}
</style>
