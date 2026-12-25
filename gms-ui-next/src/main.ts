import { createApp } from 'vue'
import { createPinia } from 'pinia'
import 'element-plus/theme-chalk/base.css'
import 'element-plus/theme-chalk/el-message.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@/assets/base.css'
import '@/assets/maple.css'
import { i18n } from '@/locales'
import { router } from '@/router'
import { installGuards } from '@/permission'
import App from './App.vue'

const app = createApp(App)
app.use(createPinia()).use(i18n)
installGuards()
app.use(router).mount('#app')
