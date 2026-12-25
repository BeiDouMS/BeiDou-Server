<script setup lang="ts">
import type { Field, Row } from './world'
defineProps<{ fields: Field[]; row: Row; disabled?: boolean }>()
</script>

<template>
  <el-form class="world-grid" label-position="top" :disabled="disabled" @submit.prevent>
    <template v-for="f in fields" :key="f.key">
      <el-form-item v-if="f.kind !== 'read'" :label="f.label" :required="f.required" :data-field="f.key">
        <el-input-number v-if="f.kind === 'number'" :model-value="row[f.key] as number | null" controls-position="right"
          :min="f.min" :max="f.max" :precision="f.digits" :step="f.digits ? 0.05 : 1"
          @update:model-value="row[f.key] = $event ?? null" />
        <el-switch v-else-if="f.kind === 'switch'" :model-value="row[f.key] === 1"
          @update:model-value="row[f.key] = $event ? 1 : 0" />
        <el-switch v-else-if="f.kind === 'boolean'" :model-value="row[f.key] === true"
          @update:model-value="row[f.key] = $event" />
        <el-color-picker v-else-if="f.kind === 'rgb'" color-format="hex"
          :model-value="row[f.key] == null ? undefined : '#' + Number(row[f.key]).toString(16).padStart(6, '0')"
          @update:model-value="row[f.key] = $event ? parseInt($event.slice(1), 16) : null" />
        <el-select v-else-if="f.kind === 'select'" :disabled="f.fixed && row.id != null" :model-value="row[f.key] as number | string | undefined"
          :clearable="f.nullable" filterable @update:model-value="row[f.key] = $event ?? null">
          <el-option v-for="o in f.options" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <el-time-picker v-else-if="f.kind === 'time'" :model-value="row[f.key] as string | undefined"
          value-format="HH:mm:ss" @update:model-value="row[f.key] = $event || null" />
        <el-date-picker v-else-if="f.kind === 'datetime'" type="datetime" :model-value="row[f.key] as string | undefined"
          value-format="YYYY-MM-DD HH:mm:ss" @update:model-value="row[f.key] = $event || null" />
        <el-input v-else :model-value="String(row[f.key] ?? '')" :maxlength="f.max" clearable
          @update:model-value="row[f.key] = $event" />
      </el-form-item>
    </template>
  </el-form>
</template>
