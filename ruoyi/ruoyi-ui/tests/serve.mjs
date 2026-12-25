import { createServer } from 'vite'

const server = await createServer({
  cacheDir: 'node_modules/.vite-integration',
  server: { port: 18797, hmr: false, watch: null }
})
await server.listen()
