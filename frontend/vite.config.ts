import react from '@vitejs/plugin-react'
import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    strictPort: true,
    // 백엔드 경로는 Spring(8080)으로 넘겨서, 로컬에서도 프론트와 API를 같은 주소(localhost:5173)로 쓴다.
    // 배포의 CloudFront 경로 분기와 같은 목록이다. changeOrigin은 켜지 않는다:
    // 켜면 Spring이 받는 Host가 localhost:8080으로 바뀌어 배포 환경과 다른 동작이 로컬에서 숨겨진다.
    proxy: {
      '/api': 'http://localhost:8080',
      '/ws': { target: 'ws://localhost:8080', ws: true },
      '/oauth2': 'http://localhost:8080',
      '/login/oauth2': 'http://localhost:8080',
    },
  },
})
