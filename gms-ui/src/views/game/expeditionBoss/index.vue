<template>
  <div class="container">
    <Breadcrumb />
    <a-card class="general-card" :title="$t('menu.game.expeditionBoss')">
      <a-tabs type="card-gutter" :default-active-key="'types'" @change="onTabChange">
        <!-- 类型配置 -->
        <a-tab-pane key="types" :title="$t('exp.tab.types')">
          <a-table :columns="typeColumns" :data="types" :loading="typeLoading" row-key="type" size="small" :pagination="false">
            <template #type="{ record }">
              <a-space :size="4">
                <a-tag :color="record.group === 'PQ' ? 'orange' : 'blue'">{{ record.group === 'PQ' ? '组队副本' : '远征Boss' }}</a-tag>
                <span>{{ typeLabel(record.type) }}</span>
              </a-space>
            </template>
            <template #map="{ record }">
              <span v-if="record.mapId">{{ record.mapId }}（{{ record.mapName || '-' }}）</span>
              <span v-else class="ch-detail">-</span>
            </template>
            <template #dailyLimit="{ record }">
              <a-space>
                <a-input-number v-model="limitDrafts[record.type]" :min="0" :max="99" size="small" style="width: 80px" />
                <a-button size="small" type="primary" @click="saveLimit(record)">{{ $t('exp.btn.save') }}</a-button>
              </a-space>
            </template>
          </a-table>
          <div class="missing-bosses" v-if="missingBosses.length">
            <h4>{{ $t('exp.missing.title') }}</h4>
            <a-tag v-for="b in missingBosses" :key="b.name" color="gray">{{ b.name }}（{{ b.note }}）</a-tag>
          </div>
        </a-tab-pane>

        <!-- 已用次数 -->
        <a-tab-pane key="usage" :title="$t('exp.tab.usage')">
          <a-form :model="usageFilter" layout="inline" style="margin-bottom: 12px">
            <a-form-item :label="$t('exp.filter.type')">
              <a-select v-model="usageFilter.bossType" allow-clear style="width: 150px">
                <a-option v-for="t in types" :key="t.type" :value="t.type">{{ typeLabel(t.type) }}</a-option>
              </a-select>
            </a-form-item>
            <a-form-item :label="$t('exp.filter.cid')">
              <a-input-number v-model="usageFilter.cid" :min="1" style="width: 110px" allow-clear />
            </a-form-item>
            <a-form-item :label="$t('exp.filter.name')">
              <a-input v-model="usageFilter.name" allow-clear style="width: 120px" />
            </a-form-item>
            <a-form-item :label="$t('exp.filter.weekly')"><a-switch v-model="usageFilter.weekly" /></a-form-item>
            <a-form-item>
              <a-space>
                <a-button type="primary" @click="loadUsage">{{ $t('wildBoss.btn.search') }}</a-button>
                <a-button @click="resetUsageFilter">{{ $t('wildBoss.btn.reset') }}</a-button>
              </a-space>
            </a-form-item>
          </a-form>
          <a-table :columns="usageColumns" :data="usage" :loading="usageLoading" row-key="key" size="small">
            <template #used="{ record }">
              <a-tag :color="record.limit && record.used >= record.limit ? 'red' : 'green'">
                {{ record.used }} / {{ record.limit || $t('exp.unlimited') }}
              </a-tag>
            </template>
            <template #ops="{ record }">
              <a-popconfirm :title="$t('exp.confirm.reset')" @confirm="doResetUsage(record)">
                <a-button size="small" status="danger">{{ $t('exp.btn.resetUsage') }}</a-button>
              </a-popconfirm>
            </template>
          </a-table>
        </a-tab-pane>

        <!-- 击杀审计 -->
        <a-tab-pane key="kill" :title="$t('exp.tab.kill')">
          <a-form :model="killFilter" layout="inline" style="margin-bottom: 12px">
            <a-form-item :label="$t('exp.filter.type')">
              <a-select v-model="killFilter.expeditionType" allow-clear style="width: 250px">
                <a-option v-for="t in types" :key="t.type" :value="t.type">{{ typeLabel(t.type) }}</a-option>
              </a-select>
            </a-form-item>
            <a-form-item :label="$t('exp.filter.bossName')"><a-input v-model="killFilter.bossName" allow-clear style="width: 130px" /></a-form-item>
            <a-form-item :label="$t('exp.filter.leader')"><a-input v-model="killFilter.leaderName" allow-clear style="width: 120px" /></a-form-item>
            <a-form-item :label="$t('exp.filter.killer')"><a-input v-model="killFilter.killerName" allow-clear style="width: 120px" /></a-form-item>
            <a-form-item :label="$t('wildBoss.filter.dateRange')">
              <a-range-picker v-model="killFilter.range" show-time format="YYYY-MM-DD HH:mm:ss.SSS" value-format="YYYY-MM-DD HH:mm:ss.SSS" style="width: 370px" />
            </a-form-item>
            <a-form-item>
              <a-space>
                <a-button type="primary" @click="loadKills">{{ $t('wildBoss.btn.search') }}</a-button>
                <a-button @click="resetKillFilter">{{ $t('wildBoss.btn.reset') }}</a-button>
              </a-space>
            </a-form-item>
          </a-form>
          <a-table :columns="killColumns" :data="kills" :loading="killLoading" row-key="id" size="small" :scroll="{ x: 1500 }">
            <template #killType="{ record }">{{ typeLabel(record.expeditionType) }}</template>
            <template #duration="{ record }">{{ formatDurationMs(record.durationMs) }}</template>
            <template #endAt="{ record }">{{ formatTime(record.killAt) }}</template>
            <template #startAt="{ record }">{{ formatTime(record.startAt) }}</template>
            <template #participants="{ record }">
              <participants-cell :detail="record.damageDetail" />
            </template>
          </a-table>
        </a-tab-pane>

        <!-- 事件/操作审计 + 统计 -->
        <a-tab-pane key="audit" :title="$t('exp.tab.audit')">
          <a-space direction="vertical" style="width: 100%" :size="16">
            <div>
              <h4>{{ $t('exp.stat.title') }}</h4>
              <a-space :size="8">
                <a-select v-model="statGroup" style="width: 120px" @change="loadStats">
                  <a-option value="type">{{ $t('exp.stat.byType') }}</a-option>
                  <a-option value="boss">{{ $t('exp.stat.byBoss') }}</a-option>
                </a-select>
                <a-button size="small" @click="loadStats">{{ $t('wildBoss.btn.refresh') }}</a-button>
              </a-space>
              <a-table :columns="statColumns" :data="stats" row-key="key" size="small" :pagination="false" style="margin-top: 8px">
                <template #avgDuration="{ record }">{{ formatDurationMs(record.avgDurationMs) }}</template>
              </a-table>
            </div>
            <div>
              <h4>{{ $t('exp.event.title') }}</h4>
              <a-form :model="eventFilter" layout="inline" style="margin-bottom: 8px">
                <a-form-item :label="$t('exp.filter.type')">
                  <a-select v-model="eventFilter.expeditionType" allow-clear style="width: 150px">
                    <a-option v-for="t in types" :key="t.type" :value="t.type">{{ typeLabel(t.type) }}</a-option>
                  </a-select>
                </a-form-item>
                <a-form-item :label="$t('exp.filter.name')"><a-input v-model="eventFilter.characterName" allow-clear style="width: 120px" /></a-form-item>
                <a-form-item :label="$t('exp.filter.eventType')">
                  <a-select v-model="eventFilter.eventType" allow-clear style="width: 120px">
                    <a-option v-for="e in ['JOIN','ENTER','EXIT','KILL','TIMEOUT','FAIL']" :key="e" :value="e">{{ eventLabel(e) }}</a-option>
                  </a-select>
                </a-form-item>
                <a-form-item><a-button type="primary" @click="loadEvents">{{ $t('wildBoss.btn.search') }}</a-button></a-form-item>
              </a-form>
              <a-table :columns="eventColumns" :data="events" row-key="id" size="small" :pagination="{ pageSize: 20 }">
                <template #eventType="{ record }">{{ eventLabel(record.eventType) }}</template>
                <template #at="{ record }">{{ formatTime(record.eventAt) }}</template>
              </a-table>
            </div>
            <div>
              <h4>{{ $t('exp.op.title') }}</h4>
              <a-button size="small" @click="loadOps">{{ $t('wildBoss.btn.refresh') }}</a-button>
              <a-table :columns="opColumns" :data="ops" row-key="id" size="small" :pagination="{ pageSize: 20 }" style="margin-top: 8px">
                <template #opType="{ record }">{{ opLabel(record.opType) }}</template>
                <template #at="{ record }">{{ formatTime(record.opAt) }}</template>
              </a-table>
            </div>
          </a-space>
        </a-tab-pane>
      </a-tabs>
    </a-card>
  </div>
