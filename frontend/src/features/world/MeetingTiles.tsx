import { useEffect, useRef } from 'react'
import { MemberVideo, useIsSpeaking } from '@/features/media'
import { characterFaceUrl, type CharacterName } from './assets'
import { rosterOf } from './meeting'
import { setMeetingTilesEdge } from './meetingStore'
import { useRemoteStore } from './sync/remoteStore'
import styles from './WorldPage.module.css'

/** 이 너비부터 칸을 왼쪽에 세로로 세운다. 그보다 좁으면 가로로 늘어놓는다 (WorldPage.module.css의 .tiles와 같은 값). */
const COLUMN_QUERY = '(width >= 840px)'
/** 칸과 3D의 사람들 사이에 두는 틈 (px). */
const PEOPLE_GAP = 12

/**
 * 회의 구도의 참석자 칸 (specs/world.md "회의 구도"의 "참석자 칸"). 화면 왼쪽에 사람마다 네모 한 칸을 둔다.
 *
 * - 맨 앞이 회의를 연 사람, 그다음이 섬 멤버 순서다 (대기 화면과 같음). 내 칸도 있다.
 * - 칸에는 캐릭터 얼굴을 보여 주고, 카메라를 켠 사람은 그 자리에 카메라 영상을 보여 준다. 음성·화상에 연결되지 않아도 얼굴은 나온다.
 * - 말하는 사람의 칸은 테두리에 초록빛이 들어온다.
 * - 지금 연설하는 사람의 칸에는 "발표자", 발언권을 요청하고 기다리는 사람의 칸에는 손을 든 표시를 단다. 순서는 바꾸지 않는다.
 * - 넓은 화면에서는 3D의 사람들을 가리지 않게, 칸이 차지한 오른쪽 끝을 재서 카메라에 알린다. 좁은 화면에서는 위쪽에 가로로 놓여 알리지 않는다.
 *
 * @param members 섬 멤버 (섬장이 먼저, 그다음 들어온 순서)
 * @param attendees 참석한 사람들
 * @param hostId 회의를 연 사람
 * @param presenterId 지금 연설하는 사람
 * @param floorRequests 발언권을 요청하고 기다리는 사람들
 * @param myUserId 내 회원 번호
 * @param myCharacter 내 캐릭터 (나는 remoteStore에 없다)
 */
export function MeetingTiles({
  members,
  attendees,
  hostId,
  presenterId,
  floorRequests,
  myUserId,
  myCharacter,
}: {
  members: readonly { userId: number; nickname: string }[]
  attendees: readonly number[]
  hostId: number
  presenterId: number
  floorRequests: readonly number[]
  myUserId: number | null
  myCharacter: CharacterName
}) {
  const looks = useRemoteStore((state) => state.looks)
  const here = new Set(attendees)
  const people = rosterOf(members, attendees, hostId).filter(({ userId }) => here.has(userId))

  const listRef = useRef<HTMLUListElement>(null)
  useEffect(() => {
    const list = listRef.current
    if (!list) return
    const measure = () => {
      const edge = window.matchMedia(COLUMN_QUERY).matches
        ? (list.getBoundingClientRect().right + PEOPLE_GAP) / window.innerWidth
        : 0
      setMeetingTilesEdge(edge)
    }
    // 사람이 늘어 두 줄이 되거나 화면 높이가 바뀌어 칸 크기가 달라져도 다시 잰다 (처음 한 번도 불린다).
    const observer = new ResizeObserver(measure)
    observer.observe(list)
    window.addEventListener('resize', measure)
    return () => {
      observer.disconnect()
      window.removeEventListener('resize', measure)
      setMeetingTilesEdge(0)
    }
  }, [])

  return (
    <ul
      ref={listRef}
      className={`${styles.tiles} ${people.length > 3 ? styles.tilesTwoColumns : ''}`}
      aria-label="회의 참석자"
    >
      {people.map(({ userId, nickname }) => {
        const mine = userId === myUserId
        return (
          <MeetingTile
            key={userId}
            userId={mine ? 'me' : userId}
            name={mine ? '나' : nickname}
            character={mine ? myCharacter : looks[userId]?.character}
            presenting={userId === presenterId}
            requesting={floorRequests.includes(userId)}
          />
        )
      })}
    </ul>
  )
}

/** 한 사람의 칸. 말하는지는 칸마다 따로 읽어서, 누가 말해도 그 칸만 다시 그린다. */
function MeetingTile({
  userId,
  name,
  character,
  presenting,
  requesting,
}: {
  userId: number | 'me'
  name: string
  /** 아직 모르면(방금 들어옴) undefined이고 얼굴 없이 빈 칸이다 */
  character: CharacterName | undefined
  /** 지금 연설하는 사람인지 */
  presenting: boolean
  /** 발언권을 요청하고 기다리는지 */
  requesting: boolean
}) {
  const speaking = useIsSpeaking(userId)
  return (
    <li className={`${styles.tile} ${speaking ? styles.tileSpeaking : ''}`}>
      <div className={styles.tilePicture}>
        <MemberVideo
          userId={userId}
          fallback={character && <img src={characterFaceUrl(character)} alt="" draggable={false} />}
        />
      </div>
      {presenting && <span className={styles.tileBadge}>발표자</span>}
      {requesting && (
        <span className={styles.tileBadge} role="img" aria-label="발언권 요청 중">
          ✋
        </span>
      )}
      <span className={styles.tileName}>{name}</span>
      {/* 색만으로 알리지 않게 화면 낭독기에는 글자로 둔다. 말할 때마다 읽으면 시끄러워서 바뀔 때 알리지는 않는다. */}
      {speaking && <span className={styles.srOnly}>말하는 중</span>}
    </li>
  )
}
