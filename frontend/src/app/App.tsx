import { QueryClientProvider } from '@tanstack/react-query'
import { RouterProvider } from 'react-router'
import { queryClient } from '@/shared/api'
import { router } from './router'

/** 앱 전체를 감싸는 공통 준비물: 서버 데이터 캐시(TanStack Query)와 화면 이동(React Router). */
export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  )
}
