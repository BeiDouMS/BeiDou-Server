<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useWorld, type Row, type Option } from './world'
import { skies } from './skies'

const p = defineProps<{ mode: 'quick' | 'override' }>()
const emit = defineEmits<{ changed: [] }>()
const { t, api, query, write, writing, can } = useWorld('weather')
const base = '/weather/v1/'
type Quick = { timeOptions: Option[]; skyOptions: Option[]; skyName: string; timeFrozen: boolean; skyForced: boolean; bareSky: boolean }
const quick = query(() => api.get<Quick>(base + 'quick/status'))
const list = query(() => api.get<Row[]>(base + 'override/list'))
const status = quick.result
const refresh = p.mode === 'quick' ? quick.load : list.load
const form = reactive({ time: 'keep', sky: 'keep', clock: '12:00', snap: true })
const profile = ref<number>()
const time = ref('')
const bare = ref(false)
const hold = ref<number>(3600000)
const note = ref('')
const preview = computed(() => ['!weather', form.time === 'clock' ? form.clock : form.time === 'keep' ? '' : form.time,
  form.sky === 'keep' ? '' : form.sky].filter(Boolean).join(' '))
const frozen = computed(() => writing.value || !can('publish'))
async function changed() { emit('changed'); await refresh() }
function apply(auto: boolean) {
  const body = auto ? { auto: true, snap: true } : { ...form }
  if (!auto && ((form.time === 'keep' && form.sky === 'keep') || (form.time === 'clock' && !form.clock))) {
    return ElMessage.warning(t('请选择要切换的时间或天气','Choose a time or sky to change'))
  }
  void write('publish', auto ? t('解除全部天气、时间覆盖，恢复自然循环？','Clear overrides and resume natural weather?') :
    t('向全服应用', 'Apply globally') + ' · ' + preview.value,
    () => api.postRaw(base + 'apply', body), async () => {
      if (auto) { form.time = 'keep'; form.sky = 'keep' }
      await changed()
    })
}
function setOverride() {
  if (!Number.isSafeInteger(hold.value) || hold.value < 1000 ||
    (profile.value == null && !time.value && !bare.value)) return ElMessage.warning(t('请检查覆盖内容和持续时间','Check override settings and duration'))
  const [hour, minute] = (time.value || '').split(':').map(Number)
  const data = { profileId: profile.value ?? null, timeMinute: time.value ? hour * 60 + minute : null,
    bareSky: bare.value, holdMs: hold.value, remark: note.value }
  void write('publish', t('写入全局覆盖并生效','Apply global override') + ' · ' + hold.value / 1000 + ' s',
    () => api.postRaw(base + 'override/set', data), changed)
}
function clear() {
  void write('remove', t('清除所有生效的全局覆盖？','Clear all active global overrides?'),
    () => api.post(base + 'override/clear', {}), changed)
}
function clock(n: number | null) {
  return n == null ? '—' : [Math.floor(n/60),n%60].map(v => String(v).padStart(2, '0')).join(':')
}
onMounted(refresh)
</script>

<template>
  <div v-if="mode === 'quick'">
    <div class="world-bar">
      <strong>{{ t('实时控制','Live controls') }}</strong>
      <el-button :loading="quick.loading.value" @click="refresh">{{ t('刷新','Refresh') }}</el-button>
    </div>
    <template v-if="status">
      <div class="world-hint">{{ status.timeFrozen ? t('时间冻结','Frozen clock') : t('自然时间','Natural clock') }} ·
        {{ status.skyForced ? t('固定天气','Fixed sky') : t('自然天气','Natural sky') }} · {{ status.skyName }}
        <span v-if="status.bareSky"> · {{ t('裸天','Bare sky') }}</span></div>
      <el-form class="world-grid" label-position="top" :disabled="frozen">
        <el-form-item :label="t('时段','Time')"><el-select v-model="form.time">
          <el-option v-for="o in status.timeOptions" :key="o.value" :label="t(o.label, String(o.value))" :value="o.value" />
        </el-select></el-form-item>
        <el-form-item v-if="form.time === 'clock'" :label="t('指定时刻','Custom time')"><el-time-picker v-model="form.clock" format="HH:mm" value-format="HH:mm" /></el-form-item>
        <el-form-item :label="t('天空','Sky')"><el-select v-model="form.sky">
          <el-option v-for="o in status.skyOptions" :key="o.value" :label="t(o.label, String(o.value))" :value="o.value" />
        </el-select></el-form-item>
        <el-form-item :label="t('立即切换','Snap immediately')"><el-switch v-model="form.snap" /></el-form-item>
      </el-form>
      <div class="world-bar"><code>{{ preview }}</code>
        <el-button v-if="can('publish')" type="primary" :disabled="writing" @click="apply(false)">{{ t('应用到全服','Apply globally') }}</el-button>
        <el-button v-if="can('publish')" :disabled="writing" @click="apply(true)">{{ t('恢复自动','Resume automatic') }}</el-button>
      </div>
    </template>
  </div>
  <div v-else>
    <el-form v-if="can('publish')" class="world-grid" label-position="top" :disabled="frozen">
      <el-form-item :label="t('固定天气','Sky')"><el-select v-model="profile" clearable>
        <el-option v-for="o in skies(t).slice(0, 9)" :key="o.value" :label="o.label" :value="o.value" />
      </el-select></el-form-item>
      <el-form-item :label="t('覆盖时刻','Override time')"><el-time-picker v-model="time" format="HH:mm" value-format="HH:mm" />
        <el-button v-for="v in ['06:00','12:00','18:00','00:00']" :key="v" link type="primary" @click="time = v">{{ v }}</el-button>
      </el-form-item>
      <el-form-item :label="t('裸天模式','Bare sky')"><el-switch v-model="bare" /></el-form-item>
      <el-form-item :label="t('持续时间（毫秒）','Duration (ms)')"><el-input-number v-model="hold" :min="1000" :step="60000" :precision="0" /></el-form-item>
      <el-form-item :label="t('备注','Notes')"><el-input v-model="note" maxlength="128" /></el-form-item>
    </el-form>
    <div class="world-bar">
      <el-button :loading="list.loading.value" @click="refresh">{{ t('刷新','Refresh') }}</el-button>
      <el-button v-if="can('publish')" :disabled="writing" type="primary" @click="setOverride">{{ t('设置全局覆盖','Apply override') }}</el-button>
      <el-button v-if="can('remove')" :disabled="writing" type="danger" plain @click="clear">{{ t('清除全局覆盖','Clear overrides') }}</el-button>
    </div>
    <el-table size="small" border :data="list.result.value ?? []">
      <el-table-column prop="id" label="ID" width="75" />
      <el-table-column prop="scope" :label="t('范围','Scope')" />
      <el-table-column :label="t('天气','Sky')"><template #default="{ row }">{{ skies(t)[row.profileId]?.label ?? '—' }}</template></el-table-column>
      <el-table-column :label="t('时刻','Clock')"><template #default="{ row }">{{ clock(row.timeMinute) }}</template></el-table-column>
      <el-table-column prop="bareSky" :label="t('裸天','Bare sky')" />
      <el-table-column prop="enabled" :label="t('启用','Enabled')" />
      <el-table-column :label="t('到期时间','Expires')" width="186"><template #default="{ row }">{{ row.expireAt ? new Date(row.expireAt).toLocaleString() : '—' }}</template></el-table-column>
      <el-table-column prop="remark" :label="t('备注','Notes')" />
    </el-table>
  </div>
</template>
