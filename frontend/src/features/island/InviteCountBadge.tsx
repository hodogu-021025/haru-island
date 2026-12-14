import styles from './InviteCountBadge.module.css'
import { useReceivedInvites } from './queries'

/** 이보다 많으면 "9+"로 줄인다. */
const MAX_SHOWN = 9

/**
 * 받은 초대(답하지 않은, 만료되지 않은 것) 개수. 0건이면 아무것도 그리지 않는다. 섬 관리 창을 여는 버튼 글자 옆에 붙인다.
 *
 * 창을 닫고 있어도 초대가 온 것을 알 수 있게 한다. 초대 알림(ISLAND_INVITE)을 받으면 받은 초대 목록을 다시 불러오므로
 * (world/sync의 useNotifications) 새로고침 없이 바로 늘고, 수락·거절하면 줄어든다.
 * 화면 낭독기에는 "받은 초대 2건"으로 읽혀 버튼 이름이 "섬 관리 받은 초대 2건"이 된다.
 */
export function InviteCountBadge() {
  const { data } = useReceivedInvites()
  const count = data?.length ?? 0
  if (count === 0) return null
  return (
    <span className={styles.badge}>
      <span aria-hidden="true">{count > MAX_SHOWN ? `${MAX_SHOWN}+` : count}</span>
      <span className={styles.srOnly}>받은 초대 {count}건</span>
    </span>
  )
}
