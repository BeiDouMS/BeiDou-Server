import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  return {
    base: './',
    plugins: [
      vue(),
      Components({ dirs: [], dts: false, resolvers: [ElementPlusResolver()] })
    ],
    resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
    server: {
      host: '127.0.0.1', port: 8788, strictPort: true,
      proxy: {
        '/api/': {
          target: env.GMS_PROXY_TARGET || 'http://127.0.0.1:8686',
          changeOrigin: true, rewrite: path => path.replace(/^\/api/, '')
        }
      }
    }
  }
})