</template>

<script setup lang="ts">
import { defineComponent, h, onMounted, reactive, ref } from 'vue';
import { Message } from '@arco-design/web-vue';
import type { TableColumnData } from '@arco-design/web-vue/es/table/interface';
import { useI18n } from 'vue-i18n';
import Breadcrumb from '@/components/breadcrumb/index.vue';
import {
  getExpeditionTypes, getMissingExpeditionBosses, setExpeditionDailyLimit, getExpeditionUsage, resetExpeditionUsage,
  getExpeditionKillLog, getExpeditionEvents, getExpeditionOps, getExpeditionStats,
  type ExpeditionTypeVO, type UsageRow, type KillRow, type EventRow, type OpRow, type StatRow, type Participant,
} from '@/api/expeditionBoss';

const { t } = useI18n();
const $t = (key: string, params?: Record<string, any>) => {
  const text = t(String(key));
  return params ? text.replace(/\{(\w+)\}/g, (_, k) => String(params[k] ?? '')) : text;
};

/** 参与者伤害明细单元格：显示个人总伤害 + 占比（服务端已算好 ratio）。 */
const ParticipantsCell = defineComponent({
  name: 'ParticipantsCell',
  props: { detail: { type: String, default: '[]' } },
  setup(props) {
    return () => {
      let list: Participant[] = [];
      try { list = JSON.parse(props.detail || '[]'); } catch (e) { list = []; }
      return h('div', { class: 'participant-list' }, list.map((p) =>
        h('a-tag', { color: p.isMvp ? 'red' : 'arcoblue', key: p.cid },
          { default: () => `${p.name} · ${p.damage.toLocaleString()} (${p.ratio}%)${p.isMvp ? ' ★' : ''}` })
      ));
    };
  },
});

