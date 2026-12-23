import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { createPortal } from 'react-dom'
import { getApiError } from '@/shared/api'
import { useDialogFocus } from '@/shared/lib'
import { REPORT_DESCRIPTION_MAX_LENGTH, type ReportReason, type ReportTargetType } from './api'
import { useCreateReport } from './queries'
import styles from './ReportDialog.module.css'

/** 신고할 대상. */
export type ReportTarget = {
  type: ReportTargetType
  /** 회원 신고면 회원 id, 메시지 신고면 메시지 id */
  id: number
  /** 창에 보여 줄 글. 회원이면 닉네임, 메시지면 "닉네임: 내용" */
  label: string
}

/** 화면에 보이는 사유 이름 (specs/admin.md "신고 사유"). */
const REASONS: { value: ReportReason; label: string }[] = [
  { value: 'ABUSE', label: '욕설·비방' },
  { value: 'SPAM', label: '도배·광고' },
  { value: 'SEXUAL', label: '음란물' },
  { value: 'IMPERSONATION', label: '사칭' },
  { value: 'ETC', label: '기타' },
]
const FAILED = '신고하지 못했습니다. 잠시 뒤에 다시 해 주세요'

/** 서버가 준 안내를 그대로 보여 준다 (이미 신고했습니다 등). 응답이 없으면(네트워크 오류) 기본 안내. */
function failMessage(error: unknown): string {
  const apiError = getApiError(error)
  return apiError?.fieldErrors?.[0]?.message ?? apiError?.message ?? FAILED
}

/**
 * 신고 창 (specs/admin.md "신고"). 사유를 고르고 설명을 적어 보낸다. 대상은 사용자와 전체 채팅 메시지뿐이다.
 * 근접 말풍선과 귓속말은 서버에 저장하지 않아 신고할 수 없다.
 *
 * 열 때만 그린다: {target !== null && <ReportDialog target={target} onClose={...} />}
 *
 * - 신고는 넣기만 하고 고치거나 취소할 수 없다. 보낸 뒤에는 "신고했습니다"만 보여 주고 닫게 한다.
 * - 같은 대상을 다시 신고하면 서버가 "이미 신고했습니다"로 거부한다 (409). 그 안내를 그대로 보여 준다.
 * - 3D 화면 위에 뜨므로 role="dialog"와 aria-modal을 단다. 떠 있는 동안 아바타가 움직이지 않는다 (CONVENTIONS "3D 연동 지점").
 * - 채팅창 안에서 열리지만 화면 전체를 덮어야 해서 body에 그린다 (createPortal).
 *
 * @param target 신고할 대상
 * @param onClose 닫기. 바깥을 누르거나 Esc를 눌러도 부른다
 */
export function ReportDialog({ target, onClose }: { target: ReportTarget; onClose: () => void }) {
  const panelRef = useRef<HTMLDivElement>(null)
  const headingId = useId()
  const hintId = useId()
  const report = useCreateReport()
  const [reason, setReason] = useState<ReportReason | null>(null)
  const [description, setDescription] = useState('')
  useDialogFocus(panelRef)

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (reason === null || report.isPending) return
    const text = description.trim()
    report.mutate({
      targetType: target.type,
      targetId: target.id,
      reason,
      description: text === '' ? undefined : text,
    })
  }

  return createPortal(
    <div className={styles.backdrop} onClick={onClose}>
      <div
        ref={panelRef}
        className={styles.panel}
        role="dialog"
        aria-modal="true"
        aria-labelledby={headingId}
        tabIndex={-1}
        onClick={(event) => event.stopPropagation()}
      >
        <h2 id={headingId} className={styles.title}>
          {target.type === 'USER' ? '사용자 신고' : '메시지 신고'}
        </h2>
        <p className={styles.target}>{target.label}</p>
        {report.isSuccess ? (
          <>
            <p className={styles.done}>신고했습니다. 관리자가 확인합니다.</p>
            <div className={styles.actions}>
              <button type="button" className={styles.primaryButton} onClick={onClose}>
                닫기
              </button>
            </div>
          </>
        ) : (
          <form className={styles.form} onSubmit={submit}>
            <fieldset className={styles.reasons}>
              <legend className={styles.legend}>사유</legend>
              {REASONS.map((item) => (
                <label key={item.value} className={styles.reason}>
                  <input
                    type="radio"
                    name="reason"
                    value={item.value}
                    checked={reason === item.value}
                    onChange={() => setReason(item.value)}
                  />
                  {item.label}
                </label>
              ))}
            </fieldset>
            <label className={styles.field}>
              <span className={styles.legend}>설명 (선택)</span>
              <textarea
                className={styles.textarea}
                value={description}
                onChange={(event) => setDescription(event.target.value)}
                maxLength={REPORT_DESCRIPTION_MAX_LENGTH}
                rows={3}
                placeholder="무슨 일이 있었는지 적어 주세요"
                aria-describedby={target.type === 'USER' ? hintId : undefined}
              />
            </label>
            {target.type === 'USER' && (
              <p id={hintId} className={styles.hint}>
                [근처] 채팅은 저장되지 않아요. 그 일로 신고한다면 언제 어떤 말을 들었는지 적어
                주세요.
              </p>
            )}
            {report.isError && (
              <p className={styles.error} role="alert">
                {failMessage(report.error)}
              </p>
            )}
            <div className={styles.actions}>
              <button type="button" className={styles.secondaryButton} onClick={onClose}>
                취소
              </button>
              <button
                type="submit"
                className={styles.dangerButton}
                disabled={reason === null || report.isPending}
              >
                {report.isPending ? '보내는 중…' : '신고하기'}
              </button>
            </div>
          </form>
        )}
      </div>
    </div>,
    document.body,
  )
}
