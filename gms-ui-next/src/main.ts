import { createApp } from 'vue'
import { createPinia } from 'pinia'
import 'element-plus/theme-chalk/base.css'
import 'element-plus/theme-chalk/el-message.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@maple/assets/base.css'
import '@maple/assets/maple.css'
import { i18n } from '@maple/locales'
import { router } from '@maple/router'
import { installGuards } from '@maple/permission'
import App from './App.vue'

const app = createApp(App)
app.use(createPinia()).use(i18n)
installGuards()
app.use(router).mount('#app')
