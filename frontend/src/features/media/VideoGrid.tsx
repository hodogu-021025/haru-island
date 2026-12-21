import { useEffect, useRef } from 'react'
import type { VideoTrack } from 'livekit-client'
import { useMediaStore } from './room'
import styles from './Media.module.css'

type Props = {
  /** userId → 이름표에 쓸 닉네임. 실시간 메시지에는 닉네임이 없어서 섬 화면이 섬 멤버 정보로 넘겨 준다 */
  nameOf: (userId: number) => string
  /** 내 카메라 미리 보기도 맨 앞에 그릴지 */
  showMine?: boolean
}

/** 가까운 사람의 영상 (최대 5명, 가까운 순서). 받는 영상이 없으면 아무것도 그리지 않는다. */
export function VideoGrid({ nameOf, showMine = true }: Props) {
  const videos = useMediaStore((s) => s.videos)
  const myVideo = useMediaStore((s) => s.myVideo)
  const mine = showMine ? myVideo : null
  if (!mine && videos.length === 0) return null

  return (
    <ul className={styles.grid} aria-label="가까운 사람 영상">
      {mine && (
        <li className={`${styles.tile} ${styles.mine}`}>
          <VideoView track={mine} />
          <span className={styles.name}>나</span>
        </li>
      )}
      {videos.map(({ userId, track }) => (
        <li key={userId} className={styles.tile}>
          <VideoView track={track} />
          <span className={styles.name}>{nameOf(userId)}</span>
        </li>
      ))}
    </ul>
  )
}

/** 트랙을 <video>에 붙인다. 화면에서 사라지면 떼어서, 보이지 않는 영상을 계속 받지 않게 한다 (adaptiveStream). MemberVideo도 쓴다. */
export function VideoView({ track }: { track: VideoTrack }) {
  const ref = useRef<HTMLVideoElement>(null)
  useEffect(() => {
    const element = ref.current
    if (!element) return
    track.attach(element)
    return () => {
      track.detach(element)
    }
  }, [track])
  return <video ref={ref} autoPlay playsInline muted />
}
