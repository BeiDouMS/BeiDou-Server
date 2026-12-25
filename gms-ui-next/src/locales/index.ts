import { createI18n } from 'vue-i18n'
import { catalog, groups } from '@/router/catalog'

export const i18n = createI18n({
  legacy: false,
  locale: localStorage.getItem('bd.lang') === 'en-US' ? 'en-US' : 'zh-CN',
  fallbackLocale: 'zh-CN',
  messages: {
    'zh-CN': {
      ...Object.fromEntries(catalog.map(item => [item.key, item.zh])),
      ...Object.fromEntries(Object.entries(groups).map(([key, group]) => [key, group.zh])),
      portal: '玩家中心', preview: '互动预览', enterPortal: '进入玩家中心', road: '功能规划', adminBack: '管理后台',
      product: '北斗管理后台', login: '登录', logout: '退出登录', username: '账号', password: '密码',
      adminLogin: '管理员登录', loginHint: '使用已有的后台管理员账号登录', required: '请输入账号和密码',
      originRejected: '服务端拒绝了当前站点的请求，请检查访问地址或代理配置。',
      forbidden: '此账号没有新版后台管理权限', expired: '登录已过期，请重新登录', failed: '请求失败，请稍后再试',
      network: '无法连接管理服务', language: '切换语言', theme: '切换主题', fullscreen: '切换全屏',
      menu: '展开或收起侧栏', search: '搜索菜单', searchTip: '输入功能名称或路径', empty: '无匹配的菜单',
      old: '旧版', legacy: '打开旧后台', closeTab: '关闭标签', closeOthers: '关闭其他', closeAll: '关闭全部',
      status: '游戏服务', version: '服务端版本', checked: '上次检查', online: '运行中', offline: '已停止',
      unknown: '未获取', refresh: '刷新', tools: '常用功能', directory: '全部功能', all: '全部',
      ordersTip: '核对收款、复核与发货进度', contentTip: '查看草稿和发布状态', productsTip: '查看礼包、会员与充值商品',
      accessTip: '分配岗位与操作权限', auditTip: '按操作人查询审计记录',
      accountsTip: '查询账号、查看角色或创建账号', commandsTip: '按指令和启用状态查询权限等级',
      partyTip: '查看副本配置、参与记录与目标清单', legacyHint: '标有“旧版”的功能在新标签页打开，可能需要重新登录。',
      more: '标签操作', loading: '读取中', oldHome: '旧版站点未启用直达链接，请在旧版首页登录后选择相应菜单。'
    },
    'en-US': {
      ...Object.fromEntries(catalog.map(item => [item.key, item.en])),
      ...Object.fromEntries(Object.entries(groups).map(([key, group]) => [key, group.en])),
      portal: 'Player Center', preview: 'Preview', enterPortal: 'Enter Player Center', road: 'Roadmap', adminBack: 'Admin console',
      product: 'BeiDou Admin', login: 'Sign in', logout: 'Sign out', username: 'Username', password: 'Password',
      adminLogin: 'Admin sign-in', loginHint: 'Use your existing administrator account', required: 'Enter a username and password',
      originRejected: 'The server rejected this site’s origin. Check the site address or proxy settings.',
      forbidden: 'An administrator account is required', expired: 'Session expired. Please sign in again.', failed: 'Request failed. Try again later.',
      network: 'Cannot reach the management service', language: 'Switch language', theme: 'Toggle theme', fullscreen: 'Toggle fullscreen',
      menu: 'Toggle sidebar', search: 'Search menus', searchTip: 'Enter a name or path', empty: 'No matching menu',
      old: 'Legacy', legacy: 'Open legacy console', closeTab: 'Close tab', closeOthers: 'Close others', closeAll: 'Close all',
      status: 'Game service', version: 'Server version', checked: 'Last checked', online: 'Running', offline: 'Stopped',
      unknown: 'Unavailable', refresh: 'Refresh', tools: 'Quick access', directory: 'All features', all: 'All',
      ordersTip: 'Check payment, review and delivery', contentTip: 'Check drafts and publication status', productsTip: 'View gifts, membership and top-ups',
      accessTip: 'Assign roles and permissions', auditTip: 'Find records by operator',
      accountsTip: 'Find accounts, inspect characters or add an account', commandsTip: 'Check command permissions and status',
      partyTip: 'Inspect stages, visits and objectives', legacyHint: 'Legacy links open in a new tab and may require a separate sign-in.',
      more: 'Tab actions', loading: 'Loading', oldHome: 'Deep links are off. Sign in and select the corresponding menu in the legacy console.'
    }
  }
})
export const translate = (key: string) => i18n.global.t(key)
