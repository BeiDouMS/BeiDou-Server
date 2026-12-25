<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { useNativeAction } from '@maple/utils/operation'
import { useI18n } from 'vue-i18n'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { createAccount, type NewAccount } from './api'
import messages from './messages'

const emit = defineEmits<{ closed: [], created: [] }>()
const { t } = useI18n({ useScope: 'local', messages })
const allowed = useNativeAction('accounts')
let disposed = false
const visible = ref(true)
const saving = ref(false)
const failed = ref(false)
const form = ref<FormInstance>()
const draft = reactive<NewAccount & { confirm: string }>({
  name: '', password: '', confirm: '', birthday: '', language: 3
})
const rules = computed<FormRules>(() => ({
  name: [{ required: true, min: 6, max: 13, message: t('nameRule'), trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_-]+$/, message: t('nameFormat'), trigger: 'blur' }],
  password: [{ required: true, pattern: /^[!-~]{6,72}$/, message: t('secretRule'), trigger: 'blur' }],
  confirm: [{
    required: true, trigger: 'blur',
    validator: (_rule, value, callback) => {
      callback(value && value === draft.password ? undefined : new Error(t('confirmRule')))
    }
  }],
  birthday: [{ required: true, message: t('birthdayRule'), trigger: 'change' }]
}))

async function submit() {
  if (saving.value || !form.value) return
  saving.value = true
  failed.value = false
  try {
    // Element Plus renders field errors inline when validation rejects.
    if (!await form.value.validate().catch(() => false) || disposed || !allowed('add', 'game:account:add')) return
    const { name, password, birthday, language } = draft
    await createAccount({ name, password, birthday, language })
    if (disposed) return
    visible.value = false
    ElMessage.success(t('createdOk'))
    emit('created')
  } catch {
    failed.value = true
  } finally {
    saving.value = false
  }
}
onBeforeUnmount(() => {
  disposed = true
  draft.password = draft.confirm = ''
})
</script>

<template>
  <el-dialog v-model="visible" :title="t('create')" width="min(440px, 94vw)" append-to-body
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving" @closed="$emit('closed')">
    <el-form ref="form" label-position="top" :model="draft" :rules="rules" @submit.prevent="submit">
      <el-form-item prop="name" :label="t('name')">
        <el-input v-model.trim="draft.name" autocomplete="off" />
      </el-form-item>
      <el-form-item prop="password" :label="t('password')">
        <el-input v-model="draft.password" type="password" show-password autocomplete="new-password" />
      </el-form-item>
      <el-form-item prop="confirm" :label="t('confirm')">
        <el-input v-model="draft.confirm" type="password" show-password autocomplete="new-password" />
      </el-form-item>
      <el-form-item prop="birthday" :label="t('birthday')">
        <el-date-picker v-model="draft.birthday" value-format="YYYY-MM-DD" type="date"
          :disabled-date="(date: Date) => date.getFullYear() < 1900 || date.getTime() > Date.now()" style="width: 100%" />
      </el-form-item>
      <el-form-item prop="language" :label="t('language')">
        <el-select v-model="draft.language">
          <el-option :value="3" :label="t('chinese')" />
          <el-option :value="2" :label="t('english')" />
        </el-select>
      </el-form-item>
      <el-alert v-if="failed" :title="t('createError')" type="error" :closable="false" show-icon />
      <div class="actions">
        <el-button :disabled="saving" @click="visible = false">{{ t('cancel') }}</el-button>
        <el-button :loading="saving" native-type="submit" type="primary">{{ t('submit') }}</el-button>
      </div>
    </el-form>
  </el-dialog>
</template>

<style scoped>
.actions { margin-top: 18px; display: flex; justify-content: flex-end; }
</style>
