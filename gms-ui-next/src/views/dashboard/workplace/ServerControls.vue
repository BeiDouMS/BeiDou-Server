<script setup lang="ts">
import { computed, onBeforeUnmount, onDeactivated, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useNativeAction } from '@maple/utils/operation'
import request from '@maple/utils/request'

type Action = 'start' | 'stop' | 'schedule' | 'cancel'
type Countdown = {
  state: 'SCHEDULED' | 'CANCELLED' | 'COMPLETED' | 'FAILED'
  deadline: number
  remainingSeconds: number
  noticeFailed: boolean
  auditFailed: boolean
}
type Status = {
  state: 'RUNNING' | 'STOPPED' | 'PARTIAL' | 'UNAVAILABLE'
  revision: string
  active: number
  total: number
  countdown?: Countdown | null
  noticeFailed?: boolean
}
const { t } = useI18n({ useScope: 'local', messages: {
  'zh-CN': {
    manage: '游戏服启停', inspect: '查看监听状态', title: '游戏登录与频道监听',
    scope: '控制本进程所有大区的登录和频道端口。管理网站、游戏世界及定时任务持续运行。已建立的连接不会被主动断开。',
    warning: '停止后无法新登录、重连或切换频道，正在换线的玩家可能掉线。请提前通知玩家。',
    RUNNING: '全部监听中', STOPPED: '监听已停止', PARTIAL: '仅部分端口监听中', UNAVAILABLE: '游戏世界或频道未就绪',
    count: '监听端口 {active} / {total}', start: '启动游戏服', stop: '停止游戏服',
    confirmStart: '确认恢复所有游戏监听，允许玩家登录、重连和换线？',
    confirmStop: '确认立即停止所有游戏监听？此操作没有倒计时。',
    schedule: '预约暂停', unschedule: '撤销预约', minutes: '倒计时（1 至 60 分钟）',
    confirmSchedule: '确认后立即通知在线玩家，到期自动暂停接入。预约仅在当前进程有效，重启后需重新预约。',
    confirmCancel: '撤销暂停计划并通知在线玩家？', scheduleNow: '确认预约', cancelNow: '确认撤销',
    SCHEDULED: '距暂停接入约 {seconds} 秒。关闭窗口不会取消预约。', CANCELLED: '已撤销暂停预约。',
    FAILED: '预约暂停未能完成，请核对当前监听状态。', COMPLETED: '已按预约暂停接入。',
    noticeFailed: '部分玩家可能未收到通知，请另行公告。', auditFailed: '执行结果未能写回审计记录，请联系运维核查。',
    acknowledge: '我已确认可以暂停玩家登录和换线',
    startNow: '确认启动', stopNow: '确认停止', cancel: '取消', close: '关闭', check: '刷新状态',
    loading: '正在核对端口…', applying: '正在切换监听…', readError: '未能获取监听状态，请重新查询。',
    uncertain: '操作未获确认。请先刷新状态，核实结果后再操作。',
    started: '所有游戏监听已启动。', stopped: '所有游戏监听已停止。', readonly: '当前角色仅可查看监听状态。'
  },
  'en-US': {
    manage: 'Start / stop game', inspect: 'Listener status', title: 'Game login and channel listeners',
    scope: 'Controls the login and channel ports for all worlds in this process. The admin site, worlds and scheduled tasks stay online. Existing connections stay open.',
    warning: 'While stopped, players cannot log in, reconnect or switch channels. Transfers in progress may disconnect. Notify players first.',
    RUNNING: 'All listening', STOPPED: 'Listeners stopped', PARTIAL: 'Partially listening', UNAVAILABLE: 'Worlds or channels not ready',
    count: 'Listening ports {active} / {total}', start: 'Start game', stop: 'Stop game',
    confirmStart: 'Resume all listeners so players can log in, reconnect and change channels?',
    confirmStop: 'Stop all listeners immediately? There is no countdown.',
    schedule: 'Schedule pause', unschedule: 'Cancel pause', minutes: 'Delay (1 to 60 minutes)',
    confirmSchedule: 'Notify online players now and pause connections at the deadline? A server restart clears this schedule.',
    confirmCancel: 'Cancel the scheduled pause and notify online players?', scheduleNow: 'Confirm schedule', cancelNow: 'Confirm cancellation',
    SCHEDULED: 'About {seconds} seconds until the pause. Closing this window keeps the schedule active.', CANCELLED: 'Scheduled pause cancelled.',
    FAILED: 'Scheduled pause failed. Check the listener status.', COMPLETED: 'Connections paused as scheduled.',
    noticeFailed: 'Some players may have missed the notice. Send a separate announcement.', auditFailed: 'Could not save the audit result. Contact operations.',
    acknowledge: 'I have confirmed that logins and channel transfers may be paused',
    startNow: 'Confirm start', stopNow: 'Confirm stop', cancel: 'Cancel', close: 'Close', check: 'Refresh status',
    loading: 'Checking ports…', applying: 'Changing listeners…', readError: 'Listener status unavailable. Refresh to retry.',
    uncertain: 'Operation not confirmed. Refresh to check the result before trying again.',
    started: 'All game listeners started.', stopped: 'All game listeners stopped.', readonly: 'Your role can only view listener status.'
  }
} })

