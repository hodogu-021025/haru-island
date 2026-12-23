import type { DatesSetArg, DayCellContentArg, EventClickArg, EventInput } from '@fullcalendar/core'
import koLocale from '@fullcalendar/core/locales/ko'
import dayGridPlugin from '@fullcalendar/daygrid'
import interactionPlugin, { type DateClickArg } from '@fullcalendar/interaction'
import FullCalendar from '@fullcalendar/react'
import { useCallback, useEffect, useId, useMemo, useRef, useState } from 'react'
import {
  DailyRecordPanel,
  isWritableDate,
  moodInfo,
  MoodSummary,
  useDailyRecords,
  type DailyRecord,
} from '@/features/record'
import { getApiError } from '@/shared/api'
import { toDateString, useDialogFocus } from '@/shared/lib'
import type { Schedule } from './api'
import { useCalendarLiveUpdates } from './liveUpdates'
import { useSchedules } from './queries'
import type { Trip } from './tripApi'
import { useTrips } from './tripQueries'
import { TripTab, type TripView } from './TripTab'
import {
  addDays,
  formatDate,
  newScheduleForm,
  scheduleToForm,
  type ScheduleForm,
} from './scheduleForm'
import { ScheduleDetail, ScheduleFormPanel } from './ScheduleEditor'
import { UPCOMING_DAYS, UpcomingSchedules } from './UpcomingSchedules'
import styles from './CalendarModal.module.css'

export type CalendarModalProps = {
  open: boolean
  islandId: number
  onClose: () => void
  /**
   * 열자마자 새 일정 입력 화면을 이 제목으로 띄운다 (오늘 날짜).
   * AI 섬지기가 422·429·503으로 실패했을 때 인식한 글자를 넘기는 "일반 일정 추가 화면"이다 (specs/ai.md).
   */
  newScheduleTitle?: string
  /** 처음 보여 줄 날짜('YYYY-MM-DD'). 그 날이 든 달을 연다. 없으면 오늘. AI 섬지기의 일정 조회 결과에서 넘어올 때 쓴다. */
  initialDate?: string
}

/**
 * 공유 캘린더 모달 (specs/calendar.md). 게시판 오브젝트와 AI 섬지기의 [캘린더에서 보기]가 같은 모달을 연다.
 * 3D 화면 위에 띄우는 2D UI이고, 열 때마다 처음 상태로 시작하도록 닫혀 있으면 안쪽을 그리지 않는다.
 */
export function CalendarModal({ open, ...props }: CalendarModalProps) {
  if (!open) return null
  return <CalendarPanel {...props} />
}

export type CalendarEmbedProps = {
  islandId: number
  /** 캘린더 안에서 Esc를 눌렀는데 닫을 화면(입력·여행 화면)이 없을 때 부른다. 바깥 화면이 캘린더 칸을 접는다 */
  onClose: () => void
  /** 쓰던 내용(일정·여행·하루 기록 입력)이 생기거나 없어지면 알린다. 바깥 화면이 캘린더를 없애기 전에 물어볼 때 쓴다 */
  onDirtyChange?: (dirty: boolean) => void
}

/**
 * 다른 화면 안에 끼워 넣는 캘린더 (회의 구도의 캘린더 칸, specs/world.md "회의 구도"). 창으로 띄우는 CalendarModal과 내용·동작은 같고 아래만 다르다.
 * - 어두운 바탕과 [×]가 없고, 부모가 준 자리를 가득 채운다 (넘치면 이 안에서 스크롤).
 * - 창(role="dialog")이 아니라 구역(region)이고, 열릴 때 초점을 가져오지 않는다.
 * - Esc는 초점이 캘린더 안에 있을 때만 받는다: 안에 열린 입력 화면·여행 화면이 있으면 그것부터 닫고, 없으면 onClose를 부른다.
 *   초점이 밖에 있으면(채팅 입력칸 등) 바깥 화면의 Esc라 건드리지 않는다.
 * - 입력 화면과 다가오는 일정은 자리가 좁으므로 늘 달력 아래에 둔다.
 */
