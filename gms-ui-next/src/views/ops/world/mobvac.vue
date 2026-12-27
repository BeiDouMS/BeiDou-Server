<script setup lang="ts">
defineOptions({ name: 'MapleOpsMobvac' })

import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useWorld } from './world'

interface GlobalConfig {
  globalEnabled: boolean
  accessMode: 'ALL' | 'WHITELIST'
  globalStartTime: string | null
  globalEndTime: string | null
  globalDurationMinutes: number
  anchorOffsetX: number
  gatherRadius: number
  portalSafeRadius: number
  toggleCooldownSec: number
  afkTimeoutMinutes: number
  abortOnEliteOrBoss: boolean
  forbiddenMapIds: string
  anticheatEnabled: boolean
  anticheatAction: 'LOG_ONLY' | 'KICK' | 'BAN'
  rollbackIllegalMove: boolean
  maxStepDistancePx: number
  maxUpwardJumpPx: number
  clusterMobThreshold: number
  rangeTolerancePx: number
  scoreWindowSec: number
  scoreThreshold: number
  gmExempt: boolean
  updatedBy?: string
  updatedAt?: string
}

interface UserRule {
  id?: number | null
  targetType: 'CHARACTER' | 'ACCOUNT'
  targetId: number
  targetName: string
  ruleMode: 'ALLOW' | 'DENY'
  enabled: boolean
  windowMode: 'INHERIT' | 'CUSTOM'
  startTime: string | null
  endTime: string | null
  durationMode: 'INHERIT' | 'UNLIMITED' | 'CUSTOM'
  durationMinutes: number
  remark: string
  updatedBy?: string
  updatedAt?: string
}

interface TargetLookup {
  targetType: 'CHARACTER' | 'ACCOUNT'
  targetId: number
  targetName: string
  accountId: number
  accountName: string
}

interface LiveSession {
  worldId: number
  channelId: number
  mapId: number
  mapName: string
  ownerAccountId: number
  ownerCharId: number
  ownerName: string
  anchorX: number
  anchorY: number
  anchorFh: number
  gatherRadius: number
  policySource: string
  durationMinutes: number
  startedAt: string
  expireAt: string
  remainingSeconds: number
  lastActivityAt: string
}

interface AuditRow {
  id: number
  eventType: string
  actorType: string
  accountId: number
  characterId: number
  characterName: string
  channelId: number
  mapId: number
  anchorX: number
  anchorY: number
  policySource: string
  durationMinutes: number
  result: string
  reason: string
  detailJson: string | null
  createdAt: string
}

interface DetectRow {
  id: number
  detectType: string
  accountId: number
  characterId: number
  characterName: string
  channelId: number
  mapId: number
  mobId: number
  mobOid: number
  fromX: number
  fromY: number
  toX: number
  toY: number
  distancePx: number
  scoreDelta: number
  scoreTotal: number
  actionTaken: string
  evidenceJson: string | null
  createdAt: string
}

interface PageResult<T> {
  total: number
  page: number
  pageSize: number
  records: T[]
}

const { api, can, t, write, writing } = useWorld('mobvac')

const activeTab = ref('global')
const loadingAll = ref(false)

const summary = ref({
  activeSessionCount: 0,
  userRuleCount: 0,
  todayDetectCount: 0
})

const globalForm = reactive<GlobalConfig>({
  globalEnabled: true,
  accessMode: 'ALL',
  globalStartTime: null,
  globalEndTime: null,
  globalDurationMinutes: 0,
  anchorOffsetX: 60,
  gatherRadius: 80,
  portalSafeRadius: 180,
  toggleCooldownSec: 3,
  afkTimeoutMinutes: 15,
  abortOnEliteOrBoss: true,
  forbiddenMapIds: '',
  anticheatEnabled: true,
  anticheatAction: 'BAN',
  rollbackIllegalMove: true,
  maxStepDistancePx: 450,
  maxUpwardJumpPx: 220,
  clusterMobThreshold: 5,
  rangeTolerancePx: 900,
  scoreWindowSec: 120,
  scoreThreshold: 6,
  gmExempt: true
})

// 个人规则
const rules = ref<UserRule[]>([])
const ruleFilter = reactive({ keyword: '', ruleMode: '', targetType: '' })
const ruleDialogVisible = ref(false)
const targetOptions = ref<TargetLookup[]>([])
const searchingTargets = ref(false)
const ruleDraft = reactive<UserRule>({
  id: null,
  targetType: 'CHARACTER',
  targetId: 0,
  targetName: '',
  ruleMode: 'ALLOW',
  enabled: true,
  windowMode: 'INHERIT',
  startTime: null,
  endTime: null,
  durationMode: 'INHERIT',
  durationMinutes: 0,
  remark: ''
})

// 在线会话
const sessions = ref<LiveSession[]>([])

// 违规检测
const detectLoading = ref(false)
const detectQuery = reactive({
  detectType: '',
  actionTaken: '',
  keyword: '',
  mapId: undefined as number | undefined,
  page: 1,
  pageSize: 20
})
const detectPage = ref<PageResult<DetectRow>>({ total: 0, page: 1, pageSize: 20, records: [] })

