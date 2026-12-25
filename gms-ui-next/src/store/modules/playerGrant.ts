import { computed, shallowRef, watch } from 'vue'
import { defineStore } from 'pinia'
import { sessionRevision } from '@/utils/auth'
import { submitGrant, type Grant } from '@/api/playerManagement'
import { useUserStore } from './user'

type Receipt = {
  adminId: number
  revision: number
  state: 'waiting' | 'accepted' | 'unknown'
  data: Pick<Grant, 'playerId' | 'player' | 'type'> & { id?: number; quantity?: number; rate?: number }
}

// The page and form are destroyed on navigation. Only the current request summary
// stays in memory, so reopening a tab cannot bypass a pending or unconfirmed grant.
export const usePlayerGrantStore = defineStore('playerGrant', () => {
  const user = useUserStore()
  const outcome = shallowRef<Receipt>()
  const sending = computed(() => outcome.value?.state === 'waiting')
  const locked = computed(() => sending.value || outcome.value?.state === 'unknown')

  function checkSession() {
    const entry = outcome.value
    if (entry && (!user.root || user.id !== entry.adminId || sessionRevision() !== entry.revision)) {
      outcome.value = undefined
    }
  }
  watch([() => user.root, () => user.id], checkSession, { flush: 'sync' })

  async function send(grant: Grant) {
    checkSession()
    if (!user.root || !user.id || locked.value) return
    const { player, playerId, type } = grant
    const pending: Receipt = {
      adminId: user.id, revision: sessionRevision(), state: 'waiting',
      data: { player, playerId, type,
        ...('id' in grant && { id: grant.id }),
        ...('quantity' in grant && { quantity: grant.quantity }),
        ...('rate' in grant && { rate: grant.rate }) }
    }
    outcome.value = pending
    let state: Receipt['state']
    try {
      await submitGrant(grant)
      state = 'accepted'
    } catch {
      state = 'unknown'
    }
    checkSession()
    // A late response after logout must never clear or replace a newer session's lock.
    if (outcome.value === pending) outcome.value = { ...pending, state }
  }

  function acknowledge() {
    checkSession()
    if (user.root && outcome.value?.state === 'unknown') outcome.value = undefined
  }
  return { outcome, sending, locked, checkSession, send, acknowledge }
})
