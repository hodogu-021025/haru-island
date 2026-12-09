import { QueryClientProvider } from '@tanstack/react-query'
import { RouterProvider } from 'react-router'
import { startAuth, watchRealtimeSession } from '@/features/auth'
import { queryClient } from '@/shared/api'
import { router } from './router'

// 앱이 뜰 때 한 번: API 클라이언트에 토큰 방법을 알려 주고, 재발급으로 새로고침 전의 로그인을 되살린다 (specs/auth.md "토큰").
startAuth()
// 실시간 연결이 로그인 문제로 끊기면 로그인을 정리한다. 연결은 섬 화면이 시작한다 (specs/auth.md "실시간 연결").
watchRealtimeSession()

/** 앱 전체를 감싸는 공통 준비물: 서버 데이터 캐시(TanStack Query)와 화면 이동(React Router). */
export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  )
}
