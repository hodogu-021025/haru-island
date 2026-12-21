import { Canvas } from '@react-three/fiber'
import { Suspense, useCallback, useId, useMemo, useRef, useState } from 'react'
import { CalendarEmbed } from '@/features/calendar'
import { MediaControls, MemberVideo } from '@/features/media'
import { useDialogFocus } from '@/shared/lib'
import { CHARACTER_SCALE, DEFAULT_CHARACTER, type CharacterName } from './assets'
import { useCharacter } from './avatar/useCharacter'
import { orderParticipants, type IslandMemberInfo } from './meeting'
import { UNKNOWN_MEMBER } from './memberNames'
import { useRemoteStore } from './sync/remoteStore'
import styles from './MeetingWindow.module.css'

export type MeetingWindowProps = {
  islandId: number
  myUserId: number
  /** 내 캐릭터. 다른 사람의 캐릭터는 실시간 접속자 정보에서 읽는다 */
  myCharacter: CharacterName
  /** 섬 멤버. 섬장이 먼저, 그다음 들어온 순서. 받기 전이면 빈 배열 */
  members: readonly IslandMemberInfo[]
  /** 회의 탁자 곁에 있는 다른 사람들. 섬 화면이 재서 넘긴다 (회의 안내와 같은 값) */
  others: readonly number[]
  onClose: () => void
}

/**
 * 회의 화면 (specs/world.md "회의 화면"). 회의 탁자 곁에서 `[F] 회의 화면 열기`로 여는 창이다.
 *
 * 배치는 회의실을 위에서 본 모습이다: 왼쪽에 발표자(위에 카메라, 아래에 캐릭터), 오른쪽에 섬 캘린더, 그 아래 탁자, 맨 아래에
 * 발표자가 아닌 참여자들의 카메라.
 *
 * - 참여자는 지금 회의 탁자 곁에 있는 사람이다. 창을 연 나는 늘 들어 있다 (탁자 곁에서만 열 수 있고, 떠 있는 동안 아바타가 멈춘다).
 * - 발표자는 참여자를 섬 멤버 순서로 세운 맨 앞 사람이다 (orderParticipants): 섬장이 있으면 섬장, 없으면 먼저 들어온 사람.
 *   사람이 오가면 바로 바뀐다.
 * - 카메라는 근접 음성·화상(features/media)이 받고 있는 영상을 그대로 쓴다. 회의 구역 안의 사람은 늘 받는 거리 안이라, 켜지 않은
 *   사람만 "카메라 꺼짐"으로 보인다.
 * - 캘린더는 창으로 띄울 때와 같은 것이라 일정을 보고 고칠 수 있다.
 * - Esc는 끼워 넣은 캘린더가 받는다: 입력 화면이 열려 있으면 그것부터 닫고, 없으면 이 창을 닫으라고 알려 준다 (CalendarEmbed의
 *   onClose). 그래서 여기서는 Esc를 따로 듣지 않는다. [×]와 바탕으로 닫을 때는 캘린더에 쓰던 내용이 있으면 먼저 묻는다.
 */
