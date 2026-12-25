import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const target = env.GMS_PROXY_TARGET || 'http://127.0.0.1:8686'
  // 本地同源代理保留浏览器的 Host 和 Origin，避免 Spring 把 8788 → 8686 误判为跨域。
  // 自定义远端服务仍使用目标主机名做虚拟主机路由。
  const loopback = ['127.0.0.1', 'localhost', '[::1]'].includes(new URL(target).hostname)
  return {
    base: './',
    plugins: [
      vue(),
      Components({ dirs: [], dts: false, resolvers: [ElementPlusResolver()] })
    ],
    resolve: { alias: { '@maple': fileURLToPath(new URL('./src', import.meta.url)) } },
    server: {
      fs: { allow: [fileURLToPath(new URL('.', import.meta.url)), fileURLToPath(new URL('../gms-ui/public/side-icons', import.meta.url)),
        fileURLToPath(new URL('../gms-ui/src/views/game/file/types/beidoums-scripts.d.ts.txt', import.meta.url))] },
      host: '127.0.0.1', port: 8788, strictPort: true,
      proxy: {
        '/api/': {
          target, changeOrigin: !loopback, rewrite: path => path.replace(/^\/api/, '')
        }
      }
    }
  }
})
