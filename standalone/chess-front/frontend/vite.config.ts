/// <reference types="vitest/config" />
import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { mockApi } from './mock/plugin.ts'

export default defineConfig(({ mode }) => {
  /* npm run dev:mock — 백엔드 없이 가짜 응답으로 (닉네임으로 상황 고르기는 mock/plugin.ts) */
  const mock = mode === 'mock'
  /* 백엔드가 다른 PC에서 돌면 .env.local에 VITE_API_PROXY_TARGET=http://<그 PC 주소>:8080 */
  const target = loadEnv(mode, process.cwd(), '').VITE_API_PROXY_TARGET || 'http://localhost:8080'
  const proxy = mock ? undefined : { '/api': { target, changeOrigin: true } }

  return {
    plugins: [react(), tailwindcss(), ...(mock ? [mockApi()] : [])],
    server: { proxy },
    preview: { proxy },
    test: {
      environment: 'jsdom',
      setupFiles: ['./src/test/setup.ts'],
      coverage: {
        provider: 'v8',
        include: ['src/**/*.{ts,tsx}'],
        exclude: ['src/main.tsx', 'src/test/**', 'src/mock/**'],
      },
    },
  }
})