// 审计日志
const auditLoading = ref(false)
const auditQuery = reactive({
  eventType: '',
  result: '',
  keyword: '',
  mapId: undefined as number | undefined,
  page: 1,
  pageSize: 20
})
const auditPage = ref<PageResult<AuditRow>>({ total: 0, page: 1, pageSize: 20, records: [] })

const filteredRules = computed(() => {
  const kw = ruleFilter.keyword.trim().toLowerCase()
  return rules.value.filter(r => {
    if (ruleFilter.ruleMode && r.ruleMode !== ruleFilter.ruleMode) return false
    if (ruleFilter.targetType && r.targetType !== ruleFilter.targetType) return false
    if (kw) {
      const hit = r.targetName.toLowerCase().includes(kw)
        || String(r.targetId).includes(kw)
        || (r.remark || '').toLowerCase().includes(kw)
      if (!hit) return false
    }
    return true
  })
})

function formatDateTimeValue(val: string | null | undefined): string | null {
  if (!val) return null
  return val.replace('T', ' ').slice(0, 19)
}

function toIsoLocal(val: string | null | undefined): string | null {
  if (!val) return null
  return val.includes('T') ? val : val.replace(' ', 'T')
}

function applyGlobalConfig(cfg: GlobalConfig) {
  Object.assign(globalForm, cfg, {
    globalStartTime: formatDateTimeValue(cfg.globalStartTime),
    globalEndTime: formatDateTimeValue(cfg.globalEndTime)
  })
}

async function loadOverviewAndCore() {
  if (!can('list')) return
  loadingAll.value = true
  try {
    const [sumRes, ruleRes, sessRes] = await Promise.all([
      api.get<{ globalConfig: GlobalConfig; activeSessionCount: number; userRuleCount: number; todayDetectCount: number }>('/mobVac/v1/summary'),
      api.get<UserRule[]>('/mobVac/v1/rules'),
      api.get<LiveSession[]>('/mobVac/v1/sessions')
    ])
    if (sumRes?.globalConfig) applyGlobalConfig(sumRes.globalConfig)
    summary.value = {
      activeSessionCount: sumRes?.activeSessionCount ?? 0,
      userRuleCount: sumRes?.userRuleCount ?? 0,
      todayDetectCount: sumRes?.todayDetectCount ?? 0
    }
    rules.value = (ruleRes || []).map(r => ({
      ...r,
      startTime: formatDateTimeValue(r.startTime),
      endTime: formatDateTimeValue(r.endTime)
    }))
    sessions.value = sessRes || []
  } finally {
    loadingAll.value = false
  }
}

async function loadDetectLogs() {
  if (!can('list')) return
  detectLoading.value = true
  try {
    detectPage.value = await api.post<PageResult<DetectRow>>('/mobVac/v1/detect/list', {
      detectType: detectQuery.detectType || null,
      actionTaken: detectQuery.actionTaken || null,
      keyword: detectQuery.keyword || null,
      mapId: detectQuery.mapId || null,
      page: detectQuery.page,
      pageSize: detectQuery.pageSize
    })
  } finally {
    detectLoading.value = false
  }
}

async function loadAuditLogs() {
  if (!can('list')) return
  auditLoading.value = true
  try {
    auditPage.value = await api.post<PageResult<AuditRow>>('/mobVac/v1/audit/list', {
      eventType: auditQuery.eventType || null,
      result: auditQuery.result || null,
      keyword: auditQuery.keyword || null,
      mapId: auditQuery.mapId || null,
      page: auditQuery.page,
      pageSize: auditQuery.pageSize
    })
  } finally {
    auditLoading.value = false
  }
}

async function refreshAll() {
  await Promise.all([loadOverviewAndCore(), loadDetectLogs(), loadAuditLogs()])
}

function saveGlobal(sectionLabel: string) {
  const payload = {
    ...globalForm,
    globalStartTime: toIsoLocal(globalForm.globalStartTime),
    globalEndTime: toIsoLocal(globalForm.globalEndTime)
  }
  void write(
    'edit',
    t(`确认保存${sectionLabel}并立即对所有在线地图重算生效？`, `Save ${sectionLabel} and reconcile all live maps immediately?`),
    async () => {
      const saved = await api.post<GlobalConfig>('/mobVac/v1/global', payload)
      if (saved) applyGlobalConfig(saved)
    },
    refreshAll
  )
}

function openCreateRule() {
  Object.assign(ruleDraft, {
    id: null,
    targetType: 'CHARACTER',
    targetId: 0,
    targetName: '',
    ruleMode: 'ALLOW',
    enabled: true,
    windowMode: 'INHERIT',
    startTime: null,
    endTime: null,
    durationMode: 'INHERIT',
    durationMinutes: 0,
    remark: ''
  })
  targetOptions.value = []
  ruleDialogVisible.value = true
}

