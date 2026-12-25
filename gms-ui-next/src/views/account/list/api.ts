import request from '@maple/utils/request'

export interface Account {
  id: number
  name: string
  loggedin: number
  webadmin?: number
  banned: boolean
  banreason?: string
  gender?: number
  lastlogin?: string
  createdat?: string
  nick?: string
  characterslots?: number
  nxCredit?: number
  maplePoint?: number
  nxPrepaid?: number
  rewardpoints?: number
  votepoints?: number
}

export interface AccountQuery {
  id?: number
  name?: string
  lastLoginStart?: string
  lastLoginEnd?: string
  createdAtStart?: string
  createdAtEnd?: string
}

export interface NewAccount {
  name: string
  password: string
  birthday: string
  language: 2 | 3
}

export interface Character {
  id: number
  name: string
  level: number
  jobName: string
  worldName: string
  gm: number
  meso: number
  fame: number
  online: boolean
  createdate: string
}

interface AccountPage {
  records: Account[]
  totalRow: number
}

// Only keep the fields used by the list and the drawer in the route cache.
function accountSummary(row: Account): Account {
  const {
    id, name, loggedin, webadmin, banned, banreason, gender, lastlogin, createdat, nick,
    characterslots, nxCredit, maplePoint, nxPrepaid, rewardpoints, votepoints
  } = row
  return {
    id, name, loggedin, webadmin, banned, banreason, gender, lastlogin, createdat, nick,
    characterslots, nxCredit, maplePoint, nxPrepaid, rewardpoints, votepoints
  }
}

export async function listAccounts(page: number, size: number, query: AccountQuery, signal: AbortSignal): Promise<AccountPage> {
  // The service uses <= for timestamp comparisons. Include the selected end date.
  const params = {
    page, size, ...query,
    lastLoginEnd: query.lastLoginEnd ? query.lastLoginEnd + ' 23:59:59' : undefined,
    createdAtEnd: query.createdAtEnd ? query.createdAtEnd + ' 23:59:59' : undefined
  }
  const data = await request.get<AccountPage>('/account/v1', { params, signal })
  const totalRow = Number(data.totalRow)
  if (!Array.isArray(data.records) || !Number.isSafeInteger(totalRow) || totalRow < 0) {
    throw new TypeError('Invalid account page')
  }
  return { records: data.records.map(accountSummary), totalRow }
}

export async function listCharacters(accountId: number, signal: AbortSignal) {
  const rows = await request.get<Character[]>('/character/v1/account/' + accountId, { signal })
  if (!Array.isArray(rows)) throw new TypeError('Invalid account characters')
  return rows
}

export function createAccount(data: NewAccount) {
  return request.post<void>('/account/v1', data)
}

export type AccountAction = 'edit' | 'reset' | 'ban' | 'unban' | 'remove'

export interface AccountProfile {
  nick: string | null
  gender: number
  mute: number
  language: number
  characterslots: number
  birthday?: string
  email?: string
  newPwd?: string
  pin?: string
  pic?: string
}

export interface MaintenanceInfo extends AccountProfile {
  id: number
  name: string
  version: string
  loggedin: number
  banned: boolean
  online: boolean
  canReset: boolean
  unused: boolean
  minimumSlots: number
  sensitive: boolean
}

const base = '/management/v1/accounts/'

export async function maintenanceInfo(account: Account, signal: AbortSignal) {
  const row = await request.get<MaintenanceInfo>(base + account.id, { signal })
  if (row?.id !== account.id || row.name !== account.name || !/^[a-f0-9]{64}$/.test(row.version)
      || ![row.online, row.canReset, row.unused, row.banned, row.sensitive].every(v => typeof v === 'boolean')
      || ![row.loggedin, row.minimumSlots, row.characterslots, row.gender, row.mute, row.language].every(Number.isInteger)) {
    throw new Error('Invalid maintenance snapshot')
  }
  return row
}

export async function maintain(action: AccountAction, info: MaintenanceInfo, fields: {
  profile?: AccountProfile, reason?: string, confirmation?: string
}) {
  const ok = await request.post<boolean>(base + action, {
    id: info.id, name: info.name, version: info.version, ...fields
  })
  if (ok !== true) throw new Error('Missing acknowledgement')
}
