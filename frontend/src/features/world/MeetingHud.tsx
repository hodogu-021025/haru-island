import { Suspense, useEffect, useRef, useState, useSyncExternalStore, type MouseEvent } from 'react'
import { HaruLoader } from '@/shared/ui'
import { lazyWindow } from './lazyWindow'
import { MeetingFloor } from './MeetingFloor'
import { setMeetingCalendarEdge } from './meetingStore'
import { useClickGuard } from './useClickGuard'
import { useFloorDeclined } from './useFloorDeclined'
import styles from './WorldPage.module.css'

/*
 * 회의 구도일 때 화면에 겹쳐 띄우는 것 (specs/world.md "회의 구도"): 아래 가운데의 회의 줄과 오른쪽 위의 캘린더.
 * 회의 줄은 평소 `[F] …` 안내가 뜨는 자리를 쓴다 (회의 구도에서는 그 안내를 띄우지 않는다).
 */

/** 캘린더는 무거워서(달력 라이브러리) 회의 구도에서 처음 펼 때 받는다. */
const MeetingCalendar = lazyWindow(
  () => import('@/features/calendar').then((module) => module.CalendarEmbed),
  '캘린더를 열지 못했어요. 새로고침한 뒤 다시 열어 주세요.',
)

/** 이 너비부터 캘린더를 편 채로 시작한다. 그보다 좁으면 캘린더가 장면을 다 가려서 접은 채로 시작한다. */
const WIDE_QUERY = '(width >= 840px)'
/** 이보다 좁으면 채팅창과 캘린더를 함께 펴 둘 자리가 없다 (회의 줄이 채팅창 위로 올라가 캘린더를 덮는다). */
const NARROW_QUERY = '(width < 900px)'

function subscribeNarrow(onChange: () => void) {
  const query = window.matchMedia(NARROW_QUERY)
  query.addEventListener('change', onChange)
  return () => query.removeEventListener('change', onChange)
}

const isNarrow = () => window.matchMedia(NARROW_QUERY).matches

/** 캘린더와 사람들 사이에 두는 틈 (px). */
const CALENDAR_GAP = 12

/**
 * @param islandId 회의하는 섬
 * @param count 회의 참여자 수 (나 포함)
 * @param presenterName 발표자의 닉네임. 내가 발표자면 "나"
 * @param blocked 다른 창이 떠 있어 누를 수 없게 막을지 (뒤의 다른 버튼들과 같이 inert)
 * @param chatOpen 채팅창이 펼쳐져 있는지. 좁은 화면에서는 그동안 캘린더를 숨긴다 (접으면 보던 그대로 다시 보임)
 * @param onCloseChat 채팅창을 접는다 (좁은 화면에서 캘린더를 펼 때)
 * @param isHost 내가 회의를 연 사람인지. 연 사람은 [회의 끝내기](모두의 회의가 끝남), 참석한 사람은 [회의 나가기](나만 나감)
 * @param onEnd 회의를 끝내거나(연 사람) 나간다(참석한 사람)
 * @param floor 발언권 (specs/world.md "발언권"): 내 상태와, 내가 답할 요청, 누를 때 할 일
 */
