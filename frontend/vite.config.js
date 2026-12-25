import { defineConfig } from 'vite'

const proxy = {
  '/api/v1/': { target: process.env.FLEET_GATEWAY || 'http://127.0.0.1:8090' },
  '^/tile/v1/driving/tile\\(\\d+,\\d+,\\d+\\)\\.mvt$': {
    target: process.env.FLEET_OSRM || 'http://127.0.0.1:5000'
  }
}

export default defineConfig({
  server: { host: '127.0.0.1', proxy },
  preview: { host: '127.0.0.1', proxy }
})