const types = ref<ExpeditionTypeVO[]>([]);
const missingBosses = ref<Array<{ name: string; note: string; mobId: string }>>([]);
const limitDrafts = reactive<Record<string, number>>({});
const typeLoading = ref(false);
const usage = ref<Array<UsageRow & { key: string }>>([]);
const usageLoading = ref(false);
const kills = ref<KillRow[]>([]);
const killLoading = ref(false);
const events = ref<EventRow[]>([]);
const ops = ref<OpRow[]>([]);
const stats = ref<StatRow[]>([]);
const statGroup = ref('type');

const usageFilter = reactive<{ bossType?: string; cid?: number; name?: string; weekly?: boolean }>({});
const killFilter = reactive<{ expeditionType?: string; bossName?: string; leaderName?: string; killerName?: string; range?: string[] }>({});
const eventFilter = reactive<{ expeditionType?: string; characterName?: string; eventType?: string }>({});

const typeColumns: TableColumnData[] = [
  { title: $t('exp.col.type'), slotName: 'type', width: 240 },
  { title: $t('exp.col.map'), slotName: 'map', width: 200 },
  { title: $t('exp.col.size'), dataIndex: 'maxSize', width: 90 },
  { title: $t('exp.col.level'), dataIndex: 'minLevel', width: 90 },
  { title: $t('exp.col.regMinutes'), dataIndex: 'registrationMinutes', width: 100 },
  { title: $t('exp.col.dailyLimit'), slotName: 'dailyLimit', width: 180 },
];

const usageColumns: TableColumnData[] = [
  { title: $t('exp.col.cid'), dataIndex: 'characterId', width: 100 },
  { title: $t('exp.col.name'), dataIndex: 'characterName', width: 130 },
  { title: $t('exp.col.type'), dataIndex: 'bossType', width: 140 },
  { title: $t('exp.col.used'), slotName: 'used', width: 120 },
  { title: '操作', slotName: 'ops', width: 120 },
];

