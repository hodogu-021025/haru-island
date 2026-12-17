import { createBrowserRouter, Outlet, type RouteObject } from 'react-router'
import {
  LoginPage,
  OAuthCallbackPage,
  OAuthNicknamePage,
  RequireAuth,
  SignupPage,
} from '@/features/auth'
import { AdminLoading } from './AdminLoading'
import { ErrorPage } from './ErrorPage'
import { IslandLoading } from './IslandLoading'
import { NotFoundPage } from './NotFoundPage'
import { PaymentLoading } from './PaymentLoading'

/**
 * 기능별 개발용 화면. 개발 서버에서만 붙고 배포 빌드에는 들어가지 않는다.
 *
 * 정적으로 import하면 배포에서 쓰지 않아도 모든 기능의 개발 화면(3D 포함)이 번들에 들어간다. 개발 서버에서만 불러오는 동적 import로 둬서, 배포
 * 빌드에서는 import.meta.env.DEV가 false라 이 코드와 개발 화면이 통째로 빠진다.
 */
async function loadDevRoutes(): Promise<RouteObject[]> {
  const [{ DevIndexPage }, { devPages }] = await Promise.all([
    import('./DevIndexPage'),
    import('./devRoutes'),
  ])
  return [
    { path: '/dev', element: <DevIndexPage /> },
    ...devPages.map((page) => ({ path: `/dev/${page.path}`, element: page.element })),
  ]
}

const devRoutes: RouteObject[] = import.meta.env.DEV ? await loadDevRoutes() : []

/**
 * 화면 주소 목록. 기능 화면은 각 기능 폴더의 index.ts가 내보낸 컴포넌트를 여기에 붙인다 (팀장).
 *
 * 배포에서는 CloudFront Function이 확장자 없는 주소를 index.html로 바꿔서, 이 주소들로 새로고침해도 404가 나지 않는다.
 */
const routes: RouteObject[] = [
  { path: '/login', element: <LoginPage /> },
  { path: '/signup', element: <SignupPage /> },
  // 구글 로그인에서 돌아오는 화면. 서버가 로그인한 계정은 callback, 처음 온 구글 계정은 nickname으로 보낸다.
  { path: '/oauth/callback', element: <OAuthCallbackPage /> },
  { path: '/oauth/nickname', element: <OAuthNicknamePage /> },
  // 아래 화면은 로그인해야 본다. 로그인하지 않았으면 /login?next=지금 주소 로 보낸다 (features/auth의 RequireAuth).
  {
    element: (
      <RequireAuth>
        <Outlet />
      </RequireAuth>
    ),
    children: [
      // 첫 화면은 3D 섬이다. 3D 라이브러리(three)가 커서(약 1MB) 따로 나눠 받는다: 관리자 화면 등 다른 주소는 이것을 받지 않는다.
      {
        path: '/',
        lazy: async () => ({ Component: (await import('@/features/world')).WorldPage }),
        HydrateFallback: IslandLoading,
      },
      {
        path: '/payments/checkout',
        lazy: async () => ({ Component: (await import('@/features/shop')).ChargeWidgetPage }),
        HydrateFallback: PaymentLoading,
      },
      {
        path: '/payments/success',
        lazy: async () => ({ Component: (await import('@/features/shop')).ChargeSuccessPage }),
        HydrateFallback: PaymentLoading,
      },
      {
        path: '/payments/fail',
        lazy: async () => ({ Component: (await import('@/features/shop')).ChargeFailPage }),
        HydrateFallback: PaymentLoading,
      },
      // 섬장이 보낸 초대 링크. 로그인하지 않았으면 로그인 화면으로 갔다가 이 주소로 돌아온다 (specs/island.md "초대 링크").
      // 링크를 받은 사람만 여는 화면이라 따로 나눠 받는다.
      {
        path: '/invite/:token',
        lazy: async () => ({ Component: (await import('@/features/island')).InviteLinkPage }),
        HydrateFallback: IslandLoading,
      },
      // 메뉴는 하위 경로가 아니라 ?menu= 로 바꾼다 (features/admin/sections.tsx). 권한 판단은 서버가 한다.
      // 관리자만 쓰는 화면이라 따로 나눠 받는다: 모든 사람이 처음 받는 로그인 화면 번들에 들어가지 않게 한다.
      {
        path: '/admin',
        lazy: async () => ({ Component: (await import('@/features/admin')).AdminPage }),
        HydrateFallback: AdminLoading,
      },
    ],
  },
  ...devRoutes,
  { path: '*', element: <NotFoundPage /> },
]

/** 모든 화면의 오류를 한 곳에서 받는다. 없으면 화면을 그리다 난 오류에 React Router의 영어 기본 화면이 뜬다. */
export const router = createBrowserRouter([{ errorElement: <ErrorPage />, children: routes }])
