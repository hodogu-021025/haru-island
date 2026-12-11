import { useId, useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { AuthHeader } from './AuthHeader'
import { GoogleButton } from './GoogleButton'
import { IconInput } from './IconInput'
import { MailIcon } from './icons'
import { safeNextPath } from './nextPath'
import { peekOAuthNext } from './oauthNext'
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
 * 구글 로그인에서 돌아온 실패 안내 (?error=, specs/errors.md "구글 로그인 콜백의 에러"). 쿼리에는 코드만 오므로 문구는 여기서 정한다.
 * 정지 기한은 쿼리에 없어서 기한 없이 안내한다. 주소에서 온 값으로 찾으므로 Map을 쓴다(객체면 ?error=__proto__ 같은 값이 기본
 * 속성을 찾아 화면이 깨진다).
 */
const OAUTH_ERRORS = new Map<string, string>([
  ['OAUTH_FAILED', '구글 로그인에 실패했어요. 다시 시도해 주세요.'],
  ['OAUTH_SIGNUP_EXPIRED', '가입 시간이 지났어요. 다시 구글로 로그인해 주세요.'],
  ['ACCOUNT_SUSPENDED', '이용이 정지된 계정입니다'],
  ['TOO_MANY_REQUESTS', '구글 로그인을 너무 자주 시도했어요. 잠시 후 다시 시도해 주세요.'],
])

/**
 * 로그인 화면 (/login). 로그인하면 ?next= 주소(없으면 섬)로 간다.
 *
 * 입력은 비어 있는지만 본다 (명세: 로그인은 형식·길이를 400으로 거부하지 않고 401로 답한다). 가입 규칙(8자 이상 등)을 걸지 않는다.
 */
export function LoginPage() {
  const status = useSession((state) => state.status)
  usePreloadWorld()
  const notice = useSession((state) => state.notice)
  const [searchParams, setSearchParams] = useSearchParams()
  const oauthError = OAUTH_ERRORS.get(searchParams.get('error') ?? '')
  // 구글 로그인이 실패해 돌아오면 서버는 ?next=를 모른다. 떠나기 전에 적어 둔 주소로 이어 간다.
  const next = safeNextPath(searchParams.get('next') ?? (oauthError ? peekOAuthNext() : null))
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
    // 지난 로그인이 끝난 까닭(정지·만료·구글 실패) 안내는 새로 시도하면 지운다. 실패하면 그 까닭이 아래 오류 문구로 다시 나온다.
    clearNotice()
    if (oauthError) {
      setSearchParams(
        (params) => {
          params.delete('error')
          // 적어 둔 주소로 이어 가던 것을 주소에 옮겨, 이번 로그인이 실패해도 다음 시도가 같은 곳으로 간다.
          if (next !== '/') params.set('next', next)
          return params
        },
        { replace: true },
      )
    }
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

          {/* 이 화면 안에서 받은 안내(정지 기한 등)가 쿼리의 코드보다 자세하므로 먼저 보여 준다 */}
          {(notice ?? oauthError) && (
            <p className={styles.notice} role="status">
              {notice?.message ?? oauthError}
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
              {submitting ? (
                <HaruLoader size="inline" tone="onColor" label="로그인하는 중" />
              ) : (
                '로그인'
              )}
            </button>
          </form>

          <p className={styles.switch}>
            아직 계정이 없나요?{' '}
            <Link to={`/signup${next === '/' ? '' : `?next=${encodeURIComponent(next)}`}`}>
              가입하기
            </Link>
          </p>
          <hr className={styles.divider} />
          <GoogleButton label="Google 계정으로 로그인" next={next} />
        </div>
      </section>
    </main>
  )
}
