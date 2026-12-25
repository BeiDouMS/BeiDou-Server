import { createRouter, createWebHashHistory } from 'vue-router'
import { home, localRoutes } from './catalog'

export const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/login', component: () => import('@/views/login/index.vue') },
    { path: '/', component: () => import('@/layout/index.vue'), redirect: home.path, children: localRoutes },
    { path: '/:pathMatch(.*)*', redirect: home.path }
  ],
  scrollBehavior: () => ({ top: 0 })
})
