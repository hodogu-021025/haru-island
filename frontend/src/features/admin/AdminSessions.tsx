import { useState } from 'react'
import { Link } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import type { AdminSession } from './api'
import { useAdminSessions, useDisconnectSession } from './queries'
import styles from './AdminPage.module.css'

/** 연결 시각. 좁은 창에서도 [접속 끊기]가 보이게 연도와 초는 빼고 줄바꿈을 막지 않는다. */
const TIME = new Intl.DateTimeFormat('ko-KR', {
  month: 'numeric',
  day: 'numeric',
  hour: 'numeric',
  minute: '2-digit',
})

/** 회원 메뉴의 그 회원 상세 주소 (AdminMembers의 ?member=). */
function memberPath(userId: number): string {
  return `?menu=members&member=${userId}`
}

function islandText(session: AdminSession): string {
  if (session.islandId === null) return '섬 밖'
  return session.islandName ?? `지워진 섬 #${session.islandId}`
}

/**
 * 접속 세션: 현재 접속자 목록과 강제 접속 종료 (specs/admin.md "현재 접속자", "강제 접속 종료").
 * 연결이 끊겼지만 섬에 남아 있는 사람(유령 아바타)도 "연결 끊김"으로 보여 준다.
 * 끊어도 로그인은 그대로라 새로고침하면 다시 들어온다. 사람을 막으려면 회원 메뉴에서 정지한다.
 */
export function AdminSessions() {
  const sessions = useAdminSessions()
  const disconnect = useDisconnectSession()
  // 화면 안에서 한 번 더 묻는다 (브라우저 확인 창은 띄우지 않는 환경이 있음).
  const [confirming, setConfirming] = useState<number | null>(null)
  const [result, setResult] = useState<{ ok: boolean; text: string } | null>(null)

  const run = (session: AdminSession) => {
    setConfirming(null)
    setResult(null)
    const name = session.nickname ?? `#${session.userId}`
    disconnect.mutate(session.userId, {
      onSuccess: () => setResult({ ok: true, text: `${name}님의 접속을 끊었어요.` }),
      onError: (error) =>
        setResult(
          getHttpStatus(error) === 404
            ? { ok: true, text: '이미 접속이 끊겼어요.' }
            : {
                ok: false,
                text:
                  getApiError(error)?.message ??
                  '접속을 끊지 못했어요. 잠시 뒤 다시 시도해 주세요.',
              },
        ),
    })
  }

  const items = sessions.data ?? []

  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>접속 세션</h2>
      <p className={styles.hint}>
        멈춘 세션이나 남아 있는 아바타를 정리하는 곳이에요. 끊어도 로그인은 그대로라 새로고침하면
        다시 들어올 수 있어요. 사람을 막으려면 회원 메뉴에서 정지하세요.
      </p>
      <div className={styles.filters}>
        <button
          type="button"
          className={styles.button}
          onClick={() => void sessions.refetch()}
          disabled={sessions.isFetching}
        >
          {sessions.isFetching ? <HaruLoader size="inline" label="불러오는 중" /> : '새로고침'}
        </button>
      </div>

      {result && (
        <p className={result.ok ? styles.successText : styles.errorText} role="status">
          {result.text}
        </p>
      )}

      {sessions.isPending ? (
        <p className={styles.hint}>
          <HaruLoader label="불러오는 중" />
        </p>
      ) : sessions.isError ? (
        <div className={styles.errorRow} role="alert">
          <p className={styles.errorText}>접속자 목록을 불러오지 못했어요.</p>
          <button type="button" className={styles.button} onClick={() => void sessions.refetch()}>
            다시 시도
          </button>
        </div>
      ) : items.length === 0 ? (
        <p className={styles.hint}>지금 접속해 있는 사람이 없어요.</p>
      ) : (
        <div className={styles.tableWrap}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">번호</th>
                <th scope="col">닉네임</th>
                <th scope="col">섬</th>
                <th scope="col">연결</th>
                <th scope="col">조치</th>
              </tr>
            </thead>
            <tbody>
              {items.map((session) => (
                <tr key={session.userId}>
                  <td className={styles.nowrap}>#{session.userId}</td>
                  <td className={styles.breakable}>
                    {session.nickname === null ? (
                      '-'
                    ) : (
                      <Link className={styles.linkButton} to={memberPath(session.userId)}>
                        {session.nickname}
                      </Link>
                    )}
                  </td>
                  <td className={styles.breakable}>{islandText(session)}</td>
                  <td>
                    {session.connected && session.connectedAt !== null
                      ? `${TIME.format(new Date(session.connectedAt))}부터`
                      : '연결 끊김'}
                  </td>
                  <td className={styles.nowrap}>
                    {confirming === session.userId ? (
                      <>
                        <button
                          type="button"
                          className={styles.dangerButton}
                          onClick={() => run(session)}
                          disabled={disconnect.isPending}
                        >
                          끊기
                        </button>{' '}
                        <button
                          type="button"
                          className={styles.button}
                          onClick={() => setConfirming(null)}
                        >
                          취소
                        </button>
                      </>
                    ) : (
                      <button
                        type="button"
                        className={styles.button}
                        onClick={() => setConfirming(session.userId)}
                        disabled={disconnect.isPending}
                        aria-busy={disconnect.isPending && disconnect.variables === session.userId}
                      >
                        {disconnect.isPending && disconnect.variables === session.userId ? (
                          <HaruLoader size="inline" label="끊는 중" />
                        ) : (
                          '접속 끊기'
                        )}
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
