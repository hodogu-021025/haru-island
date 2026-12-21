import { Canvas } from '@react-three/fiber'
import { Suspense, useEffect, useId, useMemo, useRef, useState } from 'react'
import { CalendarEmbed } from '@/features/calendar'
import type { IslandRole } from '@/features/island'
import { MediaControls, MemberVideo } from '@/features/media'
import { useDialogFocus } from '@/shared/lib'
import { CHARACTER_SCALE, DEFAULT_CHARACTER, type CharacterName } from './assets'
import { useCharacter } from './avatar/useCharacter'
import { choosePresenter, useMeeting } from './meeting'
import { useRemoteStore } from './sync/remoteStore'
import styles from './MeetingWindow.module.css'

/** 섬 멤버 한 명 (섬 기능의 GET /api/islands/{islandId} members와 같은 모양). */
export type MeetingMember = { userId: number; nickname: string; role: IslandRole }

export type MeetingWindowProps = {
  islandId: number
  myUserId: number
  /** 내 캐릭터. 다른 사람의 캐릭터는 실시간 접속자 정보에서 읽는다 */
  myCharacter: CharacterName
  /** 섬 멤버. 섬장이 먼저, 그다음 들어온 순서. 받기 전이면 빈 배열 */
  members: readonly MeetingMember[]
  onClose: () => void
}

/**
 * 회의 화면 (specs/world.md "회의 화면"). 회의 탁자 곁에서 `[F] 회의 화면 열기`로 여는 창이다.
 *
 * 배치는 회의실을 위에서 본 모습이다: 왼쪽에 발표자(위에 카메라, 아래에 캐릭터), 오른쪽에 섬 캘린더, 그 아래 탁자, 맨 아래에
 * 발표자가 아닌 참여자들의 카메라.
 *
 * - 참여자는 지금 회의 탁자 곁에 있는 사람이다 (meeting.ts). 창을 연 나는 늘 들어 있다.
 * - 발표자는 참여자 중 섬 멤버 순서가 가장 앞선 사람이다: 섬장이 있으면 섬장, 없으면 먼저 들어온 사람. 화면마다 같은 규칙으로
 *   정해서 서버 없이도 모두 같은 사람을 발표자로 본다. 사람이 오가면 바로 바뀐다.
 * - 카메라는 근접 음성·화상(features/media)이 받고 있는 영상을 그대로 쓴다. 켜지 않은 사람은 이름만 보인다.
 * - 캘린더는 창으로 띄울 때와 같은 것이라 일정을 보고 고칠 수 있다. 쓰던 내용이 있으면 닫기 전에 묻는다.
 * - Esc는 캘린더의 입력 화면이 열려 있으면 그것부터 닫고, 없으면 이 창을 닫는다.
 */
