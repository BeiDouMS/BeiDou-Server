import { createRouter, createWebHashHistory } from 'vue-router'
import { home, localRoutes } from './catalog'

export const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/portal', name: 'Portal', component: () => import('@/views/portal/index.vue'), meta: { portal: true } },
    { path: '/portal/me', name: 'PlayerLive', component: () => import('@/views/portal/Live.vue'), meta: { portal: true, player: true } },
    { path: '/portal/center', name: 'PlayerCenter', component: () => import('@/views/portal/Center.vue'), meta: { portal: true, preview: true } },
    { path: '/portal/:pathMatch(.*)*', redirect: '/portal' },
    { path: '/login', component: () => import('@/views/login/index.vue') },
    { path: '/', component: () => import('@/layout/index.vue'), redirect: home.path, children: localRoutes },
    { path: '/:pathMatch(.*)*', redirect: home.path }
  ],
  scrollBehavior: () => ({ top: 0 })
})
