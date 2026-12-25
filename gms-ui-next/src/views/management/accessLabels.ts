import { operationPages } from '@maple/router/operations'

// The directory returned by the server is authoritative. These are display labels only.
const labels: Record<string, [string, string]> = {
  'game:inventory:list': ['查询背包与装备', 'View inventories and equipment'],
  'game:inventory:edit': ['修改普通物品', 'Edit items'],
  'game:inventory:remove': ['删除背包物品与装备', 'Delete items and equipment'],
  'game:equipment:edit': ['维护装备属性', 'Edit equipment stats'],
  'game:gift:list': ['查询礼包', 'View gift bags'],
  'game:gift:add': ['创建礼包', 'Create gift bags'],
  'game:gift:edit': ['修改礼包', 'Edit gift bags'],
  'game:gift:toggle': ['启停礼包', 'Enable or disable gift bags'],
  'game:gift:remove': ['删除礼包', 'Delete gift bags'],
  'game:cdk:list': ['查询 CDK 批次', 'View CDK batches'],
  'game:cdk:add': ['生成 CDK 批次', 'Create CDK batches'],
  'game:cdk:remove': ['删除未用 CDK 批次', 'Remove unused CDK batches'],
  'game:cdk:codes': ['查看卡密明文', 'View plaintext codes'],
  'game:cdk:export': ['导出卡密', 'Export codes'],
  'game:player:list': ['查看在线玩家', 'View online players'],
  'game:account:list': ['查看账号', 'View accounts'],
  'game:account:edit': ['修改账号资料', 'Edit account details'],
  'game:account:reset': ['恢复登录状态', 'Recover login state'],
  'game:account:ban': ['封禁账号', 'Ban accounts'],
  'game:account:unban': ['解除封禁', 'Unban accounts'],
  'game:account:remove': ['删除未使用账号', 'Remove unused accounts'],
  'game:command:edit': ['编辑 GM 指令', 'Edit GM commands'],
  'system:listener:start': ['开启游戏接入', 'Start game listeners'],
  'system:listener:stop': ['停止游戏接入', 'Stop game listeners'],
  'system:player:grant': ['发放资源', 'Grant resources'],
  'system:access:directory': ['查看游戏权限', 'View access directory'],
  'system:access:roles': ['编辑游戏角色权限', 'Edit game roles'],
  'system:access:assign': ['分配游戏角色', 'Assign game roles'],
  'game:account:add': ['新增账号', 'Create accounts'],
  'game:character:query': ['查询账号下的角色', 'View account characters'],
  'game:command:list': ['查看 GM 指令', 'View GM commands'],
  'game:quest:list': ['查看副本和参与记录', 'View quests and visits'],
  'game:quest:edit': ['修改副本配置', 'Configure quests'],
  'game:artisan:list': ['查询匠人街账本与规则', 'Read workshop ledgers and rules'],
  'game:artisan:retry': ['重试匠人街待结算记录', 'Retry pending workshop settlements'],
  'game:content:list': ['查看文章', 'View articles'],
  'game:content:edit': ['新增与编辑草稿', 'Create and edit drafts'],
  'game:content:publish': ['发布与下架文章', 'Publish and unpublish articles'],
  'game:product:list': ['查看商品', 'View products'],
  'game:content:remove': ['删除内容', 'Delete content'],
  'game:product:publish': ['编辑在售商品及上下架', 'Edit and publish live products'],
  'game:product:edit': ['编辑商品草稿', 'Edit product drafts'],
  'game:order:list': ['查看订单', 'View orders'],
  'game:order:receive': ['登记线下收款', 'Record offline payment'],
  'game:order:review': ['复核收款', 'Review payments'],
  'game:order:deliver': ['执行发放', 'Fulfill orders'],
  'game:order:reconcile': ['查询对账汇总', 'View reconciliation'],
  'system:audit:list': ['查询操作审计', 'Read audit log'],
  'system:role:edit': ['修改角色授权', 'Edit role permissions'],
  'system:user:assign': ['分配管理员角色', 'Assign staff roles'],
  'system:owner:only': ['仅限超级管理员', 'Owner only'],
  '*:*:*': ['全部权限', 'All permissions']
}
const actionText: Record<string, [string, string]> = {
  list: ['查看', 'View'], edit: ['新增与修改', 'Edit'], remove: ['删除与重置', 'Delete or reset'],
  publish: ['发布与执行', 'Publish or run'], export: ['导出', 'Export']
}
for (const page of operationPages) {
  for (const action of page.actions) {
    const [zh, en] = actionText[action]
    labels['game:' + page.slug + ':' + action] = [page.zh + ' · ' + zh, page.en + ' · ' + en]
  }
}
export const auditPermissions = Object.keys(labels).filter(key => key !== '*:*:*')
export function permissionName(key: string, locale: string) {
  return labels[key]?.[locale === 'en-US' ? 1 : 0] || key || '—'
}
export function prerequisites(key: string): string[] {
  if (key.startsWith('game:account:') && key !== 'game:account:list') return ['game:account:list']
  if (key === 'game:character:query') return ['game:account:list']
  if (key === 'game:product:publish') return ['game:product:list', 'game:product:edit']
  if (key === 'game:artisan:list') return ['game:quest:list']
  if (key === 'game:artisan:retry') return ['game:quest:list', 'game:artisan:list']
  if (key === 'game:equipment:edit') return ['game:inventory:list']
  if (key === 'game:cdk:export') return ['game:cdk:list', 'game:cdk:codes']
  return key.endsWith(':list') ? [] : [key.slice(0, key.lastIndexOf(':')) + ':list']
}
export const base = '/management/v1/access'