const killColumns: TableColumnData[] = [
  { title: $t('exp.col.type'), slotName: 'killType', width: 240 },
  { title: $t('exp.col.boss'), dataIndex: 'bossName', width: 130 },
  { title: $t('exp.col.duration'), slotName: 'duration', width: 100 },
  { title: $t('exp.col.startAt'), slotName: 'startAt', width: 210 },
  { title: $t('exp.col.endAt'), slotName: 'endAt', width: 210 },
  { title: $t('exp.col.leader'), dataIndex: 'leaderName', width: 120 },
  { title: $t('exp.col.killer'), dataIndex: 'killerName', width: 120 },
  { title: $t('exp.col.mvp'), dataIndex: 'mvpName', width: 120 },
  { title: $t('exp.col.totalDamage'), dataIndex: 'totalDamage', width: 120, render: ({ record }: { record: any }) => record.totalDamage.toLocaleString() },
  { title: $t('exp.col.participants'), slotName: 'participants', width: 420 },
];

const statColumns: TableColumnData[] = [
  { title: $t('exp.col.key'), dataIndex: 'key', width: 160 },
  { title: $t('exp.col.count'), dataIndex: 'count', width: 90 },
  { title: $t('exp.col.avgDuration'), slotName: 'avgDuration', width: 110 },
  { title: $t('exp.col.minDuration'), dataIndex: 'minDurationMs', width: 130, render: ({ record }: { record: any }) => formatDurationMs(record.minDurationMs) },
  { title: $t('exp.col.maxDuration'), dataIndex: 'maxDurationMs', width: 130, render: ({ record }: { record: any }) => formatDurationMs(record.maxDurationMs) },
  { title: $t('exp.col.avgParticipants'), dataIndex: 'avgParticipants', width: 110 },
];

const eventColumns: TableColumnData[] = [
  { title: $t('exp.col.type'), dataIndex: 'expeditionType', width: 130 },
  { title: $t('exp.col.cid'), dataIndex: 'characterId', width: 90 },
  { title: $t('exp.col.name'), dataIndex: 'characterName', width: 120 },
  { title: $t('exp.col.eventType'), slotName: 'eventType', width: 150 },
  { title: $t('exp.col.detail'), dataIndex: 'detail', width: 260 },
  { title: $t('exp.col.at'), slotName: 'at', width: 170 },
];

const opColumns: TableColumnData[] = [
  { title: $t('exp.col.operator'), dataIndex: 'operator', width: 120 },
  { title: $t('exp.col.opType'), slotName: 'opType', width: 150 },
  { title: $t('exp.col.type'), dataIndex: 'expeditionType', width: 130 },
  { title: $t('exp.col.targetCid'), dataIndex: 'targetCid', width: 100 },
  { title: $t('exp.col.detail'), dataIndex: 'detail', width: 260 },
  { title: $t('exp.col.at'), slotName: 'at', width: 170 },
];

/** 耗时标准格式：HH:mm:ss.SSS（输入秒，保留毫秒；DB 原始毫秒见 formatDurationMs）。 */
function formatDuration(sec: number) { return formatDurationMs(Math.round((sec || 0) * 1000)); }
/** 耗时标准格式：HH:mm:ss.SSS（输入毫秒，直接来自 DB duration_ms）。 */
function formatDurationMs(ms: number) {
  ms = Math.max(0, Math.floor(ms || 0));
  const h = Math.floor(ms / 3600000);
  const m = Math.floor((ms % 3600000) / 60000);
  const s = Math.floor((ms % 60000) / 1000);
  const milli = ms % 1000;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}.${String(milli).padStart(3, '0')}`;
}
/** 时间标准格式：yyyy-MM-dd HH:mm:ss.SSS（服务端返回 ISO/本地时间字符串）。 */
function formatTime(v: string) {
  if (!v) return '-';
  const d = new Date(v);
  if (isNaN(d.getTime())) return v;
  const p = (n: number, len = 2) => String(n).padStart(len, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}.${p(d.getMilliseconds(), 3)}`;
}

/** 下拉选项与击杀记录统一使用 getTypes 的名称，历史类型保留枚举值。 */
function typeLabel(t: string) {
  const label = types.value.find((row) => row.type === t)?.nameZh;
  return label && label !== t ? `${label} · ${t}` : t;
}
const EVENT_ZH: Record<string, string> = { JOIN: '加入', ENTER: '进入', EXIT: '退出', KILL: '击杀', TIMEOUT: '超时', FAIL: '失败' };
function eventLabel(e: string) { return EVENT_ZH[e] ? `${e}（${EVENT_ZH[e]}）` : e; }
const OP_ZH: Record<string, string> = { SET_LIMIT: '改次数', RESET_USAGE: '重置次数', ADD_USAGE: '增加次数' };
function opLabel(o: string) { return OP_ZH[o] ? `${o}（${OP_ZH[o]}）` : o; }