function openEditRule(row: UserRule) {
  Object.assign(ruleDraft, {
    ...row,
    startTime: formatDateTimeValue(row.startTime),
    endTime: formatDateTimeValue(row.endTime)
  })
  targetOptions.value = row.targetId > 0 ? [{
    targetType: row.targetType,
    targetId: row.targetId,
    targetName: row.targetName,
    accountId: row.targetId,
    accountName: row.targetName
  }] : []
  ruleDialogVisible.value = true
}

async function searchTarget(queryStr: string) {
  if (!queryStr || !queryStr.trim()) {
    targetOptions.value = []
    return
  }
  searchingTargets.value = true
  try {
    targetOptions.value = await api.get<TargetLookup[]>('/mobVac/v1/targets/search', {
      params: { targetType: ruleDraft.targetType, keyword: queryStr.trim() }
    }) || []
  } finally {
    searchingTargets.value = false
  }
}

function onTargetSelected(targetId: number) {
  const found = targetOptions.value.find(item => item.targetId === targetId)
  if (found) {
    ruleDraft.targetName = found.targetName
  }
}

async function submitRule() {
  if (!ruleDraft.targetId || ruleDraft.targetId <= 0) {
    ElMessage.warning(t('请填写或选择有效的目标 ID', 'Please select or enter a valid target ID'))
    return
  }
  const payload = {
    ...ruleDraft,
    startTime: toIsoLocal(ruleDraft.startTime),
    endTime: toIsoLocal(ruleDraft.endTime)
  }
  const ok = await write(
    'edit',
    t('确认保存该个人规则并立即对在线玩家生效？', 'Save this personal rule and reconcile online sessions now?'),
    async () => {
      await api.post('/mobVac/v1/rules/save', payload)
      ruleDialogVisible.value = false
    },
    refreshAll
  )
  if (ok) {
    ruleDialogVisible.value = false
  }
}

function removeRule(row: UserRule) {
  if (!row.id) return
  void write(
    'remove',
    t(`确认删除 ${row.targetName || row.targetId} 的个人吸怪规则？`, `Delete personal rule for ${row.targetName || row.targetId}?`),
    async () => {
      await api.delete(`/mobVac/v1/rules/${row.id}`)
    },
    refreshAll
  )
}

function forceCloseOne(s: LiveSession) {
  void write(
    'publish',
    t(`确认强制关闭 频道${s.channelId} 地图 ${s.mapName}(${s.mapId}) 的吸怪？`, `Force close vac on CH${s.channelId} map ${s.mapId}?`),
    async () => {
      await api.post('/mobVac/v1/sessions/close', {
        worldId: s.worldId,
        channelId: s.channelId,
        mapId: s.mapId
      })
    },
    refreshAll
  )
}

function forceCloseAll() {
  void write(
    'publish',
    t('确认一键熔断关闭全服所有正在运行的吸怪地图？', 'Emergency stop all active mob vac sessions server-wide?'),
    async () => {
      const closed = await api.post<number>('/mobVac/v1/sessions/closeAll', {})
      ElMessage.success(t(`已关闭 ${closed} 张吸怪地图`, `Closed ${closed} active vac maps`))
    },
    refreshAll
  )
}

function formatRemaining(sec: number): string {
  if (sec < 0) return t('不限时', 'Unlimited')
  if (sec === 0) return t('已到期', 'Expired')
  const m = Math.floor(sec / 60)
  const s = sec % 60
  return m > 0 ? `${m}m ${s}s` : `${s}s`
}

onMounted(refreshAll)
</script>

