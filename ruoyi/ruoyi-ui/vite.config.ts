import { defineConfig, loadEnv, normalizePath } from 'vite'
import path from 'node:path'
import createVitePlugins from './vite/plugins'

const src = normalizePath(path.resolve(__dirname, 'src'))
const maple = normalizePath(path.resolve(__dirname, '../../gms-ui-next/src'))

export default defineConfig(({ mode, command }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const backend = env.RUOYI_PROXY_TARGET || 'http://127.0.0.1:8687'
  const game = env.GMS_PROXY_TARGET || 'http://127.0.0.1:8686'
  const proxy = (target: string, prefix: RegExp) => ({
    target,
    changeOrigin: !['localhost', '127.0.0.1', '[::1]'].includes(new URL(target).hostname),
    rewrite: (url: string) => url.replace(prefix, '')
  })
  return {
    base: '/',
    plugins: createVitePlugins(env, command === 'build'),
    optimizeDeps: {
      include: ['echarts', 'vuedraggable/dist/vuedraggable.common', 'clipboard', 'js-beautify', 'vue-i18n', '@vueup/vue-quill']
    },
    resolve: {
      dedupe: ['vue', 'vue-router', 'pinia', 'vue-i18n', 'element-plus', '@element-plus/icons-vue', 'axios'],
      alias: [
        { find: '~', replacement: normalizePath(__dirname) },
        { find: /^@maple\/router$/, replacement: src + '/maple/router.ts' },
        { find: '@maple', replacement: maple },
        { find: '@', replacement: src }
      ],
      extensions: ['.mjs', '.js', '.ts', '.jsx', '.tsx', '.json', '.vue']
    },
    server: {
      host: '127.0.0.1', port: 8788, strictPort: true, open: false,
      fs: { allow: [__dirname, maple, path.resolve(__dirname, '../../gms-ui/public/side-icons'),
        path.resolve(__dirname, '../../gms-ui/src/views/game/file/types/beidoums-scripts.d.ts.txt')] },
      proxy: {
        '/dev-api/': proxy(backend, /^\/dev-api/),
        '^/v3/api-docs(?:[/?]|$)': proxy(backend, /^$/),
        // Only public/player traffic can use this route. Management goes via RuoYi.
        '^/api/(?:portal/v1|game-assets)(?:/|$)': proxy(game, /^\/api/)
      }
    },
    build: {
      outDir: 'dist', chunkSizeWarningLimit: 2000,
      rollupOptions: { output: {
        chunkFileNames: 'static/js/[name]-[hash].js', entryFileNames: 'static/js/[name]-[hash].js',
        assetFileNames: 'static/[ext]/[name]-[hash].[ext]'
      } }
    },
    css: { postcss: { plugins: [{
      postcssPlugin: 'internal:charset-removal',
      AtRule: { charset: (atRule: any) => atRule.name === 'charset' && atRule.remove() }
    }] } }
  }
})