export function MeetingHud({
  islandId,
  count,
  presenterName,
  blocked,
  chatOpen,
  onCloseChat,
  isHost,
  onEnd,
  floor,
}: {
  islandId: number
  count: number
  presenterName: string
  blocked: boolean
  chatOpen: boolean
  onCloseChat: () => void
  isHost: boolean
  onEnd: () => void
  floor: {
    /** 내가 지금 연설하는 사람인지 */
    presenting: boolean
    /** 내가 요청하고 기다리는 중인지 */
    requested: boolean
    /** 기다리는 요청 (요청한 순서). 연설하는 사람에게만 보인다 */
    requests: readonly { userId: number; nickname: string }[]
    onRequest: () => void
    /** 보냈으면 true */
    onCancel: () => boolean
    onAccept: (userId: number) => void
    onDecline: (userId: number) => void
    /** 발언권을 연 사람에게 돌린다 (연설을 마침, 연 사람이 가져옴) */
    onReturn: () => void
  }
}) {
  const { declined, markCancelled } = useFloorDeclined(floor.requested, floor.presenting)
  const [calendarOpen, setCalendarOpen] = useState(() => window.matchMedia(WIDE_QUERY).matches)
  const narrow = useSyncExternalStore(subscribeNarrow, isNarrow)
  const behindChat = narrow && chatOpen
  const calendarShown = calendarOpen && !behindChat
  // 한 번 편 뒤에는 접어도 붙여 둔다(hidden): 보던 달과 쓰던 내용이 남고, 다시 펼 때 새로 받지 않는다.
  const [calendarMounted, setCalendarMounted] = useState(calendarOpen)
  // 캘린더에 쓰던 내용이 있는지. 회의를 끝내면 캘린더가 사라지므로 먼저 묻는다.
  const [calendarDirty, setCalendarDirty] = useState(false)

  // 캘린더가 펴져 있으면 화면 오른쪽을 가리므로, 그 왼쪽에 얼마나 남는지 재서 카메라가 사람들을 그 안에 모으게 알린다.
  // 캘린더의 실제 자리를 재므로 CSS의 너비 규칙이 바뀌어도 맞고, 창 크기가 바뀌면 다시 잰다.
  const calendarRef = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const measure = () => {
      const panel = calendarShown ? calendarRef.current : null
      setMeetingCalendarEdge(
        panel ? (panel.getBoundingClientRect().left - CALENDAR_GAP) / window.innerWidth : 1,
      )
    }
    measure()
    window.addEventListener('resize', measure)
    return () => {
      window.removeEventListener('resize', measure)
      setMeetingCalendarEdge(1)
    }
  }, [calendarShown, calendarMounted])

  // 회의 줄이 뜨기 직전에 누른 버튼(대기 화면의 [회의 진행], 알림의 [참석])은 사라져서 초점이 갈 곳을 잃는다.
  // 그때만 회의 줄의 첫 버튼으로 옮긴다 (다른 곳에 초점이 있으면 뺏지 않는다).
  const firstButtonRef = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    const active = document.activeElement
    if (active === null || active === document.body) firstButtonRef.current?.focus()
  }, [])

  // 발언권 버튼은 다른 사람의 행동으로도 바뀐다. 방금 바뀐 버튼은 누르기를 받지 않고, 키보드로 누른 버튼이 그 결과로 사라지면
  // 초점을 회의 줄의 첫 버튼으로 옮긴다. 마우스나 손가락으로 눌렀으면 옮기지 않는다: 이어서 누른 Enter(채팅)가 그 버튼을 누르게 된다.
  const requests = floor.presenting ? floor.requests : []
  const floorKey = `${floor.presenting}/${floor.requested}/${requests.map((r) => r.userId).join()}`
  const canClick = useClickGuard(floorKey)
  const pressedByKey = useRef(false)
  useEffect(() => {
    const restore = pressedByKey.current
    pressedByKey.current = false
    if (restore && document.activeElement === document.body) firstButtonRef.current?.focus()
  }, [floorKey])
  const press = (event: MouseEvent, run: () => void) => {
    if (!canClick()) return
    pressedByKey.current = event.detail === 0
    run()
  }

  const toggleCalendar = () => {
    setCalendarOpen(!calendarShown)
    if (behindChat) onCloseChat()
    setCalendarMounted(true)
  }
  const end = () => {
    const question = isHost
      ? '캘린더에 쓰던 내용이 사라져요. 회의를 끝낼까요?'
      : '캘린더에 쓰던 내용이 사라져요. 회의에서 나갈까요?'
    if (calendarDirty && !window.confirm(question)) return
    onEnd()
  }

  return (
    <>
      {calendarMounted && (
        <div
          ref={calendarRef}
          className={styles.meetingCalendar}
          hidden={!calendarShown}
          inert={blocked}
        >
          <Suspense
            fallback={
              <div className={styles.meetingCalendarLoading}>
                <HaruLoader label="캘린더를 여는 중" />
              </div>
            }
          >
            <MeetingCalendar
              islandId={islandId}
              onClose={() => setCalendarOpen(false)}
              onDirtyChange={setCalendarDirty}
            />
          </Suspense>
        </div>
      )}
      <div className={styles.meetingBottom} inert={blocked}>
        <MeetingFloor
          requests={requests}
          declined={declined}
          onAccept={(event, userId) => press(event, () => floor.onAccept(userId))}
          onDecline={(event, userId) => press(event, () => floor.onDecline(userId))}
        />
        <div className={styles.meetingBar} role="group" aria-label="회의">
          <p className={styles.meetingBarStatus} role="status">
            <span className={styles.meetingDot} aria-hidden="true" />
            회의 중 · {count}명
            <span className={styles.meetingBarPresenter}>발표자 {presenterName}</span>
          </p>
          <button
            ref={firstButtonRef}
            type="button"
            className={styles.meetingBarButton}
            aria-pressed={calendarShown}
            onClick={toggleCalendar}
          >
            캘린더
          </button>
          {/* 연 사람은 요청하지 않고 바로 가져온다. 연 사람이 연설 중이면 돌릴 곳이 없어 버튼이 없다. */}
          {isHost ? (
            !floor.presenting && (
              <button
                type="button"
                className={styles.meetingBarButton}
                onClick={(event) => press(event, floor.onReturn)}
              >
                발언권 가져오기
              </button>
            )
          ) : floor.presenting ? (
            <button
              type="button"
              className={styles.meetingBarButton}
              onClick={(event) => press(event, floor.onReturn)}
            >
              연설 마치기
            </button>
          ) : (
            <button
              type="button"
              className={
                floor.requested
                  ? `${styles.meetingBarButton} ${styles.meetingBarButtonOn}`
                  : styles.meetingBarButton
              }
              onClick={(event) =>
                press(event, () => {
                  if (!floor.requested) floor.onRequest()
                  // 보내지 못한 취소는 취소한 것으로 치지 않는다 (요청이 남아 있어 뒤에 거절될 수 있다).
                  else if (floor.onCancel()) markCancelled()
                })
              }
            >
              {floor.requested ? '요청 취소' : '발언권 요청'}
            </button>
          )}
          <button type="button" className={styles.meetingBarEnd} onClick={end}>
            {isHost ? '회의 끝내기' : '회의 나가기'}
          </button>
        </div>
      </div>
    </>
  )
}
