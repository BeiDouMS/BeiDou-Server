<template>
  <el-col :span="element.span" :class="className" @click.stop="activeItem(element)">
    <el-form-item :label="element.label" :label-width="element.labelWidth"
      :required="element.required" v-if="element.layout === 'colFormItem'">
      <render :key="element.tag" :conf="element" v-model="element.defaultValue" />
    </el-form-item>
    <el-row :gutter="element.gutter" :class="element.class" @click.stop="activeItem(element)" v-else>
      <span class="component-name"> {{ element.componentName }} </span>
      <draggable group="componentsGroup" :animation="340" :list="element.children" class="drag-wrapper" item-key="formId"
        ref="draggableItemRef" :component-data="getComponentData()">
        <template #item="scoped">
          <draggable-item :key="scoped.element.renderKey" :drawing-list="element.children ?? []" :element="scoped.element"
            :index="scoped.index" :active-id="activeId" :form-conf="formConf" @activeItem="activeItem"
            @copyItem="copyItem" @deleteItem="deleteItem" />
        </template>
      </draggable>
    </el-row>
    <span class="drawing-item-copy" title="复制" @click.stop="copyItem(element)">
      <el-icon><CopyDocument /></el-icon>
    </span>
    <span class="drawing-item-delete" title="删除" @click.stop="deleteItem(index)">
      <el-icon><Delete /></el-icon>
    </span>
  </el-col>
</template>
<script setup lang="ts" name="DraggableItem">
import draggable from "vuedraggable/dist/vuedraggable.common"
import render from '@/utils/generator/render'

type DrawingItem = {
  formId: string | number
  layout: 'colFormItem' | 'rowFormItem'
  tag?: string
  label?: string
  labelWidth?: number
  span?: number
  required?: boolean
  defaultValue?: unknown
  gutter?: number
  class?: string
  componentName?: string
  children?: DrawingItem[]
  justify?: string
  align?: string
}
const props = defineProps<{
  element: DrawingItem
  index: number
  drawingList: DrawingItem[]
  activeId: string | number
  formConf: { unFocusedComponentBorder?: boolean }
}>()
const draggableItemRef = ref(null)
const emits = defineEmits<{
  activeItem: [item: DrawingItem]
  copyItem: [item: DrawingItem, parent: DrawingItem[]]
  deleteItem: [index: number, parent: DrawingItem[]]
}>()

function activeItem(item: DrawingItem): void {
  emits('activeItem', item)
}
function copyItem(item: DrawingItem, parent?: DrawingItem[]): void {
  emits('copyItem', item, parent ?? props.drawingList)
}
function deleteItem(item: number, parent?: DrawingItem[]): void {
  emits('deleteItem', item, parent ?? props.drawingList)
}

function getComponentData() {
  return {
    gutter: props.element.gutter,
    justify: props.element.justify,
    align: props.element.align
  }
}

const className = computed(() => [
  props.element.layout === 'rowFormItem' ? 'drawing-row-item' : 'drawing-item',
  { 'active-from-item': props.activeId === props.element.formId, 'unfocus-bordered': props.formConf.unFocusedComponentBorder }
])
</script>