export function CalendarEmbed(props: CalendarEmbedProps) {
  return <CalendarPanel {...props} embedded />
}

type Editor =
  /** unsaved: 미리 채운 제목이 다른 곳에 남아 있지 않다 (AI 섬지기에게 말한 글자). 손대지 않아도 쓰던 내용으로 본다 */
  | { mode: 'create'; form: ScheduleForm; unsaved?: boolean }
  | { mode: 'view'; scheduleId: number }
  | { mode: 'edit'; schedule: Schedule }
  /** 오늘·지난 날짜를 눌렀을 때: 그 날의 하루 기록과 [이 날 일정 추가] */
  | { mode: 'day'; date: string }

/** "내 기록 보기" 토글. 모달을 다시 열어도 유지되도록 브라우저에 저장한다. */
const SHOW_RECORDS_KEY = 'haru.calendar.showDailyRecords'

function loadShowRecords(): boolean {
  try {
    return localStorage.getItem(SHOW_RECORDS_KEY) !== 'false'
  } catch {
    return true
  }
}

function saveShowRecords(value: boolean) {
  try {
    localStorage.setItem(SHOW_RECORDS_KEY, String(value))
  } catch {
    // 저장소를 못 쓰면 이번에 열린 동안만 기억한다.
  }
}

/** 이 너비보다 좁으면 입력 화면이 달력 아래에 열린다 (CalendarModal.module.css의 .body). */
const NARROW_QUERY = '(width < 840px)'

// FullCalendar에 넘기는 고정 옵션. 컴포넌트 안에서 만들면 다시 그릴 때마다 새 배열·객체가 되어 옵션이 바뀐 것으로 본다.
const CALENDAR_PLUGINS = [dayGridPlugin, interactionPlugin]
const HEADER_TOOLBAR = { left: 'prev,next today', center: 'title', right: '' }

function toEvent(schedule: Schedule): EventInput {
  return {
    id: String(schedule.id),
    title: schedule.title,
    allDay: schedule.allDay,
    // 종일 일정의 끝 날짜는 서버와 FullCalendar 모두 포함하지 않는 다음 날이라 그대로 넘긴다.
    start: (schedule.allDay ? schedule.startDate : schedule.startAt) ?? undefined,
    end: (schedule.allDay ? schedule.endDate : schedule.endAt) ?? undefined,
    classNames: schedule.editable ? [styles.mine ?? ''] : [],
  }
}

/** 여행 띠의 이벤트 id. 일정 id와 겹치지 않게 앞에 붙인다. */
const TRIP_EVENT_PREFIX = 'trip-'

/** 여행 기간을 여러 날에 걸친 띠로 (일정과 다른 색). 끝 날짜는 서버와 FullCalendar 모두 포함하지 않는 다음 날이다. */
function tripToEvent(trip: Trip): EventInput {
  return {
    id: `${TRIP_EVENT_PREFIX}${trip.id}`,
    title: `✈ ${trip.title}`,
    allDay: true,
    start: trip.startDate,
    end: trip.endDate,
    classNames: [styles.trip ?? ''],
  }
}

function editorKey(editor: Editor | null): string {
  if (!editor) return ''
  switch (editor.mode) {
    case 'create':
      return `create-${editor.form.start}`
    case 'view':
      return `view-${editor.scheduleId}`
    case 'edit':
      return `edit-${editor.schedule.id}`
    case 'day':
      return `day-${editor.date}`
  }
}

