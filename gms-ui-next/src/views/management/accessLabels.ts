// The directory returned by the server is authoritative. These are display labels only.
const labels: Record<string, [string, string]> = {
  'game:player:list': ['查看在线玩家', 'View online players'],
  'game:account:list': ['查看账号', 'View accounts'],
  'game:account:add': ['新增账号', 'Create accounts'],
  'game:character:query': ['查询账号下的角色', 'View account characters'],
  'game:command:list': ['查看 GM 指令', 'View GM commands'],
  'game:quest:list': ['查看副本和参与记录', 'View quests and visits'],
  'game:quest:edit': ['修改副本配置', 'Configure quests'],
  'game:content:list': ['查看文章', 'View articles'],
  'game:content:edit': ['编辑与删除文章', 'Edit and delete articles'],
  'game:content:publish': ['发布与下架文章', 'Publish and unpublish articles'],
  'game:product:list': ['查看商品', 'View products'],
  'game:product:edit': ['配置商品', 'Configure products'],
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
export function permissionName(key: string, locale: string) {
  return labels[key]?.[locale === 'en-US' ? 1 : 0] || key || '—'
}
export function requiredList(key: string) {
  if (key === 'game:character:query') return 'game:account:list'
  return key.endsWith(':list') ? '' : key.slice(0, key.lastIndexOf(':')) + ':list'
}
export const base = '/management/v1/access'
