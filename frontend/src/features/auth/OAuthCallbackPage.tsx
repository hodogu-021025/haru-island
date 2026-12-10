import { useEffect, useRef } from 'react'
import { useNavigate } from 'react-router'
import { AuthHeader } from './AuthHeader'
import { takeOAuthNext } from './oauthNext'
import { useSession } from './session'
import styles from './AuthPage.module.css'
import { HaruLoader } from '@/shared/ui'

/**
 * 구글 로그인 성공 뒤 서버가 보내는 화면 (/oauth/callback).
 *
 * 서버는 Refresh 쿠키만 주고 토큰을 주소에 붙이지 않는다. 앱이 뜰 때 하는 재발급(startAuth)이 그 쿠키로 Access Token을 받으므로, 여기서는
 * 그 결과를 기다렸다가 구글로 떠나기 전 주소로 간다. 재발급이 실패하면(쿠키 없음 등) 로그인 화면으로 돌려보낸다.
 */
export function OAuthCallbackPage() {
  const status = useSession((state) => state.status)
  const navigate = useNavigate()
  // 개발 모드(StrictMode)는 effect를 두 번 돌린다. 돌아갈 주소는 꺼내면 지워지므로 한 번만 꺼낸다.
  const done = useRef(false)

  useEffect(() => {
    if (done.current || status === 'unknown') return
    done.current = true
    navigate(status === 'authenticated' ? takeOAuthNext() : '/login?error=OAUTH_FAILED', {
      replace: true,
    })
  }, [status, navigate])

  return (
    <main className={styles.page}>
      <section className={styles.card} aria-labelledby="oauth-callback-title">
        <AuthHeader />
        <div className={styles.body}>
          <h1 id="oauth-callback-title" className={styles.lead}>
            <HaruLoader label="로그인하는 중" />
          </h1>
        </div>
      </section>
    </main>
  )
}
