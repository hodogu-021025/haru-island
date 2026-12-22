import { Suspense, useEffect, useRef, useState } from 'react'
import { HaruLoader } from '@/shared/ui'
import { lazyWindow } from './lazyWindow'
import { MeetingFloor } from './MeetingFloor'
import { setMeetingCalendarEdge } from './meetingStore'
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
/** 캘린더와 사람들 사이에 두는 틈 (px). */
const CALENDAR_GAP = 12

/**
 * @param islandId 회의하는 섬
 * @param count 회의 참여자 수 (나 포함)
 * @param presenterName 발표자의 닉네임. 내가 발표자면 "나"
 * @param blocked 다른 창이 떠 있어 누를 수 없게 막을지 (뒤의 다른 버튼들과 같이 inert)
 * @param isHost 내가 회의를 연 사람인지. 연 사람은 [회의 끝내기](모두의 회의가 끝남), 참석한 사람은 [회의 나가기](나만 나감)
 * @param onEnd 회의를 끝내거나(연 사람) 나간다(참석한 사람)
 * @param floor 발언권 (specs/world.md "발언권"): 내 상태와, 내가 답할 요청, 누를 때 할 일
 */
export function MeetingHud({
  islandId,
  count,
  presenterName,
  blocked,
  isHost,
  onEnd,
  floor,
}: {
  islandId: number
  count: number
  presenterName: string
  blocked: boolean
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
    onCancel: () => void
    onAccept: (userId: number) => void
    onDecline: (userId: number) => void
    /** 발언권을 연 사람에게 돌린다 (연설을 마침, 연 사람이 가져옴) */
    onReturn: () => void
  }
}) {
  const { declined, markCancelled } = useFloorDeclined(floor.requested, floor.presenting)
  const [calendarOpen, setCalendarOpen] = useState(() => window.matchMedia(WIDE_QUERY).matches)
  // 한 번 편 뒤에는 접어도 붙여 둔다(hidden): 보던 달과 쓰던 내용이 남고, 다시 펼 때 새로 받지 않는다.
  const [calendarMounted, setCalendarMounted] = useState(calendarOpen)
  // 캘린더에 쓰던 내용이 있는지. 회의를 끝내면 캘린더가 사라지므로 먼저 묻는다.
  const [calendarDirty, setCalendarDirty] = useState(false)

  // 캘린더가 펴져 있으면 화면 오른쪽을 가리므로, 그 왼쪽에 얼마나 남는지 재서 카메라가 사람들을 그 안에 모으게 알린다.
  // 캘린더의 실제 자리를 재므로 CSS의 너비 규칙이 바뀌어도 맞고, 창 크기가 바뀌면 다시 잰다.
  const calendarRef = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const measure = () => {
      const panel = calendarOpen ? calendarRef.current : null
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
  }, [calendarOpen, calendarMounted])

  // 회의 줄이 뜨기 직전에 누른 버튼(대기 화면의 [회의 진행], 알림의 [참석])은 사라져서 초점이 갈 곳을 잃는다.
  // 그때만 회의 줄의 첫 버튼으로 옮긴다 (다른 곳에 초점이 있으면 뺏지 않는다).
  const firstButtonRef = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    const active = document.activeElement
    if (active === null || active === document.body) firstButtonRef.current?.focus()
  }, [])

  const toggleCalendar = () => {
    setCalendarOpen((open) => !open)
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
          hidden={!calendarOpen}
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
          requests={floor.presenting ? floor.requests : []}
          declined={declined}
          onAccept={floor.onAccept}
          onDecline={floor.onDecline}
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
            aria-pressed={calendarOpen}
            onClick={toggleCalendar}
          >
            캘린더
          </button>
          {/* 연 사람은 요청하지 않고 바로 가져온다. 연 사람이 연설 중이면 돌릴 곳이 없어 버튼이 없다. */}
          {isHost ? (
            !floor.presenting && (
              <button type="button" className={styles.meetingBarButton} onClick={floor.onReturn}>
                발언권 가져오기
              </button>
            )
          ) : floor.presenting ? (
            <button type="button" className={styles.meetingBarButton} onClick={floor.onReturn}>
              연설 마치기
            </button>
          ) : (
            <button
              type="button"
              className={styles.meetingBarButton}
              aria-pressed={floor.requested}
              onClick={() => {
                if (!floor.requested) return floor.onRequest()
                markCancelled()
                floor.onCancel()
              }}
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
