<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useOperation } from '@maple/utils/operation'
import { nodeKinds, type Flow, type Step } from './scriptFlow'

const props = defineProps<{ flow: Flow; disabled: boolean }>()
const { t } = useOperation('lowcodescript')
const selected = ref(0)
const node = computed(() => props.flow.nodes[selected.value])
const kind = ref<Step['type']>('showText')
const playing = ref('')
const play = computed(() => props.flow.nodes.find(n => n.id === playing.value))
const response = ref('')
const branches = computed(() => {
  if (node.value?.type === 'showYesNo') return ['yesNext','noNext'] as const
  if (node.value?.type === 'condition') return ['trueNext','falseNext'] as const
  return [] as const
})
function add() {
  let i = props.flow.nodes.length + 1
  while (props.flow.nodes.some(n => n.id === 'n_' + i)) i++
  const row: Step = { id: 'n_' + i, type: kind.value }
  if (row.type === 'showMenu') row.options = []
  if (row.type === 'end') row.endMethod = 'dispose'
  if (row.type === 'showText') row.method = 'sendNext'
  props.flow.nodes.push(row)
  selected.value = props.flow.nodes.length - 1
}
function remove() {
  if (props.flow.nodes.length < 2) return
  const id = node.value.id
  props.flow.nodes.splice(selected.value,1)
  selected.value = 0
  if (props.flow.entry === id) props.flow.entry = props.flow.nodes[0].id
  playing.value = ''
}
function addOption() {
  const list = node.value.options ||= []
  let key = 0
  while (list.some(o => o.selection === key)) key++
  list.push({ selection: key, label: '', next: '' })
}
function advance(id?: string) { playing.value = id || ''; response.value = '' }
watch(() => props.flow, () => { selected.value = 0; advance() })
</script>

<template>
  <el-form class="tool-stack" :disabled="disabled" label-position="top" @submit.prevent>
    <div class="tool-row">
      {{ t('入口','Entry') }}
      <el-select v-model="flow.entry"><el-option v-for="s in flow.nodes" :key="s.id" :value="s.id" /></el-select>
      <el-select v-model="kind"><el-option v-for="k in nodeKinds" :key="k" :value="k" /></el-select>
      <el-button @click="add">{{ t('新增节点','Add node') }}</el-button>
    </div>
    <div class="tool-row">
      <el-select v-model="selected" filterable>
        <el-option v-for="(s,i) in flow.nodes" :key="i" :value="i" :label="s.id + ' · ' + s.type" />
      </el-select>
      <el-button type="danger" plain :disabled="flow.nodes.length < 2" @click="remove">{{ t('移除节点','Remove node') }}</el-button>
      <el-button @click="advance(node.id)">{{ t('预览此节点','Preview node') }}</el-button>
    </div>
    <div v-if="node" class="tool-box">
      <div class="tool-row">
        ID <el-input v-model.trim="node.id" />
        {{ t('说话人','Speaker') }} <el-input-number v-model="node.speaker" :precision="0" :controls="false" />
      </div>
      <el-input v-model="node.text" type="textarea" :rows="3" :placeholder="t('对话文本','Dialog text')" />
      <div v-if="node.type === 'showText'" class="tool-row">
        <el-select v-model="node.method"><el-option v-for="m in ['sendNext','sendOk','sendNextPrev','sendSimple']" :key="m" :value="m" /></el-select>
        <el-checkbox v-model="node.nextLevel">{{ t('按等级路由','Route by level') }}</el-checkbox>
      </div>
      <template v-if="node.type === 'showMenu'">
        <div v-for="(option,i) in node.options" :key="i" class="tool-row">
          <el-input-number v-model="option.selection" :precision="0" :min="0" :controls="false" style="width:75px" />
          <el-input v-model="option.label" :placeholder="t('选项标题','Label')" />
          <el-select v-model="option.next" :placeholder="t('目标节点','Next node')"><el-option v-for="s in flow.nodes" :key="s.id" :value="s.id" /></el-select>
          <el-button type="danger" link @click="node.options?.splice(i,1)">×</el-button>
        </div>
        <el-button @click="addOption">{{ t('新增选项','Add option') }}</el-button>
      </template>
      <template v-if="node.type === 'input'">
        <el-input v-model="node.prompt" :placeholder="t('提示语','Prompt')" />
        <div class="tool-row"><el-input v-model.trim="node.var" :placeholder="t('变量名','Variable')" /><el-checkbox v-model="node.numeric">{{ t('数字输入','Numeric input') }}</el-checkbox></div>
      </template>
      <el-input v-if="node.type === 'action'" :model-value="node.statements?.join('\n')" type="textarea" :rows="4"
        :placeholder="t('每行一条动作语句','One action per line')" @update:model-value="(v:string) => node.statements = v.split('\n').filter(s => s.trim())" />
      <el-input v-if="node.type === 'condition'" v-model="node.expression" :placeholder="t('条件表达式','Condition')" />
      <div v-for="field in branches" :key="field" class="tool-row">
        {{ field }} <el-select v-model="node[field]" clearable><el-option v-for="s in flow.nodes" :key="s.id" :value="s.id" /></el-select>
      </div>
      <div class="tool-row">
        <template v-if="node.type !== 'end'">
          {{ t('下一节点','Next step') }} <el-select v-model="node.next" filterable clearable><el-option v-for="s in flow.nodes" :key="s.id" :value="s.id" /></el-select>
        </template>
        <el-select v-else v-model="node.endMethod"><el-option value="dispose" /><el-option value="ok" label="sendOk + dispose" /></el-select>
      </div>
    </div>
    <div class="tool-row">
      <el-button type="primary" plain @click="advance(flow.entry)">{{ t('从入口演练','Play from entry') }}</el-button>
      <el-button @click="advance()">{{ t('结束演练','Stop preview') }}</el-button>
      <span class="tool-note">{{ t('仅模拟跳转，不执行动作。','Navigation preview only. Actions are never executed.') }}</span>
    </div>
    <div v-if="play" class="tool-box">
      <b>{{ play.id }} · {{ play.speaker || flow.targetKey }}</b>
      <pre>{{ play.prompt || play.text || play.expression || play.type }}</pre>
      <div class="tool-row">
        <template v-if="play.type === 'showMenu'"><el-button v-for="o in play.options" :key="o.selection" @click="advance(o.next)">{{ o.label || o.selection }}</el-button></template>
        <template v-else-if="play.type === 'showYesNo' || play.type === 'condition'">
          <el-button @click="advance(play.type === 'condition' ? play.trueNext : play.yesNext)">{{ t('是','Yes') }}</el-button>
          <el-button @click="advance(play.type === 'condition' ? play.falseNext : play.noNext)">{{ t('否','No') }}</el-button>
        </template>
        <template v-else>
          <el-input v-if="play.type === 'input'" v-model="response" :type="play.numeric ? 'number' : 'text'" />
          <el-button @click="advance(play.next)">{{ play.next ? t('下一步','Next') : t('结束','End') }}</el-button>
        </template>
      </div>
    </div>
  </el-form>
</template>
