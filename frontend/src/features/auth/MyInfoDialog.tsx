import { useEffect, useId, useRef, useState } from 'react'
import { HaruLoader } from '@/shared/ui'
import type { Me } from './api'
import { useMe } from './queries'
import { signOutNow } from './session'
import { WithdrawalForm } from './WithdrawalForm'
import styles from './MyInfoDialog.module.css'

/** 로그인할 수 있는 방법. 이메일로 가입한 뒤 구글을 연결했으면 둘 다다. */
function loginMethods(me: Me): string {
  return [me.hasPassword && '이메일', me.googleConnected && '구글'].filter(Boolean).join(', ')
}

/** 여기서 탈퇴할 수 없는 까닭. 탈퇴할 수 있으면 null (서버도 같은 경우를 막는다, specs/auth.md "회원 탈퇴"). */
function withdrawalBlocked(me: Me): string | null {
  if (me.role === 'ADMIN') return '관리자 계정은 관리자 권한을 먼저 회수해야 탈퇴할 수 있어요.'
  if (!me.hasPassword) {
    return '구글로만 가입한 계정은 아직 여기서 탈퇴할 수 없어요. [메뉴]의 [내 문의]로 알려 주세요.'
  }
  return null
}

/**
 * 내 정보 창 (specs/auth.md "내 정보 창"). 내 정보를 보고, 로그아웃하거나 탈퇴한다. 열 때만 그린다:
 * {open && <MyInfoDialog faceUrl={내 캐릭터 얼굴} onClose={닫기} />}
 *
 * - 내 정보를 받지 못했어도 로그아웃은 할 수 있다.
 * - 로그아웃이나 탈퇴가 끝나면 로그인 상태가 풀려 RequireAuth가 로그인 화면으로 보낸다. 여기서 화면을 옮기지 않는다.
 * - 요청을 보내는 동안에는 닫지 않는다 (탈퇴가 되는 중인데 취소된 것처럼 보이지 않고, 실패 안내가 창과 함께 사라지지 않게).
 *
 * @param faceUrl 내 캐릭터의 얼굴 그림. 3D 모델 목록은 섬 화면(features/world)이 알아서 넘겨받는다
 * @param onClose 닫기. [닫기]를 누르거나 Esc를 눌러도 부른다
 */
export function MyInfoDialog({ faceUrl, onClose }: { faceUrl: string; onClose: () => void }) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const headingRef = useRef<HTMLHeadingElement>(null)
  const headingId = useId()
  const { data: me, isError, refetch } = useMe()
  const [view, setView] = useState<'info' | 'withdrawal'>('info')
  const [busy, setBusy] = useState(false)
  /** 내 정보 화면의 안내: 로그아웃하지 못했거나, 탈퇴하려는데 계정이 바뀌어 돌아왔다 */
  const [notice, setNotice] = useState<string | null>(null)
  const blocked = me ? withdrawalBlocked(me) : null
  // 탈퇴 화면을 보는 중에 다른 탭에서 계정이 바뀌면 me도 바뀐다. 탈퇴할 수 없는 계정이면 내 정보로 돌아가 까닭을 보여 준다.
  const withdrawing = view === 'withdrawal' && me !== undefined && blocked === null

  useEffect(() => {
    const dialog = dialogRef.current
    dialog?.showModal()
    return () => dialog?.close()
  }, [])

  // 화면을 바꾸면 누른 버튼이 사라져 초점을 잃는다. 바뀐 제목으로 옮겨 화면 낭독기도 읽게 한다.
  useEffect(() => headingRef.current?.focus(), [withdrawing])

  const show = (next: typeof view) => {
    setView(next)
    setNotice(null)
  }

  const logout = async () => {
    if (busy) return
    setBusy(true)
    setNotice(null)
    try {
      await signOutNow()
    } catch {
      // 서버가 쿠키를 지우지 못했을 수 있어 로그인 상태를 그대로 둔다 (signOutNow). 다시 누르게 한다.
      setNotice('로그아웃하지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요.')
      setBusy(false)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      className={styles.dialog}
      aria-labelledby={headingId}
      aria-modal="true"
      onKeyDown={(event) => {
        if (event.key !== 'Escape' || event.nativeEvent.isComposing) return
        // 요청 중에 Esc를 연달아 누르면 Chromium은 두 번째 닫기(cancel)를 막지 못한다. 키에서 막아 닫기 요청이 생기지 않게 한다.
        event.preventDefault()
        event.stopPropagation()
        if (!busy && !event.repeat) onClose()
      }}
      onCancel={(event) => {
        event.preventDefault()
        if (!busy) onClose()
      }}
      // 그래도 브라우저가 창을 닫았으면(휴대폰의 뒤로 가기 두 번) 부르는 쪽에 알리고, 요청 중이면 실패 안내를 볼 수 있게 다시 띄운다.
      // 이미 띄워져 있으면(개발 모드에서 Effect가 두 번 돌 때) 아무것도 하지 않는다.
      onClose={(event) => {
        const dialog = event.currentTarget
        if (dialog.open) return
        if (busy) dialog.showModal()
        else onClose()
      }}
    >
      <header className={styles.header}>
        <h2 ref={headingRef} id={headingId} tabIndex={-1}>
          {withdrawing ? '회원 탈퇴' : '내 정보'}
        </h2>
        <button
          type="button"
          className={`${styles.button} ${styles.close}`}
          onClick={onClose}
          disabled={busy}
        >
          닫기
        </button>
      </header>
      {withdrawing ? (
        <WithdrawalForm
          nickname={me.nickname}
          busy={busy}
          onBusyChange={setBusy}
          onCancel={() => show('info')}
          onAccountChanged={() => {
            setView('info')
            setNotice(
              '다른 탭에서 다른 계정으로 로그인해 탈퇴하지 않았어요. 위의 계정이 맞는지 확인해 주세요.',
            )
          }}
        />
      ) : (
        <div className={styles.body}>
          {me ? (
            <>
              <div className={styles.profile}>
                <span className={styles.face}>
                  <img src={faceUrl} alt="" draggable={false} />
                </span>
                <p className={styles.nickname}>{me.nickname}</p>
              </div>
              <dl className={styles.details}>
                {me.email !== null && (
                  <>
                    <dt>이메일</dt>
                    <dd>{me.email}</dd>
                  </>
                )}
                <dt>로그인 방법</dt>
                <dd>{loginMethods(me)}</dd>
              </dl>
            </>
          ) : isError ? (
            <p className={styles.error} role="alert">
              내 정보를 불러오지 못했어요.{' '}
              <button type="button" className={styles.textButton} onClick={() => void refetch()}>
                다시 시도
              </button>
            </p>
          ) : (
            <HaruLoader label="내 정보를 불러오는 중" />
          )}
          {notice && (
            <p className={styles.error} role="alert">
              {notice}
            </p>
          )}
          <button
            type="button"
            className={styles.button}
            onClick={() => void logout()}
            aria-disabled={busy || undefined}
          >
            {busy ? <HaruLoader size="inline" label="로그아웃하는 중" /> : '로그아웃'}
          </button>
          {me &&
            (blocked ? (
              <p className={styles.muted}>{blocked}</p>
            ) : (
              <button
                type="button"
                className={`${styles.textButton} ${styles.withdrawLink}`}
                onClick={() => show('withdrawal')}
                disabled={busy}
              >
                회원 탈퇴
              </button>
            ))}
        </div>
      )}
    </dialog>
  )
}