export function MeetingWindow({
  islandId,
  myUserId,
  myCharacter,
  members,
  onClose,
}: MeetingWindowProps) {
  const headingId = useId()
  const panelRef = useRef<HTMLDivElement>(null)
  useDialogFocus(panelRef)
  const meeting = useMeeting()
  const [calendarDirty, setCalendarDirty] = useState(false)

  const participants = useMemo(() => [myUserId, ...meeting.others], [myUserId, meeting.others])
  const presenterId = choosePresenter(members, participants)
  // 참여자 칸은 섬 멤버 순서로 둔다. 목록에 없는 사람(방금 들어와 목록을 다시 받는 중)은 뒤에 번호 순으로 둔다.
  const audience = useMemo(() => {
    const order = new Map(members.map((member, index) => [member.userId, index]))
    return participants
      .filter((userId) => userId !== presenterId)
      .sort((a, b) => (order.get(a) ?? members.length) - (order.get(b) ?? members.length) || a - b)
  }, [members, participants, presenterId])
  const nameOf = (userId: number) => {
    const nickname = members.find((member) => member.userId === userId)?.nickname ?? '섬 멤버'
    return userId === myUserId ? `${nickname} (나)` : nickname
  }
  const isOwner = (userId: number) =>
    members.some((member) => member.userId === userId && member.role === 'OWNER')

  const requestClose = () => {
    if (calendarDirty && !window.confirm('쓰던 내용이 사라져요. 닫을까요?')) return
    onClose()
  }
  // Esc 리스너는 한 번만 붙이고, 그때그때의 닫기 함수(쓰던 내용 여부)를 읽는다.
  const requestCloseRef = useRef(requestClose)
  useEffect(() => {
    requestCloseRef.current = requestClose
  })
  useEffect(() => {
    let timer: number | undefined
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' || event.repeat) return
      // 끼워 넣은 캘린더가 같은 Esc로 입력 화면을 닫았으면 preventDefault로 알려 준다. 그 리스너가 이보다 먼저 도는지는
      // 붙은 순서에 달려 있어서, 모든 리스너가 돈 다음(다음 차례)에 확인한다.
      window.clearTimeout(timer)
      timer = window.setTimeout(() => {
        if (!event.defaultPrevented) requestCloseRef.current()
      }, 0)
    }
    window.addEventListener('keydown', onKeyDown)
    return () => {
      window.removeEventListener('keydown', onKeyDown)
      window.clearTimeout(timer)
    }
  }, [])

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
            회의 <span className={styles.count}>· {participants.length}명</span>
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
            {presenterId !== null && (
              <>
                <div className={styles.presenterVideo}>
                  <MemberVideo
                    userId={presenterId === myUserId ? 'me' : presenterId}
                    fallback={<CameraOff />}
                  />
                </div>
                <div className={styles.figure}>
                  <PresenterFigure userId={presenterId} myUserId={myUserId} mine={myCharacter} />
                </div>
                <p className={styles.presenterName}>
                  <span className={styles.badge}>발표자</span>
                  <span className={styles.nickname}>{nameOf(presenterId)}</span>
                  {isOwner(presenterId) && <span className={styles.role}>섬장</span>}
                </p>
              </>
            )}
          </section>
          <div className={styles.calendar}>
            <CalendarEmbed islandId={islandId} onDirtyChange={setCalendarDirty} />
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
                <MemberVideo
                  userId={userId === myUserId ? 'me' : userId}
                  fallback={<CameraOff />}
                />
                <span className={styles.seatName}>{nameOf(userId)}</span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  )
}

/** 카메라 영상이 없는 자리 (카메라를 껐거나 아직 받지 못함). */
function CameraOff() {
  return <div className={styles.cameraOff}>카메라 꺼짐</div>
}

/** 발표자의 캐릭터. 내 캐릭터는 받은 값, 다른 사람은 실시간 접속자 정보의 값을 쓴다. */
function PresenterFigure({
  userId,
  myUserId,
  mine,
}: {
  userId: number
  myUserId: number
  mine: CharacterName
}) {
  const remote = useRemoteStore((state) => state.looks[userId]?.character)
  const character = userId === myUserId ? mine : (remote ?? DEFAULT_CHARACTER)
  return (
    <Canvas
      // 캐릭터 하나만 그리는 작은 화면이라 그림자와 높은 해상도는 쓰지 않는다.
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

/** 캐릭터(약 1.8m)의 머리부터 발까지 들어오는 카메라 거리 (m, fov 30° 기준 보이는 높이 약 2.3m). */
const FIGURE_CAMERA_DISTANCE = 4.3
/** 캐릭터의 기준점은 발이라, 몸 가운데가 화면 가운데에 오게 이만큼 내린다 (m). */
const FIGURE_DROP = 0.9

function Figure({ character }: { character: CharacterName }) {
  const { model } = useCharacter(character)
  return <primitive object={model} scale={CHARACTER_SCALE} position={[0, -FIGURE_DROP, 0]} />
}