const endpoint = '/server/v1/listeners'
const allowed = useNativeAction('workplace')
const canManage = computed(() => allowed('start', '*:*:*') || allowed('stop', '*:*:*'))
const visible = ref(false)
const snapshot = ref<Status>()
const pending = ref<Action>()
const prompts = { start: 'confirmStart', stop: 'confirmStop', schedule: 'confirmSchedule', cancel: 'confirmCancel' }
const labels = { start: 'startNow', stop: 'stopNow', schedule: 'scheduleNow', cancel: 'cancelNow' }
const minutes = ref(5)
const remaining = ref(0)
const acknowledged = ref(false)
const pausing = computed(() => pending.value === 'stop' || pending.value === 'schedule')
const confirmed = computed(() => (!pausing.value || acknowledged.value) &&
  (pending.value !== 'schedule' || (Number.isInteger(minutes.value) && minutes.value >= 1 && minutes.value <= 60)))
const reading = ref(false)
const writing = ref(false)
const notice = ref<'' | 'readError' | 'uncertain' | 'started' | 'stopped'>('')
let epoch = 0
let tick: number | undefined

function valid(value: Status) {
  if (!value || typeof value.revision !== 'string' || !value.revision.trim() || !Number.isInteger(value.total)
    || !Number.isInteger(value.active) || value.active < 0 || value.active > value.total) return false
  const timer = value.countdown
  if (timer != null && (!['SCHEDULED', 'CANCELLED', 'COMPLETED', 'FAILED'].includes(timer.state)
    || !Number.isSafeInteger(timer.remainingSeconds) || timer.remainingSeconds < 0 || timer.remainingSeconds > 3600)) return false
  if (value.state === 'UNAVAILABLE') return true
  return value.total >= 2 && value.state === (value.active === value.total ? 'RUNNING' : value.active ? 'PARTIAL' : 'STOPPED')
}

function can(action: Action) {
  const state = snapshot.value?.state
  if (!state || !allowed(action === 'start' ? 'start' : 'stop', '*:*:*')) return false
  if (snapshot.value?.countdown?.state === 'SCHEDULED') return action === 'cancel'
  if (state === 'UNAVAILABLE' || action === 'cancel') return false
  if (action === 'schedule') return state === 'RUNNING'
  return state !== (action === 'start' ? 'RUNNING' : 'STOPPED')
}

function stopTick() {
  window.clearInterval(tick)
  tick = undefined
}

function show(data: Status) {
  stopTick()
  snapshot.value = data
  if (data.countdown?.state !== 'SCHEDULED') return
  remaining.value = data.countdown.remainingSeconds
  const until = Date.now() + remaining.value * 1000
  tick = window.setInterval(() => {
    remaining.value = Math.max(0, Math.ceil((until - Date.now()) / 1000))
    // The browser never triggers a pause. Re-read the server's decision at expiry.
    if (!remaining.value && visible.value && !reading.value && !writing.value) void refresh()
  }, 1000)
}

async function refresh() {
  if (reading.value || writing.value) return
  stopTick()
  const id = ++epoch
  visible.value = true
  reading.value = true
  snapshot.value = pending.value = undefined
  notice.value = ''
  try {
    const data = await request.get<Status>(endpoint)
    if (!valid(data)) throw new Error()
    if (id === epoch) show(data)
  } catch {
    if (id === epoch) notice.value = 'readError'
  } finally {
    if (id === epoch) reading.value = false
  }
}

async function apply() {
  const action = pending.value
  const before = snapshot.value
  if (!action || !before || !can(action) || writing.value || reading.value || !visible.value) return
  if (!confirmed.value) return
  stopTick()
  const id = ++epoch
  writing.value = true
  notice.value = ''
  try {
    const data = await request.post<Status>(endpoint + '/' + action, {
      revision: before.revision, ...(action === 'schedule' ? { minutes: minutes.value } : {})
    })
    if (!valid(data) || data.revision === before.revision) throw new Error()
    if (action === 'schedule' && (data.state !== 'RUNNING' || data.countdown?.state !== 'SCHEDULED')) throw new Error()
    if (action === 'cancel' && data.countdown?.state !== 'CANCELLED') throw new Error()
    if (action === 'start' && data.state !== 'RUNNING' || action === 'stop' && data.state !== 'STOPPED') throw new Error()
    if (id !== epoch) return
    show(data)
    notice.value = action === 'start' ? 'started' : action === 'stop' ? 'stopped' : ''
  } catch {
    if (id !== epoch) return
    snapshot.value = undefined
    notice.value = 'uncertain'
  } finally {
    if (id === epoch) pending.value = undefined
    writing.value = false
  }
}

