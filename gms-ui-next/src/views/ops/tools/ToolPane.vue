<script setup lang="ts">
defineProps<{ title: string; busy: boolean; failed: string }>()
</script>

<template>
  <section class="page-panel op-tools" :aria-busy="busy">
    <header class="tool-heading">
      <h2>{{ title }}</h2>
      <div class="tool-row"><slot name="actions" /></div>
    </header>
    <el-progress v-if="busy" :percentage="100" :stroke-width="2" :show-text="false" indeterminate />
    <el-alert v-if="failed" :title="failed" type="error" :closable="false" show-icon />
    <slot />
  </section>
</template>

<style>
.op-tools { display: grid; gap: 15px; min-width: 0; grid-template-columns: minmax(0, 1fr); overflow-wrap: anywhere; }
.op-tools .tool-heading, .op-tools .tool-row { display: flex; flex-wrap: wrap; align-items: center; gap: 9px; }
.op-tools .tool-heading { justify-content: space-between; border-bottom: 1px solid var(--line); padding-bottom: 12px; }
.op-tools .tool-heading h2 { margin: 0; color: var(--ink); font-size: 17px; font-weight: 650; }
.op-tools .tool-row > .el-button + .el-button { margin-left: 0; }
.op-tools .tool-row > .el-select, .op-tools .tool-row > .el-input { width: min(100%, 200px); }
.op-tools .tool-split { display: grid; align-items: start; gap: 16px; grid-template-columns: minmax(200px, 26%) minmax(0, 1fr); }
.op-tools .tool-stack, .op-tools .tool-box { display: grid; grid-template-columns: minmax(0,1fr); gap: 12px; min-width: 0; }
.op-tools .tool-box { padding: 14px; border-radius: 5px; border: 1px solid var(--line); background: var(--soft); }
.op-tools .tool-note { color: var(--muted); font-size: 13px; margin: 0; line-height: 1.65; }
.op-tools .el-pagination { overflow-x: auto; padding-bottom: 3px; }
.op-tools .tool-code textarea, .op-tools pre { font: 13px/1.6 Consolas, monospace; tab-size: 2; }
.op-tools .tool-code textarea { white-space: pre; overflow-x: auto; }
.op-tools pre { white-space: pre-wrap; overflow: auto; max-height: 400px; margin: 0; }
.op-tools .el-tree { overflow: auto; max-height: min(64vh, 640px); }
@media (max-width: 800px) {
  .op-tools .tool-split { grid-template-columns: minmax(0, 1fr); }
  .op-tools .el-tree { max-height: 245px; }
  .op-tools .tool-row > .el-select, .op-tools .tool-row > .el-input { flex: 1 1 150px; }
}
</style>
