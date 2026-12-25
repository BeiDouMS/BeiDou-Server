<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { useNativeAction } from '@maple/utils/operation'
import { useUserStore } from '@maple/store/modules/user'
import { maintain, maintenanceInfo, type Account, type AccountAction, type AccountProfile, type MaintenanceInfo } from './api'
import messages from './messages'

const props = defineProps<{ account: Account, action: AccountAction }>()
const emit = defineEmits<{ closed: [], changed: [] }>()
const { t } = useI18n({ useScope: 'local', messages })
const allowed = useNativeAction('accounts')
const user = useUserStore()
const visible = ref(true)
const loading = ref(true)
const saving = ref(false)
const review = ref(false)
const issue = ref('')
const readError = ref(false)
const uncertain = ref(false)
const info = ref<MaintenanceInfo>()
const draft = reactive({ nick: '', gender: 10, mute: false, language: 3, slots: 3, email: '', birthday: '',
  newPwd: '', repeat: '', pin: '', pic: '', reason: '', confirmation: '' })
const sensitive = computed(() => info.value?.sensitive && user.root)
const authorized = computed(() => props.account.id !== user.id && !props.account.webadmin
  && allowed(props.action, 'game:account:' + props.action))
const block = computed(() => {
  const row = info.value
  if (!authorized.value) return 'protected'
  if (!row) return ''
  if (row.online || (props.action === 'reset' ? !row.canReset : row.loggedin !== 0)) {
    return props.action === 'reset' ? 'resetBlocked' : 'liveBlocked'
  }
  if ((props.action === 'ban' && row.banned) || (props.action === 'unban' && !row.banned)) return 'stale'
  if (props.action === 'remove' && (!row.unused || row.banned)) return 'assetBlocked'
  return ''
})
const controller = new AbortController()
const { signal } = controller

