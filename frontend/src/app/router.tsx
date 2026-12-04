import { createBrowserRouter, type RouteObject } from 'react-router'
import { AdminPage } from '@/features/admin'
import { DevIndexPage } from './DevIndexPage'
import { devPages } from './devRoutes'
import { HomePage } from './HomePage'
import { NotFoundPage } from './NotFoundPage'

/** 기능별 개발용 화면. 개발 서버에서만 붙고 배포 빌드에는 들어가지 않는다. */
const devRoutes: RouteObject[] = import.meta.env.DEV
  ? [
      { path: '/dev', element: <DevIndexPage /> },
      ...devPages.map((page) => ({ path: `/dev/${page.path}`, element: page.element })),
    ]
  : []

/**
 * 화면 주소 목록. 기능 화면은 각 기능 폴더의 index.ts가 내보낸 컴포넌트를 여기에 붙인다 (팀장).
 *
 * 배포에서는 CloudFront Function이 확장자 없는 주소를 index.html로 바꿔서, 이 주소들로 새로고침해도 404가 나지 않는다.
 */
export const router = createBrowserRouter([
  { path: '/', element: <HomePage /> },
  // 메뉴는 하위 경로가 아니라 ?menu= 로 바꾼다 (features/admin/sections.tsx). 권한 판단은 서버가 한다.
  { path: '/admin', element: <AdminPage /> },
  ...devRoutes,
  { path: '*', element: <NotFoundPage /> },
])
