import type { ReactNode } from 'react'
import { useMediaStore } from './room'
import { VideoView } from './VideoGrid'
import styles from './Media.module.css'

type Props = {
  /** 누구의 영상인지. 'me'면 내 카메라 미리 보기 */
  userId: number | 'me'
  /** 영상이 없을 때 그 자리에 그릴 것 (카메라를 껐거나, 멀리 있어 받지 않거나, 음성·화상에 연결되지 않음) */
  fallback: ReactNode
}

/**
 * 한 사람의 카메라 영상. 부모가 준 자리를 가득 채운다 (크기와 모서리는 부르는 쪽이 정한다).
 *
 * VideoGrid가 가까운 사람을 한 줄로 그린다면, 이것은 화면이 사람마다 자리를 따로 정할 때 쓴다 (회의 구도의 참석자 칸과 발표자 머리 위 영상).
 * 누구의 영상을 받을지는 그대로 거리 규칙이 정한다 (specs/media.md): 받고 있지 않은 사람은 fallback이 나온다.
 * 내 미리 보기는 VideoGrid처럼 좌우를 뒤집는다.
 */
export function MemberVideo({ userId, fallback }: Props) {
  const track = useMediaStore((s) =>
    userId === 'me'
      ? s.myVideo
      : (s.videos.find((video) => video.userId === userId)?.track ?? null),
  )
  if (!track) return <>{fallback}</>
  return (
    <div className={userId === 'me' ? `${styles.memberVideo} ${styles.mine}` : styles.memberVideo}>
      <VideoView track={track} />
    </div>
  )
}