async function load() {
  if (!authorized.value || signal.aborted) return
  loading.value = true
  readError.value = false
  try {
    const row = await maintenanceInfo(props.account, signal)
    if (signal.aborted) return
    info.value = row
    Object.assign(draft, { nick: row.nick ?? '', gender: row.gender, mute: row.mute === 1, language: row.language,
      slots: row.characterslots, birthday: row.birthday ?? '', email: row.email ?? '' })
  } catch {
    if (!signal.aborted) readError.value = true
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

function fields(): AccountProfile {
  const row = info.value!
  const data: AccountProfile = {
    nick: draft.nick || null, gender: draft.gender, mute: draft.mute ? 1 : 0,
    language: draft.language, characterslots: draft.slots
  }
  if (sensitive.value) {
    if (draft.birthday !== (row.birthday ?? '')) data.birthday = draft.birthday
    if (draft.email !== (row.email ?? '')) data.email = draft.email
    if (draft.newPwd) data.newPwd = draft.newPwd
    if (draft.pin) data.pin = draft.pin
    if (draft.pic) data.pic = draft.pic
  }
  return data
}

const changes = computed(() => {
  if (!info.value || props.action !== 'edit') return []
  const row = info.value
  return (Object.keys(fields()) as (keyof AccountProfile)[]).filter(key => {
    if (key === 'nick') return draft.nick !== (row.nick ?? '')
    return fields()[key] !== row[key]
  })
})

function invalid(row: MaintenanceInfo) {
  if (props.action === 'ban' && !draft.reason.trim()) return 'reasonRequired'
  if (props.action === 'remove' && draft.confirmation !== row.name) return 'nameRequired'
  if (props.action !== 'edit') return ''
  if (!Number.isInteger(draft.slots) || draft.slots < row.minimumSlots || draft.slots > 127) return 'slotsRule'
  if (sensitive.value) {
    if (draft.newPwd && !/^[!-~]{6,72}$/.test(draft.newPwd)) return 'secretRule'
    if (draft.newPwd !== draft.repeat) return 'confirmRule'
    if (draft.pin && !/^\d{4}$/.test(draft.pin)) return 'pinRule'
    if (draft.pic && !/^\d{6}$/.test(draft.pic)) return 'picRule'
    if (draft.email !== (row.email ?? '') && draft.email && !/^[^\s@]+@[^\s@]+$/.test(draft.email)) return 'emailRule'
    if (!draft.birthday && row.birthday) return 'birthdayRule'
  }
  return changes.value.length ? '' : 'noChanges'
}

function clearSecrets() {
  draft.newPwd = draft.repeat = draft.pin = draft.pic = ''
}

async function submit() {
  const row = info.value
  if (!row || loading.value || saving.value || uncertain.value || block.value || signal.aborted || !visible.value) return
  issue.value = invalid(row)
  if (issue.value) { review.value = false; return }
  if (!review.value) { review.value = true; return }
  saving.value = true
  try {
    await maintain(props.action, row, {
      reason: props.action === 'ban' ? draft.reason.trim() : undefined,
      confirmation: props.action === 'remove' ? draft.confirmation : undefined,
      profile: props.action === 'edit' ? fields() : undefined
    })
    if (signal.aborted) return
    visible.value = false
    ElMessage.success(t('completed.' + props.action))
    emit('changed')
  } catch {
    // 通信失败或版本冲突时废弃此次确认，必须从最新列表重新核对目标。
    if (signal.aborted) return
    uncertain.value = true
    emit('changed')
  } finally {
    clearSecrets()
    saving.value = false
  }
}

onMounted(load)
onBeforeUnmount(() => { controller.abort(); clearSecrets() })
</script>

<template>
  <el-dialog v-model="visible" :title="t('action.' + action)" width="min(94vw, 494px)" append-to-body
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving" @closed="emit('closed')">
    <section class="account-operation" data-testid="maintenance">
      <header><strong>{{ account.name }}</strong><span>#{{ account.id }}</span></header>
      <el-alert v-if="uncertain" type="error" :closable="false" :title="t('checkResult')" />
      <el-alert v-else-if="block" type="warning" :closable="false" :title="t(block)" />
      <el-alert v-else-if="readError" type="error" :closable="false" :title="t('readFailed')">
        <el-button link type="primary" @click="load">{{ t('retry') }}</el-button>
      </el-alert>
      <el-skeleton v-else-if="loading" :rows="2" animated />
      <template v-else-if="info">
        <p>{{ t('warning.' + action) }}</p>
        <template v-if="review">
          <p v-if="action === 'edit'">{{ t('changedFields') }} · {{ changes.map(key => t(key)).join(' / ') }}</p>
          <p v-if="action === 'ban'">{{ t('reason') }} · {{ draft.reason }}</p>
          <el-alert type="warning" :closable="false" :title="t('review', { name: account.name, id: account.id })" />
        </template>
        <el-form v-else-if="action === 'edit'" class="edit" label-position="top" @submit.prevent>
          <el-form-item :label="t('nick')">
            <el-input v-model.trim="draft.nick" :maxlength="20" data-testid="edit-nick" />
          </el-form-item>
          <el-form-item :label="t('characterslots')">
            <el-input-number v-model="draft.slots" :min="info.minimumSlots" :max="127" :precision="0" />
          </el-form-item>
          <el-form-item :label="t('gender')">
            <el-select v-model="draft.gender">
              <el-option :value="0" :label="t('male')" />
              <el-option :value="1" :label="t('female')" />
              <el-option :value="10" :label="t('unset')" />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('language')">
            <el-select v-model="draft.language">
              <el-option :value="3" :label="t('chinese')" />
              <el-option :value="2" :label="t('english')" />
            </el-select>
          </el-form-item>
          <el-form-item class="full"><el-checkbox v-model="draft.mute">{{ t('mute') }}</el-checkbox></el-form-item>
          <template v-if="sensitive">
            <el-form-item :label="t('birthday')">
              <el-date-picker v-model="draft.birthday" type="date" value-format="YYYY-MM-DD" :clearable="false"
                :disabled-date="(date: Date) => date.getFullYear() < 1900 || date.getTime() > Date.now()" />
            </el-form-item>
            <el-form-item :label="t('email')">
              <el-input v-model.trim="draft.email" :maxlength="45" autocomplete="off" />
            </el-form-item>
            <p class="full">{{ t('credentials') }}</p>
            <el-form-item v-for="key in (['newPwd', 'repeat', 'pin', 'pic'] as const)" :key="key" :label="t(key)">
              <el-input v-model="draft[key]" type="password" autocomplete="new-password" :data-testid="'edit-' + key"
                :maxlength="key === 'pin' ? 4 : key === 'pic' ? 6 : 72" />
            </el-form-item>
          </template>
        </el-form>
        <label v-else-if="action === 'ban'">{{ t('reason') }}
          <el-input v-model="draft.reason" type="textarea" :rows="3" :maxlength="160" show-word-limit data-testid="ban-reason" />
        </label>
        <label v-else-if="action === 'remove'">{{ t('confirmName') }}
          <el-input v-model="draft.confirmation" autocomplete="off" data-testid="remove-name" />
        </label>
        <el-alert v-if="issue" :closable="false" :title="t(issue)" type="error" />
      </template>
    </section>
    <template #footer>
      <el-button :disabled="saving" @click="visible = false">{{ t('cancel') }}</el-button>
      <el-button v-if="review && !uncertain" :disabled="saving" @click="review = false">{{ t('back') }}</el-button>
      <el-button v-if="info && !block && !uncertain" :type="action === 'remove' ? 'danger' : 'primary'"
        :loading="saving" :data-testid="review ? 'maintain-submit' : 'maintain-review'" @click="submit">
        {{ t(review ? 'commit' : 'next') }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.account-operation { display: grid; gap: 12px; overflow-wrap: anywhere; }
.account-operation header { display: flex; gap: 8px; align-items: center; padding: 7px 10px; background: var(--soft); }
.account-operation header span { color: var(--muted); }
.account-operation p { margin: 0; line-height: 1.55; }
.account-operation label > .el-input, .account-operation label > .el-textarea { margin-top: 6px; }
.edit { display: grid; gap: 8px 12px; grid-template-columns: repeat(2, minmax(0, 1fr)); }
.edit .el-form-item { margin-bottom: 0; min-width: 0; }
.edit :deep(.el-input-number), .edit :deep(.el-date-editor) { width: 100%; min-width: 0; }
.full { grid-column: 1 / -1; }
@media (max-width: 440px) {
  .edit { grid-template-columns: minmax(0, 1fr); }
}
</style>
