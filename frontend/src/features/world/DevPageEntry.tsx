import { lazy, Suspense } from 'react'

const DevPageBody = lazy(async () => ({ default: (await import('./DevPage')).DevPage }))

/**
 * 3D 섬 개발 화면(/dev/world)의 입구. 실제 화면(DevPage)은 열 때 따로 받는다.
 *
 * 섬 화면은 이 기능의 index.ts를 통째로 나눠 받아서(app/router.tsx), index.ts가 DevPage를 바로 내보내면 개발 화면 코드가 배포의
 * 섬 화면 파일에 함께 들어간다. 개발 화면은 개발 서버에서만 붙으므로(app/devRoutes) 배포에서는 이 파일을 받지 않는다.
 */
export function DevPage() {
  return (
    <Suspense fallback={null}>
      <DevPageBody />
    </Suspense>
  )
}
