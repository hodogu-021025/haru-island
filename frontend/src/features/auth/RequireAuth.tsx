import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import { loginPathFor } from './nextPath'
import { useSession } from './session'
import styles from './AuthPage.module.css'
import { HaruLoader } from '@/shared/ui'

/**
 * 로그인해야 볼 수 있는 화면을 감싼다. 앱이 뜬 직후 로그인 상태를 확인하는 동안(재발급 중)은 기다리고, 로그인하지 않았으면 로그인 화면으로
 * 보낸다. 로그인하면 지금 주소로 돌아온다 (?next=).
 */
export function RequireAuth({ children }: { children: ReactNode }) {
  const status = useSession((state) => state.status)
  const location = useLocation()

  if (status === 'unknown') {
    return (
      <p className={styles.loading}>
        <HaruLoader size="page" label="로그인 정보를 확인하는 중" />
      </p>
    )
  }
  if (status === 'anonymous') {
    return <Navigate to={loginPathFor(location.pathname, location.search)} replace />
  }
  return children
}
