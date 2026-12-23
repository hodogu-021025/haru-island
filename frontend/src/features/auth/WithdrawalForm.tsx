import { useId, useState, type FormEvent } from 'react'
import { getApiError } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import type { WithdrawalPreview } from './api'
import { PasswordInput } from './PasswordInput'
import { useWithdrawalPreview } from './queries'
import { AccountChangedError, withdrawNow } from './session'
import styles from './MyInfoDialog.module.css'

const COUNT = new Intl.NumberFormat('ko-KR')

/** 탈퇴 실패 안내. invalid는 비밀번호 입력칸을 틀린 것으로 표시할지. */
type Failure = { message: string; invalid: boolean }

const EMPTY_PASSWORD: Failure = { message: '비밀번호를 입력해 주세요.', invalid: true }

/** 탈퇴 실패 안내 (specs/auth.md "에러와 프론트 동작"). */
function withdrawalFailure(error: unknown): Failure {
  if (error instanceof AccountChangedError) {
    return {
      message: '다른 탭에서 다른 계정으로 로그인했어요. 위의 내용을 다시 확인해 주세요.',
      invalid: false,
    }
  }
  const apiError = getApiError(error)
  switch (apiError?.code) {
    case 'REAUTH_FAILED':
      return { message: apiError.message, invalid: true }
    case 'INVALID_INPUT':
      return { message: apiError.fieldErrors?.[0]?.message ?? apiError.message, invalid: true }
    case 'ADMIN_WITHDRAWAL_FORBIDDEN':
      return { message: apiError.message, invalid: false }
    case 'TOO_MANY_REQUESTS':
      return { message: '너무 여러 번 시도했어요. 15분 뒤에 다시 해 주세요.', invalid: false }
  }
  // 답을 받지 못했거나 서버 오류다. 탈퇴된 것이 확인됐으면 withdrawNow가 로그인 화면으로 보내므로, 여기 남아 있으면 다시 누르면 된다.
  return {
    message: '탈퇴됐는지 확인하지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요.',
    invalid: false,
  }
}

/**
 * 회원 탈퇴 (specs/auth.md "회원 탈퇴"). 사라지는 것을 서버의 실제 값으로 보여 준 뒤에만 비밀번호를 받는다.
 * 끝나면 로그인 상태가 풀려 로그인 화면으로 간다 (withdrawNow).
 */
export function WithdrawalForm({
  nickname,
  busy,
  onBusyChange,
  onCancel,
}: {
  /** 탈퇴할 계정. 다른 탭에서 계정이 바뀌었을 때 엉뚱한 계정을 탈퇴시키지 않게 화면에 적는다 */
  nickname: string
  /** 탈퇴 요청을 보내는 중인지. 그동안 창도 닫지 못하게 부르는 쪽이 갖는다 */
  busy: boolean
  onBusyChange: (busy: boolean) => void
  onCancel: () => void
}) {
  const passwordId = useId()
  const errorId = useId()
  const preview = useWithdrawalPreview()
  const [password, setPassword] = useState('')
  const [failure, setFailure] = useState<Failure | null>(null)

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (busy) return
    if (password === '') {
      setFailure(EMPTY_PASSWORD)
      return
    }
    onBusyChange(true)
    setFailure(null)
    try {
      await withdrawNow(password)
    } catch (e) {
      setFailure(withdrawalFailure(e))
      if (e instanceof AccountChangedError) setPassword('')
      onBusyChange(false)
    }
  }

  if (!preview.data) {
    return preview.isFetching ? (
      <div className={styles.body}>
        <HaruLoader label="사라지는 것을 확인하는 중" />
      </div>
    ) : (
      <div className={styles.body}>
        <p className={styles.error} role="alert">
          탈퇴하면 무엇이 사라지는지 불러오지 못했어요.
        </p>
        <div className={styles.actions}>
          <button type="button" className={styles.button} onClick={onCancel}>
            취소
          </button>
          <button type="button" className={styles.button} onClick={() => void preview.refetch()}>
            다시 시도
          </button>
        </div>
      </div>
    )
  }

  return (
    <div className={styles.body}>
      <p>
        <strong>{nickname}</strong> 계정을 탈퇴하면 아래 내용이 모두 사라지고 되돌릴 수 없어요.
      </p>
      <Losses preview={preview.data} />
      <p className={styles.muted}>
        다른 사람의 섬에 남긴 일정과 채팅은 &ldquo;탈퇴한 사용자&rdquo;로 남아요. 다시 가입할 수
        있지만 지금 기록과 이어지지 않아요.
      </p>
      <form className={styles.form} onSubmit={(event) => void submit(event)} noValidate>
        <div className={styles.field}>
          <label htmlFor={passwordId}>본인 확인을 위해 비밀번호를 입력해 주세요.</label>
          <PasswordInput
            id={passwordId}
            placeholder="비밀번호"
            autoComplete="current-password"
            value={password}
            onChange={(event) => {
              setPassword(event.target.value)
              setFailure(null)
            }}
            readOnly={busy}
            aria-invalid={failure?.invalid ?? false}
            aria-describedby={failure ? errorId : undefined}
          />
          <p className={styles.muted}>5번 틀리면 15분 동안 로그인도 할 수 없어요.</p>
        </div>
        {failure && (
          <p id={errorId} className={styles.error} role="alert">
            {failure.message}
          </p>
        )}
        <div className={styles.actions}>
          <button type="button" className={styles.button} onClick={onCancel} disabled={busy}>
            취소
          </button>
          <button
            type="submit"
            className={`${styles.button} ${styles.danger}`}
            // disabled로 끄면 초점을 잃어, 실패했을 때 처음부터 다시 옮겨 와야 한다. 두 번 보내는 것은 submit이 막는다.
            aria-disabled={busy || undefined}
          >
            {busy ? <HaruLoader size="inline" tone="onColor" label="탈퇴하는 중" /> : '탈퇴하기'}
          </button>
        </div>
      </form>
    </div>
  )
}

function Losses({ preview }: { preview: WithdrawalPreview }) {
  return (
    <ul className={styles.losses}>
      {preview.islandName !== null && (
        <li>
          내 섬 <strong>{preview.islandName}</strong>: 섬의 일정, 여행, 채팅이 함께 지워져요.
          {preview.islandMemberCount > 0 &&
            ` 섬원 ${COUNT.format(preview.islandMemberCount)}명은 섬에서 나가게 돼요.`}
        </li>
      )}
      {preview.balance > 0 && (
        <li>
          조개 <strong>{COUNT.format(preview.balance)}개</strong> (탈퇴한 뒤에는 환불받을 수 없어요)
        </li>
      )}
      <li>뽑거나 산 캐릭터, 펫, 테마</li>
      <li>하루 기록</li>
    </ul>
  )
}
