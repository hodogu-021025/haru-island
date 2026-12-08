import { useEffect, useId, useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { checkNickname, signup } from './api'
import { AuthHeader } from './AuthHeader'
import { GoogleButton } from './GoogleButton'
import { IconInput } from './IconInput'
import { MailIcon, UserIcon } from './icons'
import { safeNextPath } from './nextPath'
import { PasswordInput } from './PasswordInput'
import { usePreloadWorld } from './usePreloadWorld'
import { signInWithPassword, useSession } from './session'
import styles from './AuthPage.module.css'

type Field = 'email' | 'password' | 'nickname'
type FieldErrors = Partial<Record<Field, string>>

/** 닉네임 확인 결과. 확인하지 않았거나 확인 중이면 idle이라 아무것도 보여 주지 않는다. */
type NicknameState =
  | { kind: 'idle' }
  | { kind: 'available' }
  | { kind: 'taken' }
  | { kind: 'invalid'; message: string }

/** 어느 닉네임을 확인한 결과인지 함께 둔다. 입력이 바뀌면 지난 결과는 저절로 안 보인다. */
type NicknameCheck = { value: string; result: NicknameState }

const IDLE: NicknameState = { kind: 'idle' }

/** 입력이 멈추고 이만큼 지나야 닉네임을 확인한다. 로그인 없는 API는 IP당 1분 20회라 글자마다 부르면 금방 막힌다. */
const NICKNAME_CHECK_DELAY_MS = 500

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
  const [nicknameCheck, setNicknameCheck] = useState<NicknameCheck | null>(null)
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const trimmedNickname = nickname.trim()
  const nicknameState = nicknameCheck?.value === trimmedNickname ? nicknameCheck.result : IDLE

  useEffect(() => {
    const value = trimmedNickname
    if (value.length < 2) return
    let cancelled = false
    const timer = setTimeout(() => {
      checkNickname(value)
        .then((available) => {
          if (!cancelled)
            setNicknameCheck({ value, result: { kind: available ? 'available' : 'taken' } })
        })
        .catch((error: unknown) => {
          if (cancelled) return
          const message = getApiError(error)?.fieldErrors?.[0]?.message
          // 형식이 틀리면 서버 문구로 알려 준다. 429·네트워크 오류는 안내만 못 하는 것이라 조용히 넘기고 가입 때 다시 확인한다.
          setNicknameCheck({ value, result: message ? { kind: 'invalid', message } : IDLE })
        })
    }, NICKNAME_CHECK_DELAY_MS)
    return () => {
      cancelled = true
      clearTimeout(timer)
    }
  }, [trimmedNickname])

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

  const nicknameMessage =
    fieldErrors.nickname ??
    (nicknameState.kind === 'taken'
      ? '이미 사용 중인 닉네임입니다'
      : nicknameState.kind === 'invalid'
        ? nicknameState.message
        : undefined)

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
                placeholder="비밀번호"
                autoComplete="new-password"
                value={password}
                onChange={(event) => change('password', event.target.value)}
                aria-invalid={fieldErrors.password ? true : undefined}
                aria-describedby={`${passwordId}-hint`}
              />
              {fieldErrors.password ? (
                <p id={`${passwordId}-hint`} className={styles.fieldError}>
                  {fieldErrors.password}
                </p>
              ) : (
                <p id={`${passwordId}-hint`} className={styles.hint}>
                  8~64자
                </p>
              )}
            </div>

            <div className={styles.field}>
              <label htmlFor={nicknameId} className={styles.srOnly}>
                닉네임
              </label>
              <IconInput
                id={nicknameId}
                icon={<UserIcon />}
                placeholder="닉네임"
                autoComplete="nickname"
                value={nickname}
                onChange={(event) => change('nickname', event.target.value)}
                aria-invalid={nicknameMessage ? true : undefined}
                aria-describedby={`${nicknameId}-hint`}
              />
              {nicknameMessage ? (
                <p id={`${nicknameId}-hint`} className={styles.fieldError}>
                  {nicknameMessage}
                </p>
              ) : nicknameState.kind === 'available' ? (
                <p id={`${nicknameId}-hint`} className={styles.ok}>
                  사용할 수 있는 닉네임이에요
                </p>
              ) : (
                <p id={`${nicknameId}-hint`} className={styles.hint}>
                  2~12자, 한글·영문·숫자
                </p>
              )}
            </div>

            {formError && (
              <p className={styles.formError} role="alert">
                {formError}
              </p>
            )}
            <button type="submit" className={styles.submit} disabled={submitting}>
              {submitting ? '가입하는 중…' : '가입하기'}
            </button>
          </form>

          <p className={styles.switch}>
            이미 계정이 있나요?{' '}
            <Link to={`/login${next === '/' ? '' : `?next=${encodeURIComponent(next)}`}`}>
              로그인
            </Link>
          </p>
          <hr className={styles.divider} />
          <GoogleButton label="Google 계정으로 가입" />
        </div>
      </section>
    </main>
  )
}
