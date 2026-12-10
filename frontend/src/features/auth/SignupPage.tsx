import { useId, useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { signup } from './api'
import { AuthHeader } from './AuthHeader'
import { GoogleButton } from './GoogleButton'
import { IconInput } from './IconInput'
import { MailIcon } from './icons'
import { NicknameField } from './NicknameField'
import { safeNextPath } from './nextPath'
import { PasswordInput } from './PasswordInput'
import { usePreloadWorld } from './usePreloadWorld'
import { signInWithPassword, useSession } from './session'
import styles from './AuthPage.module.css'

type Field = 'email' | 'password' | 'nickname'
type FieldErrors = Partial<Record<Field, string>>

const FIELDS: readonly Field[] = ['email', 'password', 'nickname']

function isField(value: string): value is Field {
  return (FIELDS as readonly string[]).includes(value)
}

/**
 * 가입 화면 (/signup). 가입은 토큰을 주지 않아서, 가입에 성공하면 같은 이메일·비밀번호로 이어서 로그인하고 섬으로 간다 (specs/auth.md "회원가입").
 *
 * 입력 규칙은 서버가 판단하고, 틀리면 서버 문구(fieldErrors)를 그 입력칸 아래에 보여 준다. 닉네임은 입력하는 동안 중복 확인 API로 미리 알려
 * 주지만 안내용일 뿐이다: 확인 뒤 다른 사람이 가져가면 가입이 409로 답한다.
 */
export function SignupPage() {
  const status = useSession((state) => state.status)
  usePreloadWorld()
  const [searchParams] = useSearchParams()
  const next = safeNextPath(searchParams.get('next'))
  const navigate = useNavigate()
  const emailId = useId()
  const passwordId = useId()
  const nicknameId = useId()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [nickname, setNickname] = useState('')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  if (status === 'authenticated' && !submitting) return <Navigate to={next} replace />

  const change = (field: Field, value: string) => {
    if (field === 'email') setEmail(value)
    if (field === 'password') setPassword(value)
    if (field === 'nickname') setNickname(value)
    setFieldErrors((errors) => ({ ...errors, [field]: undefined }))
    setFormError(null)
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setSubmitting(true)
    setFieldErrors({})
    setFormError(null)
    try {
      await signup({ email, password, nickname })
    } catch (error) {
      const apiError = getApiError(error)
      const status = getHttpStatus(error)
      if (apiError?.code === 'DUPLICATE_EMAIL') setFieldErrors({ email: apiError.message })
      else if (apiError?.code === 'DUPLICATE_NICKNAME')
        setFieldErrors({ nickname: apiError.message })
      else if (status === 400 && apiError?.fieldErrors?.length) {
        const errors: FieldErrors = {}
        for (const item of apiError.fieldErrors) {
          if (isField(item.field)) errors[item.field] ??= item.message
        }
        setFieldErrors(errors)
        // 어느 입력칸에도 붙일 수 없는 오류만 왔으면 아무 안내 없이 끝나지 않게 서버 문구를 폼 아래에 보여 준다.
        if (Object.keys(errors).length === 0) setFormError(apiError.message)
      } else setFormError('잠시 후 다시 시도해 주세요.')
      setSubmitting(false)
      return
    }
    try {
      await signInWithPassword(email, password)
      navigate(next, { replace: true })
    } catch {
      // 가입은 됐는데 로그인만 실패함 (드묾): 로그인 화면으로 보내 다시 시도하게 한다. 돌아갈 주소(next)는 그대로 넘긴다.
      navigate(next === '/' ? '/login' : `/login?next=${encodeURIComponent(next)}`, {
        replace: true,
      })
    }
  }

  return (
    <main className={styles.page}>
      <section className={styles.card} aria-labelledby="signup-title">
        <AuthHeader />
        <div className={styles.body}>
          <h1 id="signup-title" className={styles.srOnly}>
            하루섬 가입
          </h1>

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
                onChange={(event) => change('email', event.target.value)}
                aria-invalid={fieldErrors.email ? true : undefined}
                aria-describedby={fieldErrors.email ? `${emailId}-error` : undefined}
              />
              {fieldErrors.email && (
                <p id={`${emailId}-error`} className={styles.fieldError}>
                  {fieldErrors.email}
                </p>
              )}
            </div>

            <div className={styles.field}>
              <label htmlFor={passwordId} className={styles.srOnly}>
                비밀번호
              </label>
              <PasswordInput
                id={passwordId}
                placeholder="비밀번호 (8~20자)"
                autoComplete="new-password"
                value={password}
                onChange={(event) => change('password', event.target.value)}
                aria-invalid={fieldErrors.password ? true : undefined}
                aria-describedby={fieldErrors.password ? `${passwordId}-hint` : undefined}
              />
              {fieldErrors.password && (
                <p id={`${passwordId}-hint`} className={styles.fieldError}>
                  {fieldErrors.password}
                </p>
              )}
            </div>

            <NicknameField
              id={nicknameId}
              value={nickname}
              onChange={(value) => change('nickname', value)}
              serverError={fieldErrors.nickname}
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
                '가입하기'
              )}
            </button>
          </form>

          <p className={styles.switch}>
            이미 계정이 있나요?{' '}
            <Link to={`/login${next === '/' ? '' : `?next=${encodeURIComponent(next)}`}`}>
              로그인
            </Link>
          </p>
          <hr className={styles.divider} />
          <GoogleButton label="Google 계정으로 가입" next={next} />
        </div>
      </section>
    </main>
  )
}
