import { useEffect, useState } from 'react'
import { getApiError } from '@/shared/api'
import { checkNickname } from './api'
import { IconInput } from './IconInput'
import { UserIcon } from './icons'
import styles from './AuthPage.module.css'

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

/** 입력하는 동안 닉네임 중복 확인 API로 미리 알려 준다. 안내용일 뿐이라 가입이 409를 줄 수 있다. */
function useNicknameCheck(nickname: string): NicknameState {
  const [check, setCheck] = useState<NicknameCheck | null>(null)
  const trimmed = nickname.trim()

  useEffect(() => {
    const value = trimmed
    if (value.length < 2) return
    let cancelled = false
    const timer = setTimeout(() => {
      checkNickname(value)
        .then((available) => {
          if (!cancelled) setCheck({ value, result: { kind: available ? 'available' : 'taken' } })
        })
        .catch((error: unknown) => {
          if (cancelled) return
          const message = getApiError(error)?.fieldErrors?.[0]?.message
          // 형식이 틀리면 서버 문구로 알려 준다. 429·네트워크 오류는 안내만 못 하는 것이라 조용히 넘기고 가입 때 다시 확인한다.
          setCheck({ value, result: message ? { kind: 'invalid', message } : IDLE })
        })
    }, NICKNAME_CHECK_DELAY_MS)
    return () => {
      cancelled = true
      clearTimeout(timer)
    }
  }, [trimmed])

  return check?.value === trimmed ? check.result : IDLE
}

type NicknameFieldProps = {
  id: string
  value: string
  onChange: (value: string) => void
  /** 가입 API가 준 닉네임 오류 (409·400). 있으면 확인 결과보다 먼저 보여 준다. */
  serverError?: string
}

/** 닉네임 입력칸(빈 칸에 규칙)과 그 아래 확인 결과(사용 가능, 이미 사용 중, 형식 오류). 이메일 가입과 구글 가입이 함께 쓴다. */
export function NicknameField({ id, value, onChange, serverError }: NicknameFieldProps) {
  const state = useNicknameCheck(value)
  const message =
    serverError ??
    (state.kind === 'taken'
      ? '이미 사용 중인 닉네임입니다'
      : state.kind === 'invalid'
        ? state.message
        : undefined)

  return (
    <div className={styles.field}>
      <label htmlFor={id} className={styles.srOnly}>
        닉네임
      </label>
      <IconInput
        id={id}
        icon={<UserIcon />}
        placeholder="닉네임 (2~12자, 한글·영문·숫자)"
        autoComplete="nickname"
        value={value}
        onChange={(event) => onChange(event.target.value)}
        aria-invalid={message ? true : undefined}
        aria-describedby={message || state.kind === 'available' ? `${id}-hint` : undefined}
      />
      {message ? (
        <p id={`${id}-hint`} className={styles.fieldError}>
          {message}
        </p>
      ) : (
        state.kind === 'available' && (
          <p id={`${id}-hint`} className={styles.ok}>
            사용할 수 있는 닉네임이에요
          </p>
        )
      )}
    </div>
  )
}
