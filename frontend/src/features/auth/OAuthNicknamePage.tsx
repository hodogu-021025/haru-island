import { useId, useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { AuthHeader } from './AuthHeader'
import { NicknameField } from './NicknameField'
import { safeNextPath } from './nextPath'
import { peekOAuthNext, takeOAuthNext } from './oauthNext'
import { showSuspendedNotice, signUpWithGoogle, useSession } from './session'
import styles from './AuthPage.module.css'

/**
 * 구글 첫 로그인 뒤 닉네임을 정하는 화면 (/oauth/nickname, specs/auth.md "구글 가입").
 *
 * 구글 계정은 서버가 가입 티켓 쿠키로 알고 있어서 닉네임만 보낸다. 가입하면 바로 로그인되고 구글로 떠나기 전 주소로 간다.
 * 티켓은 10분 뒤 만료되고, 그러면 로그인 화면에서 구글 로그인부터 다시 한다.
 *
 * "이미 이메일로 가입했다면" 안내는 항상 보여 준다. 같은 이메일의 계정이 있을 때만 보여 주면 가입 여부가 드러난다.
 */
export function OAuthNicknamePage() {
  const status = useSession((state) => state.status)
  const navigate = useNavigate()
  const nicknameId = useId()
  const [nickname, setNickname] = useState('')
  const [nicknameError, setNicknameError] = useState<string | undefined>()
  const [formError, setFormError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  // 이미 로그인돼 있으면 가입할 것이 없다. 적어 둔 주소가 남아 있으면 그리로, 없으면 섬으로. 그리는 중에는 저장소를 보기만 한다.
  if (status === 'authenticated' && !submitting)
    return <Navigate to={safeNextPath(peekOAuthNext())} replace />

  const change = (value: string) => {
    setNickname(value)
    setNicknameError(undefined)
    setFormError(null)
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setSubmitting(true)
    setNicknameError(undefined)
    setFormError(null)
    try {
      await signUpWithGoogle(nickname)
      navigate(takeOAuthNext(), { replace: true })
    } catch (error) {
      const apiError = getApiError(error)
      const status = getHttpStatus(error)
      // 이 화면에서 더 할 수 없는 오류는 구글 로그인이 실패했을 때처럼 로그인 화면에 안내한다.
      // 정지는 서버 문구에 기한이 있으므로 그 문구를 안내로 넘긴다 (쿼리의 코드만으로는 기한을 알 수 없다).
      if (apiError?.code === 'OAUTH_SIGNUP_EXPIRED' || apiError?.code === 'ACCOUNT_SUSPENDED') {
        if (apiError.code === 'ACCOUNT_SUSPENDED') showSuspendedNotice(apiError.message)
        navigate(`/login?error=${apiError.code}`, { replace: true })
        return
      }
      if (apiError?.code === 'DUPLICATE_NICKNAME') setNicknameError(apiError.message)
      else if (status === 400 && apiError?.fieldErrors?.length)
        setNicknameError(apiError.fieldErrors[0]?.message)
      else if ((status === 401 || status === 403) && apiError) setFormError(apiError.message)
      else setFormError('잠시 후 다시 시도해 주세요.')
      setSubmitting(false)
    }
  }

  return (
    <main className={styles.page}>
      <section className={styles.card} aria-labelledby="oauth-nickname-title">
        <AuthHeader />
        <div className={styles.body}>
          <h1 id="oauth-nickname-title" className={styles.lead}>
            하루섬에서 쓸 닉네임을 정해 주세요
          </h1>

          <form className={styles.form} onSubmit={submit} noValidate>
            <NicknameField
              id={nicknameId}
              value={nickname}
              onChange={change}
              serverError={nicknameError}
            />
            {formError && (
              <p className={styles.formError} role="alert">
                {formError}
              </p>
            )}
            <button type="submit" className={styles.submit} disabled={submitting}>
              {submitting ? (
                <HaruLoader size="inline" tone="onColor" label="가입하는 중" />
              ) : (
                '시작하기'
              )}
            </button>
          </form>

          <p className={styles.info}>
            이미 이메일로 가입했다면, <Link to="/login">이메일로 로그인</Link>한 뒤 설정에서 구글
            계정을 연결하세요.
          </p>
        </div>
      </section>
    </main>
  )
}
