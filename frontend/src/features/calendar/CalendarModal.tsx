import type { DatesSetArg, EventClickArg, EventInput } from '@fullcalendar/core'
import koLocale from '@fullcalendar/core/locales/ko'
import dayGridPlugin from '@fullcalendar/daygrid'
import interactionPlugin, { type DateClickArg } from '@fullcalendar/interaction'
import FullCalendar from '@fullcalendar/react'
import { useEffect, useId, useMemo, useState } from 'react'
import { getApiError } from '@/shared/api'
import { toDateString } from '@/shared/lib'
import type { Schedule } from './api'
import { useSchedules } from './queries'
import { addDays, newScheduleForm, scheduleToForm, type ScheduleForm } from './scheduleForm'
import { ScheduleDetail, ScheduleFormPanel } from './ScheduleEditor'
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
}

/**
 * 공유 캘린더 모달 (specs/calendar.md). 게시판 오브젝트와 화면 구석의 바로가기 버튼이 같은 모달을 연다.
 * 3D 화면 위에 띄우는 2D UI이고, 열 때마다 처음 상태로 시작하도록 닫혀 있으면 안쪽을 그리지 않는다.
 */
export function CalendarModal({ open, ...props }: CalendarModalProps) {
  if (!open) return null
  return <CalendarPanel {...props} />
}

type Editor =
  | { mode: 'create'; form: ScheduleForm }
  | { mode: 'view'; scheduleId: number }
  | { mode: 'edit'; schedule: Schedule }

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

function CalendarPanel({ islandId, onClose, newScheduleTitle }: Omit<CalendarModalProps, 'open'>) {
  const headingId = useId()
  const [range, setRange] = useState<{ from: string; to: string } | null>(null)
  const [editorState, setEditor] = useState<Editor | null>(() => {
    if (newScheduleTitle === undefined) return null
    const today = toDateString(new Date())
    return { mode: 'create', form: newScheduleForm(today, addDays(today, 1), newScheduleTitle) }
  })
  const schedules = useSchedules(islandId, range)

  const events = useMemo(() => (schedules.data ?? []).map(toEvent), [schedules.data])
  const viewing =
    editorState?.mode === 'view'
      ? schedules.data?.find((s) => s.id === editorState.scheduleId)
      : undefined
  // 보고 있던 일정이 다시 불러온 목록에 없으면 (다른 섬원이 지웠거나 다른 달로 넘김) 보기 화면을 닫은 것으로 본다.
  const editor = editorState?.mode === 'view' && !viewing ? null : editorState

  // Esc는 입력 화면이 열려 있으면 그것부터 닫고, 아니면 모달을 닫는다.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      if (editor) setEditor(null)
      else onClose()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [editor, onClose])

  const onDatesSet = (info: DatesSetArg) => {
    const from = toDateString(info.start)
    const to = toDateString(info.end)
    setRange((prev) => (prev?.from === from && prev.to === to ? prev : { from, to }))
    // 다른 달로 넘기면 보던 일정 화면을 닫는다. 닫지 않으면 그 달로 돌아왔을 때 닫혔던 화면이 저절로 다시 열린다.
    setEditor((prev) => (prev?.mode === 'view' ? null : prev))
  }

  const onDateClick = (info: DateClickArg) => {
    setEditor({ mode: 'create', form: newScheduleForm(info.dateStr, addDays(info.dateStr, 1)) })
  }

  const onEventClick = (info: EventClickArg) => {
    setEditor({ mode: 'view', scheduleId: Number(info.event.id) })
  }

  const loadError = schedules.isError
    ? (getApiError(schedules.error)?.message ?? '일정을 불러오지 못했어요. 연결을 확인해 주세요.')
    : null

  return (
    <div
      className={styles.backdrop}
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
    >
      <div className={styles.panel} role="dialog" aria-modal="true" aria-labelledby={headingId}>
        <header className={styles.header}>
          <h2 id={headingId} className={styles.title}>
            섬 캘린더
          </h2>
          <div className={styles.headerActions}>
            <button
              type="button"
              className={styles.primaryButton}
              onClick={() => {
                const today = toDateString(new Date())
                setEditor({ mode: 'create', form: newScheduleForm(today, addDays(today, 1)) })
              }}
            >
              + 일정
            </button>
            <button
              type="button"
              className={styles.closeButton}
              onClick={onClose}
              aria-label="캘린더 닫기"
            >
              ×
            </button>
          </div>
        </header>

        <div className={styles.body}>
          <div className={styles.calendar}>
            {loadError && (
              <p className={styles.error} role="alert">
                {loadError}
              </p>
            )}
            <FullCalendar
              plugins={[dayGridPlugin, interactionPlugin]}
              initialView="dayGridMonth"
              locale={koLocale}
              height="auto"
              headerToolbar={{ left: 'prev,next today', center: 'title', right: '' }}
              dayMaxEvents={3}
              events={events}
              datesSet={onDatesSet}
              dateClick={onDateClick}
              eventClick={onEventClick}
            />
            <p className={styles.hint}>날짜를 누르면 새 일정, 일정을 누르면 자세히 볼 수 있어요.</p>
          </div>

          {editor && (
            <div className={styles.side}>
              {editor.mode === 'create' && (
                <ScheduleFormPanel
                  // 다른 날짜를 누르면 입력값을 새로 시작한다.
                  key={`create-${editor.form.start}`}
                  islandId={islandId}
                  initialForm={editor.form}
                  onSaved={() => setEditor(null)}
                  onCancel={() => setEditor(null)}
                />
              )}
              {editor.mode === 'edit' && (
                <ScheduleFormPanel
                  key={`edit-${editor.schedule.id}`}
                  islandId={islandId}
                  initialForm={scheduleToForm(editor.schedule)}
                  scheduleId={editor.schedule.id}
                  onSaved={(saved) => setEditor({ mode: 'view', scheduleId: saved.id })}
                  onCancel={() => setEditor({ mode: 'view', scheduleId: editor.schedule.id })}
                />
              )}
              {viewing && (
                <ScheduleDetail
                  key={`view-${viewing.id}`}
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
