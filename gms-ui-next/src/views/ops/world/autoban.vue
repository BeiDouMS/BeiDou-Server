<script setup lang="ts">
defineOptions({ name: 'MapleOpsAutoban' })

import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useWorld } from './world'

type Rule = {
  type: string; name: string; disabled: boolean; description: string
  points: number | null; expireTimeSeconds: number | null; defaultPoints: number
  defaultExpireTimeSeconds: number; changePoints: boolean; changeExpireTime: boolean
}
const { api, can, t, query, write, writing } = useWorld('autoban')
const base = '/autoban/v1/'
const { result, load, loading } = query(() => api.get<Rule[]>(base + 'getConfigList'))
const draft = ref<Rule>()
function save() {
  if (!draft.value) return
  const data = { ...draft.value }
  if (!data.changePoints) data.points = null
  if (!data.changeExpireTime) data.expireTimeSeconds = null
  if (!data.type || (data.changePoints && (data.points == null || data.points < 1)) ||
    (data.changeExpireTime && (data.expireTimeSeconds == null || data.expireTimeSeconds < -1))) {
    return ElMessage.warning(t('请检查自定义参数', 'Check the custom settings'))
  }
  void write('edit', (data.disabled ? t('停用检测', 'Disable check') : t('启用检测', 'Enable check')) + ' · ' + data.name,
    () => api.post(base + 'updateConfig', data), async () => { draft.value = undefined; await load() })
}
onMounted(load)
</script>

<template>
  <section class="page-panel world-ops">
    <div class="world-bar"><strong>{{ t('自动封禁规则', 'Automatic ban rules') }}</strong>
      <el-button :loading="loading" @click="load">{{ t('刷新', 'Refresh') }}</el-button>
    </div>
    <el-table :data="result ?? []" v-loading="loading" border stripe size="small">
      <el-table-column :label="t('检测项', 'Check')" min-width="170"><template #default="{ row }">
        <span class="world-name">{{ row.name }}</span>{{ row.type }}
      </template></el-table-column>
      <el-table-column :label="t('状态', 'Status')" width="95"><template #default="{ row }">
        <el-tag :type="row.disabled ? 'info' : 'success'">{{ row.disabled ? t('停用','Off') : t('启用','On') }}</el-tag>
      </template></el-table-column>
      <el-table-column prop="defaultPoints" :label="t('默认分值','Default points')" min-width="105" />
      <el-table-column :label="t('生效分值','Effective points')" min-width="112"><template #default="{ row }">{{ row.points ?? row.defaultPoints }}</template></el-table-column>
      <el-table-column v-for="key in ['defaultExpireTimeSeconds','expireTimeSeconds']" :key="key" min-width="135"
        :label="key === 'expireTimeSeconds' ? t('有效期（秒）','Expiry (s)') : t('默认有效期（秒）','Default expiry (s)')">
        <template #default="{ row }">{{ (row[key] ?? row.defaultExpireTimeSeconds) === -1 ? t('永久','Never') : row[key] ?? row.defaultExpireTimeSeconds }}</template>
      </el-table-column>
      <el-table-column prop="description" :label="t('说明','Description')" min-width="180" show-overflow-tooltip />
      <el-table-column v-if="can('edit')" fixed="right" width="80"><template #default="{ row }">
        <el-button link type="primary" :disabled="writing" @click="draft = { ...(row as Rule) }">{{ t('编辑','Edit') }}</el-button>
      </template></el-table-column>
    </el-table>
    <el-dialog :model-value="!!draft" width="min(500px,94vw)" :title="draft?.name" :show-close="!writing" :close-on-press-escape="!writing"
      :close-on-click-modal="false" append-to-body @close="draft = undefined">
      <el-form v-if="draft" label-position="top" :disabled="writing">
        <el-form-item :label="t('停用检测','Disable check')"><el-switch v-model="draft.disabled" /></el-form-item>
        <el-form-item><el-checkbox v-model="draft.changePoints">{{ t('自定义分值', 'Custom points') }}</el-checkbox>
          <el-input-number v-if="draft.changePoints" v-model="draft.points" :min="1" :max="2147483647" :precision="0" />
        </el-form-item>
        <el-form-item><el-checkbox v-model="draft.changeExpireTime">{{ t('自定义有效秒数，-1 表示永久', 'Custom expiry in seconds, -1 for permanent') }}</el-checkbox>
          <el-input-number v-if="draft.changeExpireTime" v-model="draft.expireTimeSeconds" :min="-1" :max="2147483647" :precision="0" />
        </el-form-item>
        <el-form-item :label="t('说明','Description')"><el-input v-model="draft.description" maxlength="128" /></el-form-item>
      </el-form>
      <template #footer><el-button :disabled="writing" @click="draft = undefined">{{ t('取消','Cancel') }}</el-button>
        <el-button v-if="can('edit')" type="primary" :loading="writing" @click="save">{{ t('保存','Save') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>