export function MeetingWindow({
  islandId,
  myUserId,
  myCharacter,
  members,
  others,
  onClose,
}: MeetingWindowProps) {
  const headingId = useId()
  const panelRef = useRef<HTMLDivElement>(null)
  useDialogFocus(panelRef)
  const [calendarDirty, setCalendarDirty] = useState(false)

  const [presenterId = myUserId, ...audience] = useMemo(
    () => orderParticipants(members, [myUserId, ...others]),
    [members, myUserId, others],
  )
  const isMe = (userId: number) => userId === myUserId
  const nameOf = (userId: number) => {
    const nickname = members.find((member) => member.userId === userId)?.nickname ?? UNKNOWN_MEMBER
    return isMe(userId) ? `${nickname} (나)` : nickname
  }
  /** 음성·화상 쪽에 넘기는 이름: 내 영상은 미리 보기라 따로 부른다. */
  const videoOf = (userId: number) => (isMe(userId) ? 'me' : userId)
  const presenterIsOwner = members.some(
    (member) => member.userId === presenterId && member.role === 'OWNER',
  )

  const requestClose = useCallback(() => {
    if (calendarDirty && !window.confirm('쓰던 내용이 사라져요. 닫을까요?')) return
    onClose()
  }, [calendarDirty, onClose])

  return (
    <div
      className={styles.backdrop}
      onClick={(event) => {
        if (event.target === event.currentTarget) requestClose()
      }}
    >
      <div
        ref={panelRef}
        className={styles.panel}
        role="dialog"
        aria-modal="true"
        aria-labelledby={headingId}
        tabIndex={-1}
      >
        <header className={styles.header}>
          <h2 id={headingId} className={styles.title}>
            회의 <span className={styles.count}>· {audience.length + 1}명</span>
          </h2>
          <div className={styles.controls}>
            <MediaControls />
          </div>
          <button
            type="button"
            className={styles.closeButton}
            onClick={requestClose}
            aria-label="회의 화면 닫기"
          >
            ×
          </button>
        </header>

        <div className={styles.stage}>
          <section className={styles.presenter} aria-label="발표자">
            <div className={styles.presenterVideo}>
              <MemberVideo userId={videoOf(presenterId)} fallback={<CameraOff />} />
            </div>
            <div className={styles.figure}>
              <PresenterFigure userId={presenterId} myUserId={myUserId} myCharacter={myCharacter} />
            </div>
            <p className={styles.presenterName}>
              <span className={styles.badge}>발표자</span>
              <span className={styles.nickname}>{nameOf(presenterId)}</span>
              {presenterIsOwner && <span className={styles.role}>섬장</span>}
            </p>
          </section>
          <div className={styles.calendar}>
            <CalendarEmbed
              islandId={islandId}
              onClose={requestClose}
              onDirtyChange={setCalendarDirty}
            />
          </div>
        </div>

        {/* 탁자: 발표자·캘린더와 참여자 사이에 놓인 꾸밈이다. */}
        <div className={styles.table} aria-hidden="true" />

        {audience.length === 0 ? (
          <p className={styles.empty}>
            아직 다른 참여자가 없어요. 섬원이 회의 탁자로 오면 여기에 보여요.
          </p>
        ) : (
          <ul className={styles.seats} aria-label="참여자">
            {audience.map((userId) => (
              <li key={userId} className={styles.seat}>
                <MemberVideo userId={videoOf(userId)} fallback={<CameraOff />} />
                <span className={styles.seatName}>{nameOf(userId)}</span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  )
}

/** 카메라 영상이 없는 자리 (카메라를 켜지 않았거나 음성·화상에 연결되지 않음). */
function CameraOff() {
  return <div className={styles.cameraOff}>카메라 꺼짐</div>
}

/** 캐릭터(약 1.8m)의 머리부터 발까지 들어오는 카메라 거리 (m, fov 30° 기준 보이는 높이 약 2.3m). */
const FIGURE_CAMERA_DISTANCE = 4.3
/** 캐릭터의 기준점은 발이라, 몸 가운데가 화면 가운데에 오게 이만큼 내린다 (m). */
const FIGURE_DROP = 0.9

/**
 * 발표자의 캐릭터를 그리는 작은 3D 화면. 내 캐릭터는 받은 값, 다른 사람은 실시간 접속자 정보의 값을 쓴다.
 * 캐릭터 하나가 서 있는 동작만 그려서 그림자와 높은 해상도는 쓰지 않는다. 창이 닫히면 함께 사라진다.
 */
function PresenterFigure({
  userId,
  myUserId,
  myCharacter,
}: {
  userId: number
  myUserId: number
  myCharacter: CharacterName
}) {
  const remote = useRemoteStore((state) => state.looks[userId]?.character)
  const character = userId === myUserId ? myCharacter : (remote ?? DEFAULT_CHARACTER)
  return (
    <Canvas
      dpr={[1, 1.5]}
      camera={{ position: [0, 0, FIGURE_CAMERA_DISTANCE], fov: 30, near: 0.1, far: 20 }}
      aria-hidden="true"
    >
      <hemisphereLight args={['#ffffff', '#b9c7b0', 1.5]} />
      <directionalLight position={[2, 4, 3]} intensity={1.6} />
      {/* 캐릭터가 바뀌면 새 모델을 받는 동안 비워 둔다. */}
      <Suspense fallback={null}>
        <Figure key={character} character={character} />
      </Suspense>
    </Canvas>
  )
}

function Figure({ character }: { character: CharacterName }) {
  const { model } = useCharacter(character)
  return <primitive object={model} scale={CHARACTER_SCALE} position={[0, -FIGURE_DROP, 0]} />
}