function CalendarPanel({
  islandId,
  onClose,
  newScheduleTitle,
  initialDate,
  embedded = false,
  onDirtyChange,
}: Omit<CalendarModalProps, 'open'> & {
  /** 다른 창 안에 끼워 넣은 것인지 (CalendarEmbed) */
  embedded?: boolean
  onDirtyChange?: (dirty: boolean) => void
}) {
  const headingId = useId()
  const panelRef = useRef<HTMLDivElement>(null)
  // 끼워 넣었을 때는 초점을 가져오지도 돌려주지도 않는다. 초점은 바깥 창이 맡는다.
  useDialogFocus(panelRef, !embedded)
  // 창으로 띄울 때와 다른 창에 끼워 넣을 때 달라지는 겉틀을 한곳에 모은다: 바탕, 패널 모양, 창인지 구역인지.
  const frame = embedded
    ? ({ wrapper: styles.embed, panel: styles.panelEmbedded, role: 'region' } as const)
    : ({ wrapper: styles.backdrop, panel: styles.panel, role: 'dialog' } as const)
  const sideRef = useRef<HTMLDivElement>(null)
  const upcomingRef = useRef<HTMLDivElement>(null)
  // 다가오는 일정에서 연 일정 번호. 목록 자리에 보기 화면이 열리면 누른 버튼이 사라져 초점을 잃으므로,
  // 열 때는 보기 화면으로 옮기고 닫으면 목록의 그 줄로 돌려준다.
  const openedFromUpcoming = useRef<number | null>(null)
  const [range, setRange] = useState<{ from: string; to: string } | null>(null)
  // 달력이 보여 주는 달 (range는 앞뒤 달 날짜까지 포함한 6주라 따로 둔다). 기분 모음이 이 달만 센다.
  const [month, setMonth] = useState<{ from: string; to: string } | null>(null)
  const [editorState, setEditorState] = useState<Editor | null>(() => {
    if (newScheduleTitle === undefined) return null
    const today = toDateString(new Date())
    return {
      mode: 'create',
      form: newScheduleForm(today, addDays(today, 1), newScheduleTitle),
      unsaved: newScheduleTitle.trim() !== '',
    }
  })
  // 화면을 연 횟수. 같은 날짜의 새 일정을 다시 열어도 입력값을 새로 시작하는 데 쓴다.
  const [openCount, setOpenCount] = useState(0)
  // 입력 화면에서 처음 값과 다르게 고친 것이 있는지.
  const [edited, setEdited] = useState(false)
  const [showRecords, setShowRecords] = useState(loadShowRecords)
  const [tab, setTab] = useState<'calendar' | 'trip'>('calendar')
  const [tripView, setTripViewState] = useState<TripView>({ mode: 'list' })
  const calendarRef = useRef<FullCalendar>(null)
  const schedules = useSchedules(islandId, range)
  const records = useDailyRecords(range, showRecords)
  const trips = useTrips(islandId, range)
  // 다가오는 일정은 보고 있는 달과 상관없이 오늘부터 2주다. 키가 scheduleKeys.island 아래라 실시간 알림·고치기 뒤에 함께 다시 불러온다.
  // 서버는 from·to를 한국 날짜로 자르고 화면은 브라우저 날짜로 보여 주므로, 앞뒤로 하루씩 넓혀 받고 목록이 브라우저 날짜로 2주를 거른다.
  // 한국과 다른 시간대의 차이는 하루보다 작아서, 어느 시간대에서도 화면의 2주가 빠지지 않는다.
  const today = toDateString(new Date())
  const upcomingRange = useMemo(
    () => ({ from: addDays(today, -1), to: addDays(today, UPCOMING_DAYS + 1) }),
    [today],
  )
  const upcoming = useSchedules(islandId, upcomingRange)
  useCalendarLiveUpdates(islandId)

  const events = useMemo(
    () => [...(trips.data ?? []).map(tripToEvent), ...(schedules.data ?? []).map(toEvent)],
    [schedules.data, trips.data],
  )
  const recordByDate = useMemo(() => {
    const map = new Map<string, DailyRecord>()
    if (showRecords) for (const record of records.data ?? []) map.set(record.date, record)
    return map
  }, [records.data, showRecords])
  const viewing =
    editorState?.mode === 'view'
      ? (schedules.data?.find((s) => s.id === editorState.scheduleId) ??
        upcoming.data?.find((s) => s.id === editorState.scheduleId))
      : undefined
  // 보고 있던 일정이 다시 불러온 목록에 없으면 (다른 섬원이 지웠거나 다른 달로 넘김) 보기 화면을 닫은 것으로 본다.
  // 다가오는 일정에서 연 일정은 보고 있는 달 밖에 있을 수 있어 그 목록에서도 찾는다.
  const editor = editorState?.mode === 'view' && !viewing ? null : editorState
  const openedKey = editorKey(editor)
  // 쓰던 내용이 있으면 닫거나 다른 화면으로 바꾸기 전에 한 번 묻는다.
  const dirty = edited || (editor?.mode === 'create' && editor.unsaved === true)

  const setEditor = (next: Editor | null) => {
    setEditorState(next)
    setOpenCount((count) => count + 1)
    setEdited(false)
  }

  const setTripView = (next: TripView) => {
    setTripViewState(next)
    setEdited(false)
  }

  // 끼워 넣은 바깥 창에 쓰던 내용이 있는지 알린다. 캘린더가 사라질 때는 없는 것으로 돌려놓는다.
  // 알림 함수는 ref로 읽는다: 부르는 쪽이 렌더마다 새 함수를 넘겨도 다시 알리지 않는다.
  const onDirtyChangeRef = useRef(onDirtyChange)
  useEffect(() => {
    onDirtyChangeRef.current = onDirtyChange
  })
  useEffect(() => {
    onDirtyChangeRef.current?.(dirty)
  }, [dirty])
  useEffect(() => () => onDirtyChangeRef.current?.(false), [])

  /** 쓰던 내용을 버려도 되는지. 쓰던 것이 없으면 묻지 않는다. */
  const canDiscard = useCallback(
    () => !dirty || window.confirm('쓰던 내용이 사라져요. 닫을까요?'),
    [dirty],
  )

  // Esc는 입력 화면(여행 탭에서는 목록이 아닌 화면)이 열려 있으면 그것부터 닫고, 아니면 모달을 닫는다.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      // 여행 화면의 메뉴·검색 결과가 먼저 Esc를 받아 닫았으면(preventDefault) 모달은 그대로 둔다.
      if (event.key !== 'Escape' || event.defaultPrevented) return
      // 끼워 넣었을 때는 초점이 캘린더 안에 있을 때만 받는다. 바깥 화면의 다른 Esc(채팅 입력칸에서 초점 빼기 등)에 함께 반응하지 않는다.
      if (embedded && !(event.target instanceof Node && panelRef.current?.contains(event.target)))
        return
      if (!canDiscard()) return
      if (tab === 'trip' && tripView.mode !== 'list') {
        setTripViewState({ mode: 'list' })
        setEdited(false)
      } else if (tab === 'calendar' && editor) {
        setEditorState(null)
        setEdited(false)
      } else {
        onClose()
      }
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [editor, onClose, canDiscard, tab, tripView.mode, embedded])

  /** 탭을 바꾸면 쓰던 내용이 있던 화면은 닫는다. 보던 여행·일정은 그대로 둔다. */
  const switchTab = (next: 'calendar' | 'trip') => {
    if (next === tab || !canDiscard()) return
    if (tab === 'trip' && (tripView.mode === 'create' || tripView.mode === 'edit')) {
      setTripViewState({ mode: 'list' })
    }
    if (tab === 'calendar' && editor && editor.mode !== 'view') setEditorState(null)
    setEdited(false)
    setTab(next)
  }

  // 창을 어디로 스크롤할지 정한다.
  // - 좁은 화면에서는 입력 화면이 달력 아래에 열리므로, 달력 탭에서 입력 화면이 열리거나 입력 화면이 열린 채 달력 탭으로 오면 그 화면이 보이게 내린다.
  // - 그 밖에 탭을 바꾸면 맨 위로 올린다. 앞 탭에서 내려 둔 만큼 내려간 채 열리면 제목·탭이 가려진다 (세로가 낮은 화면).
  const shownTab = useRef(tab)
  useEffect(() => {
    const tabChanged = shownTab.current !== tab
    shownTab.current = tab
    if (tab === 'calendar' && openedKey && (embedded || window.matchMedia(NARROW_QUERY).matches)) {
      sideRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    } else if (tabChanged) {
      panelRef.current?.scrollTo({ top: 0 })
    }
  }, [openedKey, tab, embedded])

  useEffect(() => {
    const lostFocus = () =>
      document.activeElement === null || document.activeElement === document.body
    if (openedKey) {
      if (openedFromUpcoming.current !== null && lostFocus()) {
        sideRef.current?.focus({ preventScroll: true })
      }
      return
    }
    const id = openedFromUpcoming.current
    openedFromUpcoming.current = null
    if (id === null || !lostFocus()) return
    // 그 일정이 지워졌거나 2주 밖으로 옮겨져 줄이 없으면 창 자체로 둔다 (창 밖으로 빠지지 않게).
    const row = upcomingRef.current?.querySelector<HTMLElement>(`[data-schedule-id="${id}"]`)
    ;(row ?? panelRef.current)?.focus()
  }, [openedKey])

  const close = () => {
    if (canDiscard()) onClose()
  }

  const onDatesSet = (info: DatesSetArg) => {
    const from = toDateString(info.start)
    const to = toDateString(info.end)
    setRange((prev) => (prev?.from === from && prev.to === to ? prev : { from, to }))
    const monthFrom = toDateString(info.view.currentStart)
    const monthTo = toDateString(info.view.currentEnd)
    setMonth((prev) =>
      prev?.from === monthFrom && prev.to === monthTo ? prev : { from: monthFrom, to: monthTo },
    )
    // 다른 달로 넘기면 보던 일정 화면을 닫는다. 닫지 않으면 그 달로 돌아왔을 때 닫혔던 화면이 저절로 다시 열린다.
    // 보기 화면에는 쓰던 내용이 없으므로 setEditor(쓰던 내용 표시도 지움)를 거치지 않고 상태만 바꾼다.
    setEditorState((prev) => (prev?.mode === 'view' ? null : prev))
  }

  const onDateClick = (info: DateClickArg) => {
    if (!canDiscard()) return
    // 오늘·지난 날짜는 하루 기록을 함께 보여 주고, 앞으로의 날짜는 바로 새 일정이다.
    if (showRecords && isWritableDate(info.dateStr)) {
      setEditor({ mode: 'day', date: info.dateStr })
    } else {
      setEditor({ mode: 'create', form: newScheduleForm(info.dateStr, addDays(info.dateStr, 1)) })
    }
  }

  const onEventClick = (info: EventClickArg) => {
    if (!canDiscard()) return
    // 여행 띠를 누르면 여행 탭에서 그 여행을 연다.
    if (info.event.id.startsWith(TRIP_EVENT_PREFIX)) {
      setEditor(null)
      setTripView({ mode: 'detail', tripId: Number(info.event.id.slice(TRIP_EVENT_PREFIX.length)) })
      setTab('trip')
      return
    }
    setEditor({ mode: 'view', scheduleId: Number(info.event.id) })
  }

  const renderDayCell = useCallback(
    (arg: DayCellContentArg) => {
      const record = recordByDate.get(toDateString(arg.date))
      const mood = record ? moodInfo(record.mood) : null
      return (
        <>
          {mood && (
            <span className={styles.dayMood} role="img" aria-label={`내 기분: ${mood.label}`}>
              {mood.emoji}
            </span>
          )}
          {/* "7일"에서 "일"을 빼고 숫자만 보여 준다. 칸이 좁아도 한 줄에 들어간다. */}
          {arg.dayNumberText.replace(/일$/, '')}
        </>
      )
    },
    [recordByDate],
  )

  // 오른쪽에 하루 화면을 연 날짜는 달력에서도 표시한다.
  const selectedDate = editorState?.mode === 'day' ? editorState.date : null
  const dayCellClassNames = useCallback(
    (arg: DayCellContentArg) =>
      selectedDate !== null && toDateString(arg.date) === selectedDate
        ? [styles.selectedDay ?? '']
        : [],
    [selectedDate],
  )

  const loadError = schedules.isError
    ? (getApiError(schedules.error)?.message ?? '일정을 불러오지 못했어요. 연결을 확인해 주세요.')
    : null

  return (
    <div
      className={frame.wrapper}
      // 바탕을 눌러 닫는 것은 창일 때만이다. 끼워 넣었을 때는 바탕이 없다.
      onClick={(event) => {
        if (!embedded && event.target === event.currentTarget) close()
      }}
    >
      <div
        ref={panelRef}
        className={frame.panel}
        role={frame.role}
        aria-modal={frame.role === 'dialog' ? 'true' : undefined}
        aria-labelledby={headingId}
        tabIndex={-1}
      >
        <header className={styles.header}>
          <h2 id={headingId} className={styles.title}>
            섬 캘린더
          </h2>
          <div className={styles.tabs} role="tablist" aria-label="캘린더 보기">
            <button
              type="button"
              role="tab"
              aria-selected={tab === 'calendar'}
              className={tab === 'calendar' ? styles.tabActive : styles.tab}
              onClick={() => switchTab('calendar')}
            >
              달력
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={tab === 'trip'}
              className={tab === 'trip' ? styles.tabActive : styles.tab}
              onClick={() => switchTab('trip')}
            >
              여행
            </button>
          </div>
          <div className={styles.headerActions}>
            {tab === 'calendar' && (
              <>
                <label className={styles.toggle}>
                  <input
                    type="checkbox"
                    checked={showRecords}
                    onChange={(event) => {
                      // 하루 기록을 쓰던 중에 끄면 그 화면이 닫히므로 먼저 묻는다.
                      if (!event.target.checked && editor?.mode === 'day' && !canDiscard()) return
                      setShowRecords(event.target.checked)
                      saveShowRecords(event.target.checked)
                      if (!event.target.checked && editor?.mode === 'day') setEditor(null)
                    }}
                  />
                  내 기록 보기
                </label>
                <button
                  type="button"
                  className={styles.primaryButton}
                  onClick={() => {
                    if (!canDiscard()) return
                    const today = toDateString(new Date())
                    setEditor({ mode: 'create', form: newScheduleForm(today, addDays(today, 1)) })
                  }}
                >
                  + 일정
                </button>
              </>
            )}
            {!embedded && (
              <button
                type="button"
                className={styles.closeButton}
                onClick={close}
                aria-label="캘린더 닫기"
              >
                ×
              </button>
            )}
          </div>
        </header>

        {tab === 'trip' && (
          <div className={styles.tripBody}>
            <TripTab
              islandId={islandId}
              view={tripView}
              onViewChange={setTripView}
              canDiscard={canDiscard}
              onDirtyChange={setEdited}
              onMakeSchedule={(title, date) => {
                // 메모를 쓰던 중이면 묻는다. 여행 탭을 떠나면 그 화면이 닫히기 때문이다.
                if (!canDiscard()) return
                setEditor({ mode: 'create', form: newScheduleForm(date, addDays(date, 1), title) })
                setTab('calendar')
                // 달력도 그 날짜가 있는 달로 넘긴다. 보던 여행은 그대로라 여행 탭으로 돌아오면 이어서 본다.
                calendarRef.current?.getApi().gotoDate(date)
              }}
            />
          </div>
        )}

        <div className={styles.body} hidden={tab !== 'calendar'}>
          <div className={styles.calendar}>
            {loadError && (
              <p className={styles.error} role="alert">
                {loadError}
              </p>
            )}
            <FullCalendar
              ref={calendarRef}
              plugins={CALENDAR_PLUGINS}
              initialView="dayGridMonth"
              initialDate={initialDate}
              locale={koLocale}
              height="auto"
              headerToolbar={HEADER_TOOLBAR}
              dayMaxEvents={3}
              // 내 일정·남의 일정 색이 보이도록 하루 안의 시간 일정도 띠로 그린다.
              eventDisplay="block"
              // 밤늦게 시작해 새벽에 끝나는 일정은 시작한 날에만 보인다 (오전 9시 전에 끝나면).
              nextDayThreshold="09:00:00"
              events={events}
              dayCellContent={renderDayCell}
              dayCellClassNames={dayCellClassNames}
              datesSet={onDatesSet}
              dateClick={onDateClick}
              eventClick={onEventClick}
            />
            {/* 달을 넘긴 직후 받는 동안에는 앞 달 기록(keepPreviousData)이라, 새 달을 받을 때까지 그리지 않는다. */}
            {showRecords && month && records.data && !records.isPlaceholderData && (
              <MoodSummary records={records.data} month={month} />
            )}
            <p className={styles.hint}>
              {showRecords
                ? '날짜를 누르면 하루 기록과 새 일정, 일정을 누르면 자세히 볼 수 있어요.'
                : '날짜를 누르면 새 일정, 일정을 누르면 자세히 볼 수 있어요.'}
            </p>
          </div>

          {/* 입력 화면이 없을 때는 그 자리(좁으면 달력 아래)에 다가오는 일정을 보여 준다. */}
          {!editor && (
            <div className={styles.side} ref={upcomingRef}>
              <UpcomingSchedules
                schedules={upcoming.isPlaceholderData ? undefined : upcoming.data}
                loadFailed={upcoming.isError}
                today={today}
                onOpen={(schedule) => {
                  openedFromUpcoming.current = schedule.id
                  setEditor({ mode: 'view', scheduleId: schedule.id })
                }}
              />
            </div>
          )}
          {editor && (
            <div className={styles.side} ref={sideRef} tabIndex={-1}>
              {editor.mode === 'day' && (
                <div className={styles.day}>
                  <h3 className={styles.editorTitle}>{formatDate(editor.date)}</h3>
                  <DailyRecordPanel
                    key={editor.date}
                    date={editor.date}
                    record={recordByDate.get(editor.date)}
                    // 달을 넘긴 직후에는 이전 달 기록을 임시로 들고 있다. 이때 쓰기 화면을 열면 있던 기록을 모르고 덮어쓴다.
                    loading={records.isPending || records.isPlaceholderData}
                    loadFailed={records.isError}
                    onDirtyChange={setEdited}
                  />
                  <div className={styles.actions}>
                    <button
                      type="button"
                      className={styles.secondaryButton}
                      onClick={() => {
                        if (!canDiscard()) return
                        setEditor({
                          mode: 'create',
                          form: newScheduleForm(editor.date, addDays(editor.date, 1)),
                        })
                      }}
                    >
                      + 이 날 일정 추가
                    </button>
                    <button
                      type="button"
                      className={styles.secondaryButton}
                      onClick={() => {
                        if (canDiscard()) setEditor(null)
                      }}
                    >
                      닫기
                    </button>
                  </div>
                </div>
              )}
              {editor.mode === 'create' && (
                <ScheduleFormPanel
                  // 새 일정을 다시 열면 입력값을 새로 시작한다.
                  key={`${openedKey}-${openCount}`}
                  islandId={islandId}
                  initialForm={editor.form}
                  onSaved={() => setEditor(null)}
                  onCancel={() => setEditor(null)}
                  onDirtyChange={setEdited}
                />
              )}
              {editor.mode === 'edit' && (
                <ScheduleFormPanel
                  key={openedKey}
                  islandId={islandId}
                  initialForm={scheduleToForm(editor.schedule)}
                  scheduleId={editor.schedule.id}
                  onSaved={(saved) => setEditor({ mode: 'view', scheduleId: saved.id })}
                  onCancel={() => setEditor({ mode: 'view', scheduleId: editor.schedule.id })}
                  onDirtyChange={setEdited}
                />
              )}
              {viewing && (
                <ScheduleDetail
                  key={openedKey}
                  islandId={islandId}
                  schedule={viewing}
                  onEdit={() => setEditor({ mode: 'edit', schedule: viewing })}
                  onClose={() => setEditor(null)}
                />
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
