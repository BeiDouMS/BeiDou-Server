<template>
  <main class="maple-workbench">
    <header class="welcome">
      <img :src="logo" alt="" width="44" height="44" />
      <div class="identity">
        <h1>工作台</h1>
        <router-link to="/user/profile" title="个人中心">
          <span>{{ user.nickName || user.name }}</span> · 个人中心
        </router-link>
      </div>
      <nav class="shortcuts" aria-label="常用入口">
        <router-link to="/portal"><svg-icon icon-class="people" />玩家中心</router-link>
        <router-link v-if="canOpenGame" class="open-game" to="/maple/dashboard/workplace">
          <svg-icon icon-class="dashboard" />游戏工作台
        </router-link>
      </nav>
    </header>
    <section v-if="sections.length" class="directory" aria-labelledby="directory-title">
      <header>
        <h2 id="directory-title">管理菜单</h2>
        <el-input v-model="keyword" placeholder="查找管理菜单" aria-label="查找管理菜单" clearable>
          <template #prefix><svg-icon icon-class="search" /></template>
        </el-input>
      </header>
      <div class="groups">
        <section v-for="group in matches" :key="group.title" class="menu-group">
          <h3><svg-icon :icon-class="group.icon" />{{ group.title }}</h3>
          <router-link v-for="entry in group.entries" :key="entry.path" :to="entry.path">
            <span>{{ entry.title }}</span>
            <span aria-hidden="true">›</span>
          </router-link>
        </section>
      </div>
      <el-empty v-if="!matches.length" :image-size="66" description="没有匹配的菜单">
        <el-button @click="keyword = ''">清空搜索</el-button>
      </el-empty>
    </section>
    <el-empty v-else-if="!canOpenGame" :image-size="76" description="当前账号没有可用的快捷菜单，可联系管理员确认授权。" />
  </main>
</template>

<script setup lang="ts">
import auth from '@/plugins/auth'
import useUserStore from '@/store/modules/user'
import usePermissionStore from '@/store/modules/permission'
import logo from '@/assets/xiao.svg'

defineOptions({ name: 'Index' })
const router = useRouter()
const user = useUserStore()
const permissions = usePermissionStore()
const keyword = ref('')

type MenuRoute = {
  path: string
  hidden?: boolean
  meta?: { title?: string, link?: string }
  children?: MenuRoute[]
}

// 同时核对可见菜单、已注册路由和操作权限，避免展示被停用或隐藏的菜单。
const visibleMenus = computed(() => {
  const paths = new Set(router.getRoutes().map(route => route.path))
  const labels = new Map<string, string>()
  function visit(routes: MenuRoute[], parent = '') {
    for (const item of routes) {
      if (item.hidden || item.meta?.link || !item.path) continue
      const path = item.path.startsWith('/') ? item.path : parent + '/' + item.path
      if (paths.has(path) && item.meta?.title) labels.set(path, item.meta.title)
      if (item.children) visit(item.children, path)
    }
  }
  // 注册路由会折叠 ParentView，快捷入口还需要检查原始菜单中的每一级可见性。
  visit(permissions.defaultRoutes)
  return labels
})

const canOpenGame = computed(() => visibleMenus.value.has('/maple/dashboard/workplace') && auth.hasPermi('maple:workplace:open'))
const catalog = [
  { title: '系统管理', icon: 'system', entries: [
    ['/system/user', 'system:user:list'], ['/system/role', 'system:role:list'],
    ['/system/menu', 'system:menu:list'], ['/system/dept', 'system:dept:list'],
    ['/system/post', 'system:post:list'], ['/system/dict', 'system:dict:list'],
    ['/system/config', 'system:config:list'], ['/system/notice', 'system:notice:list'],
    ['/system/log/operlog', 'monitor:operlog:list'], ['/system/log/logininfor', 'monitor:logininfor:list']
  ] },
  { title: '系统监控', icon: 'monitor', entries: [
    ['/monitor/online', 'monitor:online:list'], ['/monitor/job', 'monitor:job:list'],
    ['/monitor/server', 'monitor:server:list'], ['/monitor/druid', 'monitor:druid:list'],
    ['/monitor/cache', 'monitor:cache:list'], ['/monitor/cacheList', 'monitor:cache:list']
  ] },
  { title: '系统工具', icon: 'tool', entries: [
    ['/tool/build', 'tool:build:list'], ['/tool/gen', 'tool:gen:list'], ['/tool/swagger', 'tool:swagger:list']
  ] }
] as const