async function loadTypes() {
  typeLoading.value = true;
  try {
    const res = await getExpeditionTypes();
    types.value = (res.data || []) as ExpeditionTypeVO[];
    types.value.forEach((t) => { limitDrafts[t.type] = t.dailyLimit; });
    try { missingBosses.value = (await getMissingExpeditionBosses()).data || []; } catch (e) { /* 标注非关键 */ }
  } catch (e) { Message.error($t('exp.msg.fail')); }
  finally { typeLoading.value = false; }
}
async function saveLimit(rec: ExpeditionTypeVO) {
  try {
    await setExpeditionDailyLimit({ type: rec.type, limit: limitDrafts[rec.type] || 0 });
    Message.success($t('exp.msg.ok'));
    await loadTypes();
  } catch (e) { Message.error($t('exp.msg.fail')); }
}
async function loadUsage() {
  usageLoading.value = true;
  try {
    const res = await getExpeditionUsage({
      bossType: usageFilter.bossType || undefined, cid: usageFilter.cid || undefined,
      name: usageFilter.name || undefined, weekly: usageFilter.weekly || false, offset: 0, limit: 100,
    });
    usage.value = ((res.data || []) as UsageRow[]).map((r) => ({ ...r, key: `${r.characterId}:${r.bossType}:${r.weekly}` }));
  } catch (e) { Message.error($t('exp.msg.fail')); }
  finally { usageLoading.value = false; }
}
function resetUsageFilter() { usageFilter.bossType = undefined; usageFilter.cid = undefined; usageFilter.name = undefined; usageFilter.weekly = false; loadUsage(); }
async function doResetUsage(rec: UsageRow) {
  try {
    await resetExpeditionUsage({ cid: rec.characterId, bossType: rec.bossType, weekly: rec.weekly });
    Message.success($t('exp.msg.ok'));
    await loadUsage();
  } catch (e) { Message.error($t('exp.msg.fail')); }
}
async function loadKills() {
  killLoading.value = true;
  try {
    const res = await getExpeditionKillLog({
      expeditionType: killFilter.expeditionType || undefined, bossName: killFilter.bossName || undefined,
      leaderName: killFilter.leaderName || undefined, killerName: killFilter.killerName || undefined,
      from: killFilter.range?.[0], to: killFilter.range?.[1], offset: 0, limit: 100,
    });
    kills.value = (res.data || []) as KillRow[];
  } catch (e) { Message.error($t('exp.msg.fail')); }
  finally { killLoading.value = false; }
}
function resetKillFilter() { killFilter.expeditionType = undefined; killFilter.bossName = undefined; killFilter.leaderName = undefined; killFilter.killerName = undefined; killFilter.range = undefined; loadKills(); }
async function loadEvents() {
  try {
    const res = await getExpeditionEvents({
      expeditionType: eventFilter.expeditionType || undefined, characterName: eventFilter.characterName || undefined,
      eventType: eventFilter.eventType || undefined, offset: 0, limit: 100,
    });
    events.value = (res.data || []) as EventRow[];
  } catch (e) { Message.error($t('exp.msg.fail')); }
}
async function loadOps() {
  try { const res = await getExpeditionOps({ offset: 0, limit: 100 }); ops.value = (res.data || []) as OpRow[]; }
  catch (e) { Message.error($t('exp.msg.fail')); }
}
async function loadStats() {
  try { const res = await getExpeditionStats(statGroup.value); stats.value = (res.data || []) as StatRow[]; }
  catch (e) { Message.error($t('exp.msg.fail')); }
}
function onTabChange(key: string | number) {
  const k = String(key);
  if (k === 'usage') loadUsage();
  else if (k === 'kill') loadKills();
  else if (k === 'audit') { loadStats(); loadEvents(); loadOps(); }
}

onMounted(() => { loadTypes(); });
</script>

<script lang="ts">
export default { name: 'ExpeditionBoss' };
</script>

<style scoped>
.container { padding: 0; }
.general-card { min-height: 600px; }
.participant-list { display: flex; flex-wrap: wrap; gap: 4px; }
.missing-bosses { margin-top: 16px; }
.missing-bosses h4 { margin-bottom: 8px; font-size: 13px; }
</style>
