import { computed, ref, shallowRef, watch } from 'vue'
import { defineStore } from 'pinia'
import { sessionRevision } from '@maple/utils/auth'
import { checkGrant, latestGrant, submitGrant, type Grant, type GrantReceipt } from '@maple/api/playerManagement'
import { useNativeAction } from '@maple/utils/operation'
import { useUserStore } from './user'

type Outcome = {
  state: 'waiting' | 'processing' | 'accepted' | 'unknown'
  data: Grant
  requestId?: string
}

export const usePlayerGrantStore = defineStore('maple-playerGrant', () => {
  const user = useUserStore()
  const native = useNativeAction('players')
  const canGrant = () => native('grant', 'system:player:grant')
  const outcome = shallowRef<Outcome>()
  // undefined means unread. Only an explicit empty history authorizes a first submission.
  const previous = ref<string>()
  const checking = ref(false)
  const unreadable = ref(false)
  const sending = computed(() => outcome.value?.state === 'waiting')
  const locked = computed(() => checking.value || unreadable.value || previous.value === undefined ||
    (!!outcome.value && outcome.value.state !== 'accepted'))

  let owner = ''
  let generation = 0
  function checkSession() {
    const key = canGrant() && user.id ? user.id + '/' + sessionRevision() : ''
    if (key === owner) return
    owner = key
    generation++
    outcome.value = undefined
    previous.value = undefined
    checking.value = unreadable.value = false
  }
  watch([canGrant, () => user.id], checkSession, { flush: 'sync' })

  function apply(receipt: GrantReceipt | null) {
    previous.value = receipt?.requestId ?? ''
    if (!receipt || receipt.state === 'CHECKED') {
      outcome.value = undefined
      return
    }
    const states = { PROCESSING: 'processing', ACCEPTED: 'accepted', UNKNOWN: 'unknown' } as const
    outcome.value = { state: states[receipt.state], data: receipt.grant, requestId: receipt.requestId }
  }

  async function sync(acknowledge = false) {
    checkSession()
    if (!owner || checking.value || sending.value) return
    const seq = ++generation
    const local = outcome.value
    checking.value = true
    try {
      // A failed HTTP request may have reached the game. Never resubmit it to find out.
      const latest = acknowledge && local?.state === 'unknown' && local.requestId
        ? await checkGrant(local.requestId) : await latestGrant()
      checkSession()
      if (generation !== seq) return
      if (previous.value && !latest) throw new TypeError('Missing grant history')
      unreadable.value = false
      if (!acknowledge && local?.state === 'unknown' && !local.requestId &&
        (latest?.requestId ?? '') === previous.value) return
      apply(latest)
    } catch {
      checkSession()
      if (generation === seq) unreadable.value = true
    } finally {
      if (generation === seq) checking.value = false
    }
  }

  async function send(grant: Grant) {
    checkSession()
    if (!owner || locked.value || previous.value === undefined) return
    const seq = ++generation
    const before = previous.value
    outcome.value = { state: 'waiting', data: grant }
    try {
      const receipt = await submitGrant(grant, before)
      checkSession()
      if (generation === seq) apply(receipt)
    } catch {
      checkSession()
      if (generation === seq) outcome.value = { state: 'unknown', data: grant }
    }
  }

  return { outcome, sending, locked, checking, unreadable, send,
    refresh: () => sync(), acknowledge: () => sync(true) }
})
