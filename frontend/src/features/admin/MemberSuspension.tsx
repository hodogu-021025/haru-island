import { useId, useState, type FormEvent } from 'react'
import { getApiError } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { SUSPENSION_REASON_MAX_LENGTH, type AdminMemberDetail } from './api'
import { useSuspendMember, useUnsuspendMember } from './queries'
import styles from './AdminPage.module.css'

/** 정지 기간 선택지. 값은 일수이고 빈 문자열은 기한 없는 정지다. */
const PERIODS = [
  { value: '1', label: '1일' },
  { value: '3', label: '3일' },
  { value: '7', label: '7일' },
  { value: '30', label: '30일' },
  { value: '', label: '기한 없음' },
] as const

const DEFAULT_PERIOD = '7'

/** 실패 문구. 서버가 준 문구(관리자 계정, 탈퇴한 회원, 입력 오류)를 먼저 쓴다. */
function failureText(error: unknown, fallback: string): string {
  return getApiError(error)?.message ?? fallback
}

type MemberSuspensionProps = {
  member: AdminMemberDetail
}

/**
 * 회원 상세의 정지·해제 (specs/admin.md "정지"). 정지하면 그 회원은 바로 로그아웃되고 섬 연결이 끊긴다.
 * 관리자 계정과 탈퇴한 회원은 서버가 막으므로 안내만 보여 준다.
 */
export function MemberSuspension({ member }: MemberSuspensionProps) {
  const suspend = useSuspendMember(member.id)
  const unsuspend = useUnsuspendMember(member.id)
  const [period, setPeriod] = useState<string>(DEFAULT_PERIOD)
  const [reason, setReason] = useState('')
  const [done, setDone] = useState<string | null>(null)
  const periodId = useId()
  const reasonId = useId()

  if (member.status === 'WITHDRAWN') {
    return <p className={styles.hint}>탈퇴한 회원은 정지할 수 없어요.</p>
  }
  if (member.role === 'ADMIN') {
    return <p className={styles.hint}>관리자 계정은 정지할 수 없어요.</p>
  }

  const suspended = member.status === 'SUSPENDED'
  const busy = suspend.isPending || unsuspend.isPending
  const trimmed = reason.trim()

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (!trimmed || busy) return
    const days = period === '' ? null : Number(period)
    setDone(null)
    unsuspend.reset()
    suspend.mutate(
      { days, reason: trimmed },
      {
        onSuccess: () => {
          setReason('')
          setDone(days === null ? '기한 없이 정지했어요.' : `${days}일 정지했어요.`)
        },
      },
    )
  }

  const lift = () => {
    if (busy) return
    setDone(null)
    suspend.reset()
    unsuspend.mutate(undefined, { onSuccess: () => setDone('정지를 풀었어요.') })
  }

  return (
    <div className={styles.suspension}>
      <p className={styles.hint}>
        정지하면 그 회원은 바로 로그아웃되고 섬에서 나가게 돼요. 사유는 조치 이력에 남아요.
      </p>
      <form className={styles.filters} onSubmit={submit}>
        <label htmlFor={periodId} className={styles.field}>
          기간
          <select
            id={periodId}
            value={period}
            onChange={(event) => setPeriod(event.target.value)}
            disabled={busy}
          >
            {PERIODS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
        <label htmlFor={reasonId} className={`${styles.field} ${styles.grow}`}>
          사유
          <input
            id={reasonId}
            type="text"
            value={reason}
            maxLength={SUSPENSION_REASON_MAX_LENGTH}
            placeholder="예: 채팅 욕설 반복"
            onChange={(event) => setReason(event.target.value)}
            disabled={busy}
          />
        </label>
        <button
          type="submit"
          className={styles.dangerButton}
          disabled={!trimmed || busy}
          aria-busy={suspend.isPending}
        >
          {suspend.isPending ? (
            <HaruLoader size="inline" tone="onColor" label="정지하는 중" />
          ) : suspended ? (
            '정지 기한 바꾸기'
          ) : (
            '정지'
          )}
        </button>
        {suspended && (
          <button
            type="button"
            className={styles.button}
            onClick={lift}
            disabled={busy}
            aria-busy={unsuspend.isPending}
          >
            {unsuspend.isPending ? <HaruLoader size="inline" label="푸는 중" /> : '정지 해제'}
          </button>
        )}
      </form>
      {suspend.isError && (
        <p className={styles.errorText} role="alert">
          {failureText(suspend.error, '정지하지 못했어요. 잠시 뒤 다시 시도해 주세요.')}
        </p>
      )}
      {unsuspend.isError && (
        <p className={styles.errorText} role="alert">
          {failureText(unsuspend.error, '정지를 풀지 못했어요. 잠시 뒤 다시 시도해 주세요.')}
        </p>
      )}
      <p className={styles.successText} role="status">
        {done}
      </p>
    </div>
  )
}
