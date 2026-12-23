import { useEffect, useId, useRef } from 'react'
import { HaruLoader, WindowHeader, windowStyles } from '@/shared/ui'
import { useConfirmWarning, useMyWarnings } from './queries'
import styles from './MyWarningsDialog.module.css'

/** 받은 날. 예: 2026. 12. 16. (공지·문의 창과 같은 모양) */
const DATE = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium' })

/**
 * 받은 경고 창 (specs/admin.md "경고"). 지금까지 받은 경고를 받은 날·사유와 함께 최근 것부터 보여 준다.
 * 섬 화면 [메뉴]의 [받은 경고]로 연다. 붙이는 법: <MyWarningsDialog open={열었는지} onClose={닫기} />
 *
 * - 배너(WarningBanner)는 받았다는 것만 알리고, 그 [?]도 이 창을 연다. 경고가 쌓이면 정지되므로, 몇 번 받았고 왜 받았는지를
 *   여기서 본다.
 * - 위쪽에 받은 횟수와 자동 정지 기준("3번이 되면 7일 정지")을 적는다. 기준은 서버가 목록과 함께 준다 (서버 설정값이라
 *   화면에 숫자를 적어 두면 설정을 바꿀 때 어긋난다).
 * - 아직 확인하지 않은 경고는 까닭을 이 창에 보여 준 때에 확인한 것으로 서버에 알린다 (배너가 사라진다). 경고가 없어지지는 않는다.
 *   알리지 못하면 배너가 남으므로 까닭을 적고, 창을 다시 열 때 또 알린다.
 * - 누가 신고했는지는 보여 주지 않는다. 서버가 주지 않는다.
 * - 공지·문의 창과 같은 모양으로 만든다: open과 onClose를 받고, 브라우저의 <dialog>를 창으로 띄운다
 *   (Esc로 닫히고, 떠 있는 동안 뒤의 화면을 누를 수 없다). 닫혀 있을 때는 아무것도 그리지 않고 목록도 부르지 않는다.
 *
 * @param open 열었는지
 * @param onClose 닫기. [닫기]를 누르거나 Esc를 눌러도 부른다
 */
export function MyWarningsDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  return open ? <MyWarningsPanel onClose={onClose} /> : null
}

function MyWarningsPanel({ onClose }: { onClose: () => void }) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const headingId = useId()
  const warnings = useMyWarnings()

  // 그려지면 창으로 띄우고, 사라질 때 닫는다. showModal로 띄워야 뒤의 화면이 눌리지 않고 Esc가 듣는다.
  useEffect(() => {
    const dialog = dialogRef.current
    dialog?.showModal()
    return () => dialog?.close()
  }, [])

  const list = warnings.data

  const { mutate: confirm, isError: confirmFailed } = useConfirmWarning()
  const confirmedRef = useRef(new Set<number>())
  useEffect(() => {
    for (const { id, confirmedAt } of list?.items ?? []) {
      if (confirmedAt !== null || confirmedRef.current.has(id)) continue
      confirmedRef.current.add(id)
      confirm(id)
    }
  }, [list, confirm])

  return (
    <dialog
      ref={dialogRef}
      className={`${windowStyles.window} ${styles.dialog}`}
      aria-labelledby={headingId}
      aria-modal="true"
      // Esc로 닫혔을 때도 부르는 쪽에 알린다. 다시 띄워져 있으면(개발 모드에서 Effect가 두 번 돌 때) 알리지 않는다.
      onClose={(event) => {
        if (!event.currentTarget.open) onClose()
      }}
    >
      <WindowHeader title="받은 경고" titleId={headingId} onClose={onClose} />
      <div className={styles.body}>
        {warnings.isPending && <HaruLoader label="받은 경고를 불러오는 중" />}
        {warnings.isError && (
          <p role="alert">
            받은 경고를 불러오지 못했어요.{' '}
            <button type="button" onClick={() => void warnings.refetch()}>
              다시 시도
            </button>
          </p>
        )}
        {list !== undefined && (
          <>
            {confirmFailed && (
              <p role="alert">확인한 것을 저장하지 못했어요. 이 창을 다시 열면 다시 저장해요.</p>
            )}
            <p className={styles.summary}>
              <strong>받은 경고 {list.items.length}번</strong> · {list.suspendAfter}번이 되면{' '}
              {list.suspendDays}일 정지
            </p>
            {list.items.length === 0 ? (
              <p>받은 경고가 없어요.</p>
            ) : (
              <ol className={styles.list}>
                {list.items.map((warning) => (
                  <li key={warning.id}>
                    <time dateTime={warning.createdAt}>
                      {DATE.format(new Date(warning.createdAt))}
                    </time>
                    <span>{warning.reason}</span>
                  </li>
                ))}
              </ol>
            )}
          </>
        )}
      </div>
    </dialog>
  )
}