<template>
  <section v-loading="loadingAll" class="page-panel world-ops mobvac-page">
    <!-- 顶部状态摘要 + 一键全服熔断 -->
    <div class="world-bar mobvac-header">
      <div>
        <strong>{{ t('聚灵磁珠（地图吸怪）一体化管理中心', 'Spirit Magnet Orb (Mob Vac) Unified Console') }}</strong>
        <span class="mobvac-sub">{{ t('道具ID: 2430099（不消耗 · 野外无精英/Boss图 · 同图互斥 · 离图自动解除）', 'Item 2430099 (Non-consumable · Wild non-boss/elite · Map mutex · Auto-release on leave)') }}</span>
      </div>
      <div class="mobvac-actions">
        <el-button :disabled="writing" @click="refreshAll">{{ t('全部刷新', 'Refresh all') }}</el-button>
        <el-button v-if="can('publish')" type="danger" :loading="writing" @click="forceCloseAll">
          {{ t('一键全服熔断关闭', 'Emergency Stop All') }}
        </el-button>
      </div>
    </div>

    <div class="mobvac-kpis">
      <div class="kpi-card">
        <div class="kpi-label">{{ t('总熔断开关', 'Master switch') }}</div>
        <div class="kpi-val">
          <el-tag :type="globalForm.globalEnabled ? 'success' : 'danger'">
            {{ globalForm.globalEnabled ? t('已开启', 'Enabled') : t('已熔断关闭', 'Disabled') }}
          </el-tag>
        </div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">{{ t('开放模式 / 单次时长', 'Access / Duration') }}</div>
        <div class="kpi-val">
          {{ globalForm.accessMode === 'ALL' ? t('全员开放', 'All players') : t('仅白名单', 'Whitelist only') }}
          ·
          {{ globalForm.globalDurationMinutes === 0 ? t('不限时', 'Unlimited') : `${globalForm.globalDurationMinutes}${t('分钟', 'm')}` }}
        </div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">{{ t('当前活跃吸怪地图', 'Live vac maps') }}</div>
        <div class="kpi-val">{{ summary.activeSessionCount }}</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">{{ t('个人规则 / 今日外挂检测', 'User rules / Today detects') }}</div>
        <div class="kpi-val">{{ summary.userRuleCount }} / {{ summary.todayDetectCount }}</div>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="mobvac-tabs">
      <!-- Tab 1: 全局配置 -->
      <el-tab-pane :label="t('全局配置', 'Global Config')" name="global">
        <el-alert
          type="info"
          :closable="false"
          show-icon
          class="mobvac-alert"
          :title="t('四层裁决优先级：L1 全局总开关（一票否决） > L2 个人黑名单 DENY（角色/账号任一命中即拒） > L3 个人白名单 ALLOW（角色优先于账号，可覆写时间窗与不限时/自定义时长） > L4 全员全局模式与时间窗。热保存立即重算所有在线地图。', 'Precedence: L1 Master Switch > L2 Personal DENY > L3 Personal ALLOW (Character > Account) > L4 Global Access & Window. Saving immediately reconciles live sessions.')"
        />

        <el-form label-width="190px" :disabled="!can('edit') || writing" class="mobvac-form">
          <el-divider content-position="left">{{ t('开放与期限控制', 'Access & Duration Policy') }}</el-divider>
          <el-row :gutter="16">
            <el-col :span="12">
              <el-form-item :label="t('系统总开关（熔断开关）', 'Master Switch')">
                <el-switch v-model="globalForm.globalEnabled" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item :label="t('开放模式', 'Access Mode')">
                <el-radio-group v-model="globalForm.accessMode">
                  <el-radio value="ALL">{{ t('全员开放（支持个人差异覆写/黑名单）', 'All Players') }}</el-radio>
                  <el-radio value="WHITELIST">{{ t('仅指定白名单人员', 'Whitelist Only') }}</el-radio>
                </el-radio-group>
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item :label="t('全员允许开始时间', 'Global Start Time')">
                <el-date-picker
                  v-model="globalForm.globalStartTime"
                  type="datetime"
                  value-format="YYYY-MM-DD HH:mm:ss"
                  clearable
                  :placeholder="t('留空 = 立即生效', 'Empty = immediately')"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item :label="t('全员允许截止时间', 'Global End Time')">
                <el-date-picker
                  v-model="globalForm.globalEndTime"
                  type="datetime"
                  value-format="YYYY-MM-DD HH:mm:ss"
                  clearable
                  :placeholder="t('留空 = 永不过期', 'Empty = never expires')"
                  style="width: 100%"
                />
              </el-form-item>
            </el-col>
            <el-col :span="24">
              <el-form-item :label="t('单次持续时长（分钟）', 'Single-Use Duration (min)')">
                <el-input-number v-model="globalForm.globalDurationMinutes" :min="0" :max="43200" />
                <span class="hint-text">{{ t('0 = 不限时（直到离图/死亡/挂机/手动关闭）', '0 = Unlimited (ends on leave/death/AFK/manual)') }}</span>
                <el-button-group style="margin-left: 12px">
                  <el-button size="small" @click="globalForm.globalDurationMinutes = 0">{{ t('不限时', 'Unlimited') }}</el-button>
                  <el-button size="small" @click="globalForm.globalDurationMinutes = 30">30m</el-button>
                  <el-button size="small" @click="globalForm.globalDurationMinutes = 60">60m</el-button>
                  <el-button size="small" @click="globalForm.globalDurationMinutes = 120">120m</el-button>
                </el-button-group>
              </el-form-item>
            </el-col>
          </el-row>

          <el-divider content-position="left">{{ t('聚怪行为与安全护栏', 'Gather Behavior & Safety Guards') }}</el-divider>
          <el-row :gutter="16">
            <el-col :span="8">
              <el-form-item :label="t('锚点前方偏移 (px)', 'Anchor Forward Offset')">
                <el-input-number v-model="globalForm.anchorOffsetX" :min="0" :max="200" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('聚怪活动半径 (px)', 'Gather Radius')">
                <el-input-number v-model="globalForm.gatherRadius" :min="20" :max="300" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('传送门安全禁区 (px)', 'Portal Safe Radius')">
                <el-input-number v-model="globalForm.portalSafeRadius" :min="0" :max="600" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('同角色防抖冷却 (秒)', 'Toggle Cooldown (s)')">
                <el-input-number v-model="globalForm.toggleCooldownSec" :min="0" :max="300" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('挂机自动解除 (分钟)', 'AFK Auto-Release (m)')">
                <el-input-number v-model="globalForm.afkTimeoutMinutes" :min="0" :max="1440" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('刷出精英/Boss 自动中止', 'Abort on Elite/Boss')">
                <el-switch v-model="globalForm.abortOnEliteOrBoss" />
              </el-form-item>
            </el-col>
            <el-col :span="24">
              <el-form-item :label="t('额外禁用地图 ID', 'Extra Forbidden Maps')">
                <el-input
                  v-model="globalForm.forbiddenMapIds"
                  :placeholder="t('英文逗号分隔，如 100000000,104000400（城镇/副本/39张野外Boss图已内置自动拦截）', 'Comma-separated map IDs')"
                />
              </el-form-item>
            </el-col>
          </el-row>

          <div class="form-footer">
            <el-button v-if="can('edit')" type="primary" :loading="writing" @click="saveGlobal(t('全局配置', 'Global Config'))">
              {{ t('保存全局配置并即时生效', 'Save Global Config & Apply') }}
            </el-button>
          </div>
        </el-form>
      </el-tab-pane>

      <!-- Tab 2: 个人名单与配置 -->
      <el-tab-pane :label="t('个人名单与配置', 'Personal Rules')" name="rules">
        <div class="toolbar">
          <el-input v-model="ruleFilter.keyword" clearable :placeholder="t('搜索名称 / ID / 备注', 'Search name / ID / remark')" style="width: 240px" />
          <el-select v-model="ruleFilter.targetType" clearable :placeholder="t('绑定维度', 'Target type')" style="width: 130px">
            <el-option value="CHARACTER" :label="t('角色', 'Character')" />
            <el-option value="ACCOUNT" :label="t('账号', 'Account')" />
          </el-select>
          <el-select v-model="ruleFilter.ruleMode" clearable :placeholder="t('规则类型', 'Rule mode')" style="width: 140px">
            <el-option value="ALLOW" :label="t('白名单特权', 'ALLOW')" />
            <el-option value="DENY" :label="t('黑名单禁令', 'DENY')" />
          </el-select>
          <el-button v-if="can('edit')" type="primary" @click="openCreateRule">{{ t('新增个人配置', 'Add Personal Rule') }}</el-button>
        </div>

        <el-table :data="filteredRules" border stripe size="small">
          <el-table-column :label="t('绑定维度', 'Scope')" width="95">
            <template #default="{ row }">
              <el-tag size="small" :type="row.targetType === 'CHARACTER' ? 'primary' : 'info'">
                {{ row.targetType === 'CHARACTER' ? t('角色', 'Char') : t('账号', 'Acct') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('目标名称 (ID)', 'Target (ID)')" min-width="150">
            <template #default="{ row }">{{ row.targetName || '-' }} ({{ row.targetId }})</template>
          </el-table-column>
          <el-table-column :label="t('规则类型', 'Mode')" width="110">
            <template #default="{ row }">
              <el-tag size="small" :type="row.ruleMode === 'ALLOW' ? 'success' : 'danger'">
                {{ row.ruleMode === 'ALLOW' ? t('白名单', 'ALLOW') : t('黑名单', 'DENY') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('状态', 'Status')" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.enabled ? 'success' : 'info'">
                {{ row.enabled ? t('启用', 'On') : t('停用', 'Off') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('有效时间窗', 'Time Window')" min-width="220">
            <template #default="{ row }">
              <span v-if="row.ruleMode === 'ALLOW' && row.windowMode === 'INHERIT'">{{ t('继承全局时间窗', 'Inherit global') }}</span>
              <span v-else>{{ row.startTime || t('不限起', 'Any') }} ~ {{ row.endTime || t('永不过期', 'Forever') }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="t('单次持续时长', 'Duration')" width="130">
            <template #default="{ row }">
              <span v-if="row.ruleMode === 'DENY'">—</span>
              <span v-else-if="row.durationMode === 'INHERIT'">{{ t('继承全局', 'Inherit') }}</span>
              <span v-else-if="row.durationMode === 'UNLIMITED' || row.durationMinutes === 0">{{ t('不限时', 'Unlimited') }}</span>
              <span v-else>{{ row.durationMinutes }} {{ t('分钟', 'min') }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="remark" :label="t('备注', 'Remark')" min-width="140" show-overflow-tooltip />
          <el-table-column :label="t('操作', 'Actions')" width="135" fixed="right">
            <template #default="{ row }">
              <el-button v-if="can('edit')" link type="primary" size="small" @click="openEditRule(row as UserRule)">{{ t('编辑', 'Edit') }}</el-button>
              <el-button v-if="can('remove')" link type="danger" size="small" @click="removeRule(row as UserRule)">{{ t('删除', 'Delete') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- Tab 3: 实时运行监控 -->
      <el-tab-pane :label="`${t('实时监控', 'Live Monitor')} (${sessions.length})`" name="sessions">
        <el-table :data="sessions" border stripe size="small">
          <el-table-column :label="t('频道', 'CH')" width="70">
            <template #default="{ row }">W{{ row.worldId }}-C{{ row.channelId }}</template>
          </el-table-column>
          <el-table-column :label="t('地图', 'Map')" min-width="170">
            <template #default="{ row }">{{ row.mapName }} ({{ row.mapId }})</template>
          </el-table-column>
          <el-table-column :label="t('开启者', 'Owner')" min-width="140">
            <template #default="{ row }">{{ row.ownerName }} (C:{{ row.ownerCharId }} / A:{{ row.ownerAccountId }})</template>
          </el-table-column>
          <el-table-column :label="t('锚点 (半径)', 'Anchor (R)')" width="150">
            <template #default="{ row }">({{ row.anchorX }}, {{ row.anchorY }}) / {{ row.gatherRadius }}px</template>
          </el-table-column>
          <el-table-column prop="policySource" :label="t('命中策略', 'Policy')" width="110" />
          <el-table-column prop="startedAt" :label="t('开启时间', 'Started')" width="155" />
          <el-table-column :label="t('剩余时间', 'Remaining')" width="105">
            <template #default="{ row }">
              <el-tag size="small" :type="row.remainingSeconds < 0 ? 'success' : 'warning'">
                {{ formatRemaining(row.remainingSeconds) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="lastActivityAt" :label="t('最后活跃', 'Last Active')" width="155" />
          <el-table-column :label="t('操作', 'Action')" width="90" fixed="right">
            <template #default="{ row }">
              <el-button v-if="can('publish')" link type="danger" size="small" @click="forceCloseOne(row as LiveSession)">{{ t('强关', 'Stop') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- Tab 4: 反第三方吸怪检测与封禁 -->
      <el-tab-pane :label="t('反外挂检测与封禁', 'Anti-Cheat & Bans')" name="anticheat">
        <el-form label-width="195px" :disabled="!can('edit') || writing" class="mobvac-form">
          <el-row :gutter="16">
            <el-col :span="8">
              <el-form-item :label="t('启用反第三方吸怪检测', 'Enable Anti-Cheat')">
                <el-switch v-model="globalForm.anticheatEnabled" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('达阈值处置动作', 'Threshold Action')">
                <el-select v-model="globalForm.anticheatAction" style="width: 100%">
                  <el-option value="LOG_ONLY" :label="t('仅记录+GM告警 (LOG_ONLY)', 'Log & GM Alert')" />
                  <el-option value="KICK" :label="t('达阈值强制断线 (KICK)', 'Kick on Threshold')" />
                  <el-option value="BAN" :label="t('达阈值自动封禁 (BAN)', 'Auto-Ban on Threshold')" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('非法拉怪坐标立即拉回', 'Rollback Illegal Move')">
                <el-switch v-model="globalForm.rollbackIllegalMove" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('单步最大位移阈值 (px)', 'Max Step Distance')">
                <el-input-number v-model="globalForm.maxStepDistancePx" :min="150" :max="2000" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('非飞行怪向上跃迁阈值 (px)', 'Max Upward Jump')">
                <el-input-number v-model="globalForm.maxUpwardJumpPx" :min="100" :max="1200" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('5秒多怪汇聚阈值 (只)', 'Cluster Mob Threshold')">
                <el-input-number v-model="globalForm.clusterMobThreshold" :min="3" :max="30" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('隔空攻击距离容差 (px)', 'Range Tolerance')">
                <el-input-number v-model="globalForm.rangeTolerancePx" :min="350" :max="3000" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('积分滑动窗口 (秒)', 'Score Window (s)')">
                <el-input-number v-model="globalForm.scoreWindowSec" :min="15" :max="3600" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('触发处置积分阈值', 'Score Threshold')">
                <el-input-number v-model="globalForm.scoreThreshold" :min="1" :max="100" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('GM 角色豁免检测', 'GM Exempt')">
                <el-switch v-model="globalForm.gmExempt" />
              </el-form-item>
            </el-col>
          </el-row>
          <div class="form-footer">
            <el-button v-if="can('edit')" type="primary" :loading="writing" @click="saveGlobal(t('反外挂配置', 'Anti-Cheat Config'))">
              {{ t('保存反外挂配置', 'Save Anti-Cheat Config') }}
            </el-button>
          </div>
        </el-form>

        <el-divider content-position="left">{{ t('违规检测与封禁证据流水', 'Detection & Ban Evidence Log') }}</el-divider>
        <div class="toolbar">
          <el-select v-model="detectQuery.detectType" clearable :placeholder="t('检测类型', 'Detect type')" style="width: 190px">
            <el-option value="MOB_TELEPORT_VAC" :label="t('MoveLife瞬移拉怪', 'MOB_TELEPORT_VAC')" />
            <el-option value="MOB_CLUSTER_VAC" :label="t('多怪高速汇聚', 'MOB_CLUSTER_VAC')" />
            <el-option value="MOB_RANGE_VAC" :label="t('隔空假吸怪打怪', 'MOB_RANGE_VAC')" />
            <el-option value="UNAUTHORIZED_VAC_SPAM" :label="t('无权高频重放', 'UNAUTHORIZED_VAC_SPAM')" />
          </el-select>
          <el-select v-model="detectQuery.actionTaken" clearable :placeholder="t('处置动作', 'Action')" style="width: 130px">
            <el-option value="LOG" label="LOG" />
            <el-option value="ROLLBACK" label="ROLLBACK" />
            <el-option value="KICK" label="KICK" />
            <el-option value="BAN" label="BAN" />
          </el-select>
          <el-input v-model="detectQuery.keyword" clearable :placeholder="t('角色名', 'Character')" style="width: 160px" />
          <el-input-number v-model="detectQuery.mapId" :controls="false" :placeholder="t('地图ID', 'Map ID')" style="width: 130px" />
          <el-button type="primary" @click="detectQuery.page = 1; loadDetectLogs()">{{ t('查询', 'Search') }}</el-button>
        </div>

        <el-table v-loading="detectLoading" :data="detectPage.records" border stripe size="small">
          <el-table-column prop="createdAt" :label="t('时间', 'Time')" width="155" />
          <el-table-column prop="detectType" :label="t('检测类型', 'Type')" width="175" />
          <el-table-column :label="t('角色 (ID)', 'Character')" min-width="140">
            <template #default="{ row }">{{ row.characterName }} ({{ row.characterId }})</template>
          </el-table-column>
          <el-table-column prop="mapId" :label="t('地图', 'Map')" width="100" />
          <el-table-column :label="t('坐标轨迹 / 距离', 'Coords / Dist')" min-width="210">
            <template #default="{ row }">
              ({{ row.fromX }},{{ row.fromY }}) → ({{ row.toX }},{{ row.toY }}) · {{ row.distancePx }}px
            </template>
          </el-table-column>
          <el-table-column :label="t('积分', 'Score')" width="90">
            <template #default="{ row }">+{{ row.scoreDelta }} / {{ row.scoreTotal }}</template>
          </el-table-column>
          <el-table-column :label="t('处置', 'Action')" width="100">
            <template #default="{ row }">
              <el-tag size="small" :type="row.actionTaken === 'BAN' ? 'danger' : row.actionTaken === 'KICK' ? 'warning' : 'info'">
                {{ row.actionTaken }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="evidenceJson" :label="t('证据快照', 'Evidence')" min-width="200" show-overflow-tooltip />
        </el-table>
        <div class="pager">
          <el-pagination
            v-model:current-page="detectQuery.page"
            v-model:page-size="detectQuery.pageSize"
            layout="total, prev, pager, next"
            :total="detectPage.total"
            @current-change="loadDetectLogs"
          />
        </div>
      </el-tab-pane>

      <!-- Tab 5: 审计日志 -->
      <el-tab-pane :label="t('操作审计日志', 'Audit Log')" name="audit">
        <div class="toolbar">
          <el-input v-model="auditQuery.eventType" clearable :placeholder="t('事件类型，如 OPEN_OK', 'Event type')" style="width: 190px" />
          <el-select v-model="auditQuery.result" clearable :placeholder="t('结果', 'Result')" style="width: 110px">
            <el-option value="OK" label="OK" />
            <el-option value="DENY" label="DENY" />
          </el-select>
          <el-input v-model="auditQuery.keyword" clearable :placeholder="t('角色/操作人/原因', 'Actor / reason')" style="width: 200px" />
          <el-input-number v-model="auditQuery.mapId" :controls="false" :placeholder="t('地图ID', 'Map ID')" style="width: 130px" />
          <el-button type="primary" @click="auditQuery.page = 1; loadAuditLogs()">{{ t('查询', 'Search') }}</el-button>
        </div>

        <el-table v-loading="auditLoading" :data="auditPage.records" border stripe size="small">
          <el-table-column prop="createdAt" :label="t('时间', 'Time')" width="155" />
          <el-table-column prop="eventType" :label="t('事件类型', 'Event')" width="195" />
          <el-table-column prop="actorType" :label="t('主体', 'Actor')" width="80" />
          <el-table-column prop="characterName" :label="t('角色 / 管理员', 'Name')" width="130" />
          <el-table-column :label="t('频道/地图', 'CH / Map')" width="130">
            <template #default="{ row }">{{ row.mapId > 0 ? `C${row.channelId} / ${row.mapId}` : '—' }}</template>
          </el-table-column>
          <el-table-column prop="policySource" :label="t('策略来源', 'Policy')" width="105" />
          <el-table-column :label="t('结果', 'Result')" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.result === 'OK' ? 'success' : 'warning'">{{ row.result }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="reason" :label="t('说明', 'Reason')" min-width="220" show-overflow-tooltip />
        </el-table>
        <div class="pager">
          <el-pagination
            v-model:current-page="auditQuery.page"
            v-model:page-size="auditQuery.pageSize"
            layout="total, prev, pager, next"
            :total="auditPage.total"
            @current-change="loadAuditLogs"
          />
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 个人名单新增/编辑弹窗 -->
    <el-dialog
      v-model="ruleDialogVisible"
      :title="ruleDraft.id ? t('编辑个人吸怪规则', 'Edit Personal Rule') : t('新增个人吸怪规则', 'Add Personal Rule')"
      width="560px"
      destroy-on-close
    >
      <el-form label-width="135px">
        <el-form-item :label="t('绑定维度', 'Target Scope')">
          <el-radio-group v-model="ruleDraft.targetType" :disabled="Boolean(ruleDraft.id)">
            <el-radio value="CHARACTER">{{ t('按角色（优先级高）', 'Character') }}</el-radio>
            <el-radio value="ACCOUNT">{{ t('按账号（同账号全角色）', 'Account') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="t('检索并选择目标', 'Search Target')">
          <el-select
            v-model="ruleDraft.targetId"
            filterable
            remote
            :remote-method="searchTarget"
            :loading="searchingTargets"
            :disabled="Boolean(ruleDraft.id)"
            :placeholder="t('输入角色名/账号名或 ID 搜索', 'Search by name or ID')"
            style="width: 100%"
            @change="onTargetSelected"
          >
            <el-option
              v-for="opt in targetOptions"
              :key="opt.targetId"
              :label="`${opt.targetName} (ID: ${opt.targetId}${opt.targetType === 'CHARACTER' ? ', 账号:' + opt.accountName : ''})`"
              :value="opt.targetId"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('手动目标 ID / 名称', 'Manual ID / Name')">
          <div style="display: flex; gap: 8px; width: 100%">
            <el-input-number v-model="ruleDraft.targetId" :min="0" :disabled="Boolean(ruleDraft.id)" style="width: 160px" />
            <el-input v-model="ruleDraft.targetName" :placeholder="t('显示名称快照', 'Display name')" />
          </div>
        </el-form-item>
        <el-form-item :label="t('规则类型', 'Rule Mode')">
          <el-radio-group v-model="ruleDraft.ruleMode">
            <el-radio value="ALLOW">{{ t('白名单特权（ALLOW）', 'ALLOW (Whitelist)') }}</el-radio>
            <el-radio value="DENY">{{ t('黑名单禁令（DENY，高于全局）', 'DENY (Blacklist)') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="t('启用该规则', 'Enabled')">
          <el-switch v-model="ruleDraft.enabled" />
        </el-form-item>
        <el-form-item v-if="ruleDraft.ruleMode === 'ALLOW'" :label="t('有效时间窗', 'Time Window')">
          <el-radio-group v-model="ruleDraft.windowMode">
            <el-radio value="INHERIT">{{ t('继承全局时间窗', 'Inherit Global') }}</el-radio>
            <el-radio value="CUSTOM">{{ t('个人独立时间窗（可留空永不过期）', 'Custom Window') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <template v-if="ruleDraft.ruleMode === 'DENY' || ruleDraft.windowMode === 'CUSTOM'">
          <el-form-item :label="t('生效开始时间', 'Start Time')">
            <el-date-picker v-model="ruleDraft.startTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" clearable style="width: 100%" />
          </el-form-item>
          <el-form-item :label="t('生效截止时间', 'End Time')">
            <el-date-picker v-model="ruleDraft.endTime" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" clearable style="width: 100%" />
          </el-form-item>
        </template>
        <el-form-item v-if="ruleDraft.ruleMode === 'ALLOW'" :label="t('单次持续时长', 'Single Duration')">
          <el-radio-group v-model="ruleDraft.durationMode">
            <el-radio value="INHERIT">{{ t('继承全局', 'Inherit') }}</el-radio>
            <el-radio value="UNLIMITED">{{ t('不限时 (0)', 'Unlimited') }}</el-radio>
            <el-radio value="CUSTOM">{{ t('自定义分钟', 'Custom') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="ruleDraft.ruleMode === 'ALLOW' && ruleDraft.durationMode === 'CUSTOM'" :label="t('自定义分钟数', 'Minutes')">
          <el-input-number v-model="ruleDraft.durationMinutes" :min="0" :max="43200" />
        </el-form-item>
        <el-form-item :label="t('备注说明', 'Remark')">
          <el-input v-model="ruleDraft.remark" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="ruleDialogVisible = false">{{ t('取消', 'Cancel') }}</el-button>
        <el-button type="primary" :loading="writing" @click="submitRule">{{ t('保存并立即生效', 'Save & Apply') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.mobvac-page { display: flex; flex-direction: column; gap: 12px; }
.mobvac-header { justify-content: space-between; align-items: center; }
.mobvac-sub { display: block; font-size: 12px; color: var(--el-text-color-secondary); margin-top: 2px; }
.mobvac-actions { display: flex; gap: 8px; }
.mobvac-kpis { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; }
.kpi-card { padding: 12px 14px; border: 1px solid var(--el-border-color-lighter); border-radius: 6px; background: var(--el-bg-color-page); }
.kpi-label { font-size: 12px; color: var(--el-text-color-secondary); margin-bottom: 6px; }
.kpi-val { font-size: 16px; font-weight: 600; }
.mobvac-alert { margin-bottom: 12px; }
.mobvac-form { max-width: 1120px; }
.hint-text { margin-left: 10px; font-size: 12px; color: var(--el-text-color-secondary); }
.form-footer { margin-top: 12px; display: flex; justify-content: flex-end; }
.toolbar { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 10px; align-items: center; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
</style>
