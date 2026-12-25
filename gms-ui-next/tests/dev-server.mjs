import { createServer as createHttpServer } from 'node:http'
import { once } from 'node:events'
import { createServer as createViteServer } from 'vite'

// All unmocked requests stay on a private loopback fixture, never the game service.
const backend = createHttpServer((req, res) => {
  req.resume()
  if (req.method !== 'POST' || !['/auth/v1/login', '/portal/v1/auth/login'].includes(req.url)) {
    res.writeHead(404).end()
    return
  }
  // Mirror the same-origin check at the Spring boundary, with no accounts or tokens.
  if (req.headers.origin !== 'http://' + req.headers.host) {
    res.writeHead(403).end('Invalid CORS request')
    return
  }
  res.writeHead(200, { 'Content-Type': 'application/json' })
  res.end(JSON.stringify({ code: 40002, message: 'TEST_LOGIN_REJECTED' }))
})
backend.listen(0, '127.0.0.1')
await once(backend, 'listening')
process.env.GMS_PROXY_TARGET = 'http://127.0.0.1:' + backend.address().port
// Keep a running editor and local builds from invalidating an in-flight form test.
const vite = await createViteServer({
  cacheDir: 'node_modules/.vite-module-tests',
  // Auto-imported CSS modules arrive after the initial scan. Serve these as
  // source so visiting a new form never replaces Vue/Pinia during a test.
  optimizeDeps: {
    noDiscovery: true,
    include: [
      'vue', 'pinia', 'vue-router', 'vue-i18n', 'axios', '@element-plus/icons-vue',
      'element-plus', 'element-plus/es', 'element-plus/es/locale/lang/en', 'element-plus/es/locale/lang/zh-cn'
    ]
  },
  server: { port: 18788, hmr: false, watch: null }
})
await vite.listen()