const sections = computed(() => catalog.map(group => ({
  title: group.title,
  icon: group.icon,
  entries: group.entries.flatMap(([path, key]) => {
    const title = visibleMenus.value.get(path)
    return title && auth.hasPermi(key) ? [{ path, title }] : []
  })
})).filter(group => group.entries.length))

const matches = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  if (!term) return sections.value
  return sections.value.map(group => ({
    ...group,
    entries: group.entries.filter(entry => [group.title, entry.title, entry.path]
      .some(text => text.toLowerCase().includes(term)))
  })).filter(group => group.entries.length)
})
</script>

<style scoped>
.maple-workbench { min-width: 0; color: var(--m83-ink); font-size: 14px; }
.welcome, .directory header, .shortcuts, .shortcuts a, h3, .menu-group a {
  display: flex;
  align-items: center;
  gap: 9px;
}
.welcome, .menu-group {
  border: 1px solid var(--m83-line);
  border-radius: 4px;
  overflow: hidden;
  background: var(--m83-panel);
}
.welcome { padding: 18px 20px; background: var(--m83-title); gap: 14px; }
.identity { min-width: 0; }
.identity a { font-size: 13px; line-height: 1.6; color: var(--m83-muted); overflow-wrap: anywhere; }
.identity a:hover { color: var(--m83-accent); text-decoration: underline; }
h1, h2, h3 { margin: 0; color: var(--m83-ink); font-size: 16px; font-weight: 600; line-height: 1.6; }
h1 { font-size: 18px; }
h3 {
  padding: 10px 16px;
  border-bottom: 1px solid var(--m83-line);
  background: var(--m83-paper);
  font-size: 15px;
}
h3 .svg-icon { color: var(--m83-accent); }
.shortcuts { margin-left: auto; flex-shrink: 0; }
.shortcuts a {
  min-height: 34px;
  padding: 6px 12px;
  line-height: 1.4;
  color: var(--m83-accent);
  border: 1px solid var(--m83-line);
  border-radius: 3px;
  background: var(--m83-panel);
}
.shortcuts a:hover { border-color: var(--m83-rim); background: var(--m83-hover); }
.shortcuts .open-game { color: #fff; background: #225577; border-color: var(--m83-rim); }
.shortcuts .open-game:hover { background: #153e5b; }
.directory header { margin: 20px 0 12px; justify-content: space-between; }
.directory .el-input { width: min(230px, 60%); }
.groups { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 248px), 1fr)); gap: 14px; align-items: start; }
.menu-group a { padding: 0 16px; min-height: 42px; gap: 16px; justify-content: space-between; color: var(--m83-ink); }
.menu-group a + a { border-top: 1px solid var(--m83-line); }
.menu-group a span:first-child { overflow-wrap: anywhere; }
.menu-group a span:last-child { color: var(--m83-muted); font-size: 18px; }
.menu-group a:hover { color: var(--m83-accent); background: var(--m83-hover); }
.menu-group a:active { color: var(--m83-active-ink); background: var(--m83-active-bg); }
@media (max-width: 640px) {
  .welcome { flex-wrap: wrap; padding: 14px; }
  .identity { flex: 1; }
  .shortcuts { width: 100%; flex-wrap: wrap; }
  .shortcuts a { flex: 1 0 auto; justify-content: center; }
}
</style>
