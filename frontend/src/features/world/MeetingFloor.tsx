import type { MouseEvent } from 'react'
import styles from './WorldPage.module.css'

/**
 * 회의 줄 바로 위의 발언권 안내 (specs/world.md "발언권").
 *
 * - 지금 연설하는 사람에게는 기다리는 요청을 온 순서대로 보여 주고 [수락]·[거절]을 둔다. 장면을 덜 가리게 두 줄까지만 보이고, 더
 *   있으면 그 안에서 스크롤한다 (누가 요청했는지는 참석자 칸의 ✋로도 보인다).
 * - 요청이 거절된 사람에게는 잠깐 알려 준다. 서버는 거절을 따로 알리지 않는다: 취소하지 않았는데 요청이 사라졌고 내가 연설하게 된 것도
 *   아니면 거절된 것이다 (useFloorDeclined).
 *
 * @param requests 내가 답할 요청 (연설하는 사람이 아니면 빈 목록)
 * @param declined 내 요청이 방금 거절됐는지 (useFloorDeclined)
 */
export function MeetingFloor({
  requests,
  declined,
  onAccept,
  onDecline,
}: {
  requests: readonly { userId: number; nickname: string }[]
  declined: boolean
  onAccept: (event: MouseEvent, userId: number) => void
  onDecline: (event: MouseEvent, userId: number) => void
}) {
  return (
    <>
      {/* 낭독기가 새 요청을 읽게 비어 있을 때도 붙여 둔다. 버튼은 요청 문구 뒤에 읽힌다. */}
      <ul className={styles.floorRequests} aria-live="polite" aria-label="발언권 요청">
        {requests.map(({ userId, nickname }) => (
          <li key={userId} className={styles.floorRequest}>
            <span className={styles.floorRequestText}>
              <strong>{nickname}</strong>님의 발언권 요청
            </span>
            <button
              type="button"
              className={styles.floorAccept}
              aria-label={`${nickname}님의 발언권 요청 수락`}
              onClick={(event) => onAccept(event, userId)}
            >
              수락
            </button>
            <button
              type="button"
              className={styles.meetingBarButton}
              aria-label={`${nickname}님의 발언권 요청 거절`}
              onClick={(event) => onDecline(event, userId)}
            >
              거절
            </button>
          </li>
        ))}
      </ul>
      <p className={styles.floorDeclined} role="status">
        {declined && <span>이번에는 발언권 요청이 받아들여지지 않았어요.</span>}
      </p>
    </>
  )
}