function dismiss() {
  stopTick()
  ++epoch
  visible.value = reading.value = false
  snapshot.value = pending.value = undefined
}
onDeactivated(dismiss)
onBeforeUnmount(dismiss)
</script>

<template>
  <el-button plain type="primary" data-testid="game-listeners" :disabled="writing" @click="refresh">
    {{ t(canManage ? 'manage' : 'inspect') }}
  </el-button>
  <el-dialog v-model="visible" :title="t('title')" width="min(510px, 94vw)" append-to-body destroy-on-close
    :close-on-click-modal="false" :close-on-press-escape="!writing" :show-close="!writing" @close="dismiss">
    <div class="listener-control" data-testid="listener-control">
      <p>{{ t('scope') }}</p>
      <p class="warning">{{ t('warning') }}</p>
      <div v-if="snapshot" class="summary">
        <strong>{{ t(snapshot.state) }}</strong>
        <span>{{ t('count', { active: snapshot.active, total: snapshot.total }) }}</span>
      </div>
      <p v-if="snapshot?.countdown" :class="{ warning: snapshot.countdown.state === 'FAILED' }">
        {{ t(snapshot.countdown.state, { seconds: remaining }) }}
      </p>
      <p v-if="snapshot?.noticeFailed || snapshot?.countdown?.noticeFailed" class="warning">{{ t('noticeFailed') }}</p>
      <p v-if="snapshot?.countdown?.auditFailed" class="warning">{{ t('auditFailed') }}</p>
      <p v-if="reading || writing" role="status">{{ t(reading ? 'loading' : 'applying') }}</p>
      <p v-else-if="pending" role="alert">{{ t(prompts[pending]) }}</p>
      <p v-else-if="notice" role="status">{{ t(notice) }}</p>
      <p v-else-if="!canManage">{{ t('readonly') }}</p>
      <label v-if="pending === 'schedule'" class="delay">
        {{ t('minutes') }}
        <el-input-number v-model="minutes" :disabled="writing" :min="1" :max="60" :precision="0"
          :aria-label="t('minutes')" controls-position="right" @change="acknowledged = false" />
      </label>
      <label v-if="pausing" class="acknowledge">
        <input v-model="acknowledged" type="checkbox" :disabled="writing" />
        {{ t('acknowledge') }}
      </label>
    </div>
    <template #footer>
      <div class="listener-buttons">
        <template v-if="pending">
          <el-button :disabled="writing" @click="pending = undefined">{{ t('cancel') }}</el-button>
          <el-button :type="pausing ? 'danger' : 'primary'" :loading="writing"
            :disabled="!can(pending) || !confirmed" @click="apply">
            {{ t(labels[pending]) }}
          </el-button>
        </template>
        <template v-else>
          <el-button @click="dismiss">{{ t('close') }}</el-button>
          <el-button :loading="reading" @click="refresh">{{ t('check') }}</el-button>
          <el-button v-if="can('start')" type="primary" @click="pending = 'start'">{{ t('start') }}</el-button>
          <el-button v-if="can('schedule')" type="primary" plain @click="minutes = 5; acknowledged = false; pending = 'schedule'">{{ t('schedule') }}</el-button>
          <el-button v-if="can('cancel')" type="primary" @click="pending = 'cancel'">{{ t('unschedule') }}</el-button>
          <el-button v-if="can('stop')" type="danger" plain @click="acknowledged = false; pending = 'stop'">{{ t('stop') }}</el-button>
        </template>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.listener-control { display: grid; gap: 12px; line-height: 1.6; }
.listener-control p { margin: 0; }
.summary, .listener-buttons { display: flex; flex-wrap: wrap; gap: 8px; }
.summary { justify-content: space-between; padding: 8px 12px; background: var(--el-fill-color-light); }
.warning { color: var(--el-color-danger-dark-2); }
.delay { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.acknowledge { display: flex; align-items: flex-start; gap: 6px; font-weight: 500; cursor: pointer; }
.acknowledge input { margin: 4px 0 0; accent-color: var(--el-color-danger); }
.listener-buttons { justify-content: flex-end; }
.listener-buttons .el-button { margin-left: 0; }
</style>
