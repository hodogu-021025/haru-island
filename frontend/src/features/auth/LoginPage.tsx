import { useId, useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { AuthHeader } from './AuthHeader'
import { GoogleButton } from './GoogleButton'
import { IconInput } from './IconInput'
import { MailIcon } from './icons'
import { safeNextPath } from './nextPath'
import { PasswordInput } from './PasswordInput'
import { usePreloadWorld } from './usePreloadWorld'
import { clearNotice, signInWithPassword, useSession } from './session'
import styles from './AuthPage.module.css'

const TRY_LATER = '잠시 후 다시 시도해 주세요.'

/** 로그인 실패 안내 (specs/auth.md "에러와 프론트 동작"). 서버 문구가 있으면 그대로 보여 준다. */
function loginErrorMessage(error: unknown): string {
  const status = getHttpStatus(error)
  const apiError = getApiError(error)
  if (status === 401 || status === 403) return apiError?.message ?? '로그인하지 못했어요.'
  if (status === 400) return '이메일과 비밀번호를 확인해 주세요.'
  return TRY_LATER // 429(5번 틀림·호출 한도), 500, 네트워크 오류
}

/**
 * 로그인 화면 (/login). 로그인하면 ?next= 주소(없으면 섬)로 간다.
 *
 * 입력은 비어 있는지만 본다 (명세: 로그인은 형식·길이를 400으로 거부하지 않고 401로 답한다). 가입 규칙(8자 이상 등)을 걸지 않는다.
 */
export function LoginPage() {
  const status = useSession((state) => state.status)
  usePreloadWorld()
  const notice = useSession((state) => state.notice)
  const [searchParams] = useSearchParams()
  const next = safeNextPath(searchParams.get('next'))
  const navigate = useNavigate()
  const emailId = useId()
  const passwordId = useId()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  if (status === 'authenticated' && !submitting) return <Navigate to={next} replace />

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (!email.trim() || !password) {
      setError('이메일과 비밀번호를 입력해 주세요.')
      return
    }
    setSubmitting(true)
    setError(null)
    // 지난 로그인이 끝난 까닭(정지·만료) 안내는 새로 시도하면 지운다. 실패하면 그 까닭이 아래 오류 문구로 다시 나온다.
    clearNotice()
    try {
      await signInWithPassword(email, password)
      navigate(next, { replace: true })
    } catch (e) {
      setError(loginErrorMessage(e))
      setSubmitting(false)
    }
  }

  return (
    <main className={styles.page}>
      <section className={styles.card} aria-labelledby="login-title">
        <AuthHeader />
        <div className={styles.body}>
          <h1 id="login-title" className={styles.srOnly}>
            하루섬에 로그인
          </h1>

          {notice && (
            <p className={styles.notice} role="status">
              {notice.message}
            </p>
          )}

          <form className={styles.form} onSubmit={submit} noValidate>
            <div className={styles.field}>
              <label htmlFor={emailId} className={styles.srOnly}>
                이메일
              </label>
              <IconInput
                id={emailId}
                icon={<MailIcon />}
                placeholder="이메일"
                type="email"
                autoComplete="email"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
              />
            </div>
            <div className={styles.field}>
              <label htmlFor={passwordId} className={styles.srOnly}>
                비밀번호
              </label>
              <PasswordInput
                id={passwordId}
                placeholder="비밀번호"
                autoComplete="current-password"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
              />
            </div>
            {error && (
              <p className={styles.formError} role="alert">
                {error}
              </p>
            )}
            <button
              type="submit"
              className={styles.submit}
              disabled={submitting || status === 'unknown'}
            >
              {submitting ? '로그인하는 중…' : '로그인'}
            </button>
          </form>

          <p className={styles.switch}>
            아직 계정이 없나요?{' '}
            <Link to={`/signup${next === '/' ? '' : `?next=${encodeURIComponent(next)}`}`}>
              가입하기
            </Link>
          </p>
          <hr className={styles.divider} />
          <GoogleButton label="Google 계정으로 로그인" />
        </div>
      </section>
    </main>
  )
}
