import { useId, useState, type FormEvent } from 'react'
import { getApiError } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import type { Schedule } from './api'
import { useCreateSchedule, useDeleteSchedule, useUpdateSchedule } from './queries'
import {
  formatPeriod,
  formToInput,
  TITLE_MAX_LENGTH,
  titleLength,
  toggleAllDay,
  validateScheduleForm,
  type FormError,
  type ScheduleForm,
} from './scheduleForm'
import styles from './CalendarModal.module.css'

/** 요청 실패를 화면 문구로. 입력칸 오류(fieldErrors)는 그 입력칸 아래에, 나머지는 폼 아래에 보여 준다. */
function toFormError(error: unknown): FormError | { field: null; message: string } {
  const apiError = getApiError(error)
  if (!apiError) {
    return { field: null, message: '저장하지 못했어요. 연결을 확인하고 다시 해 주세요.' }
  }
  const titleError = apiError.fieldErrors?.find((fieldError) => fieldError.field === 'title')
  if (titleError) return { field: 'title', message: titleError.message }
  return { field: null, message: apiError.message }
}

type ScheduleFormPanelProps = {
  islandId: number
  initialForm: ScheduleForm
  /** 고칠 일정. 없으면 새 일정을 추가한다. */
  scheduleId?: number
  onSaved: (schedule: Schedule) => void
  onCancel: () => void
  /** 입력값이 처음과 달라졌는지 알린다. 닫기 전에 한 번 물어볼 때 쓴다. */
  onDirtyChange?: (dirty: boolean) => void
}

/** 일정 추가·수정 입력 화면. 수정도 모든 값을 다시 보낸다 (specs/calendar.md "요청"). */
export function ScheduleFormPanel({
  islandId,
  initialForm,
  scheduleId,
  onSaved,
  onCancel,
  onDirtyChange,
}: ScheduleFormPanelProps) {
  const titleId = useId()
  const titleErrorId = useId()
  const periodErrorId = useId()
  const [form, setForm] = useState(initialForm)
  const [error, setError] = useState<ReturnType<typeof toFormError> | null>(null)
  const createSchedule = useCreateSchedule(islandId)
  const updateSchedule = useUpdateSchedule(islandId)
  const saving = createSchedule.isPending || updateSchedule.isPending
  const editing = scheduleId !== undefined

  const length = titleLength(form.title)
  const titleError = error?.field === 'title' ? error.message : null
  const periodError = error?.field === 'period' ? error.message : null
  const otherError = error?.field === null ? error.message : null

  const change = (next: ScheduleForm) => {
    setForm(next)
    setError(null)
    onDirtyChange?.(
      next.title !== initialForm.title ||
        next.allDay !== initialForm.allDay ||
        next.start !== initialForm.start ||
        next.end !== initialForm.end,
    )
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    const invalid = validateScheduleForm(form)
    if (invalid) {
      setError(invalid)
      return
    }
    const input = formToInput(form)
    const handlers = { onSuccess: onSaved, onError: (e: unknown) => setError(toFormError(e)) }
    if (editing) {
      updateSchedule.mutate({ scheduleId, input }, handlers)
    } else {
      createSchedule.mutate(input, handlers)
    }
  }

  return (
    <form className={styles.editor} onSubmit={submit} noValidate>
      <h3 className={styles.editorTitle}>{editing ? '일정 고치기' : '새 일정'}</h3>

      <label htmlFor={titleId} className={styles.label}>
        제목
        <span className={length > TITLE_MAX_LENGTH ? styles.counterOver : styles.counter}>
          {length}/{TITLE_MAX_LENGTH}
        </span>
      </label>
      <input
        id={titleId}
        className={styles.input}
        value={form.title}
        onChange={(event) => change({ ...form, title: event.target.value })}
        aria-invalid={titleError !== null}
        aria-describedby={titleError ? titleErrorId : undefined}
        autoFocus
      />
      {titleError && (
        <p id={titleErrorId} className={styles.error} role="alert">
          {titleError}
        </p>
      )}

      <label className={styles.checkbox}>
        <input
          type="checkbox"
          checked={form.allDay}
          onChange={(event) => change(toggleAllDay(form, event.target.checked))}
        />
        하루 종일
      </label>

      <div className={styles.period}>
        <label className={styles.label}>
          시작
          <input
            type={form.allDay ? 'date' : 'datetime-local'}
            className={styles.input}
            value={form.start}
            onChange={(event) => change({ ...form, start: event.target.value })}
            aria-invalid={periodError !== null}
            aria-describedby={periodError ? periodErrorId : undefined}
          />
        </label>
        <label className={styles.label}>
          {form.allDay ? '마지막 날' : '끝'}
          <input
            type={form.allDay ? 'date' : 'datetime-local'}
            className={styles.input}
            value={form.end}
            min={form.start}
            onChange={(event) => change({ ...form, end: event.target.value })}
            aria-invalid={periodError !== null}
            aria-describedby={periodError ? periodErrorId : undefined}
          />
        </label>
      </div>
      {periodError && (
        <p id={periodErrorId} className={styles.error} role="alert">
          {periodError}
        </p>
      )}
      {otherError && (
        <p className={styles.error} role="alert">
          {otherError}
        </p>
      )}

      <div className={styles.actions}>
        <button type="submit" className={styles.primaryButton} disabled={saving}>
          {saving ? <HaruLoader size="inline" tone="onColor" label="저장하는 중" /> : '저장'}
        </button>
        <button type="button" className={styles.secondaryButton} onClick={onCancel}>
          취소
        </button>
      </div>
    </form>
  )
}

type ScheduleDetailProps = {
  islandId: number
  schedule: Schedule
  onEdit: () => void
  onClose: () => void
}

/**
 * 일정 보기. 수정·삭제 버튼은 서버가 준 editable·deletable대로만 보여 준다 (권한 판단은 서버).
 * 섬장은 남의 일정을 지울 수만 있다.
 */
export function ScheduleDetail({ islandId, schedule, onEdit, onClose }: ScheduleDetailProps) {
  const [confirming, setConfirming] = useState(false)
  const deleteSchedule = useDeleteSchedule(islandId)
  const deleteError = deleteSchedule.isError
    ? (getApiError(deleteSchedule.error)?.message ??
      '지우지 못했어요. 연결을 확인하고 다시 해 주세요.')
    : null

  return (
    <section className={styles.editor} aria-label="일정 보기">
      <h3 className={styles.editorTitle}>{schedule.title}</h3>
      <p className={styles.detailText}>{formatPeriod(schedule)}</p>
      <p className={styles.detailMeta}>{schedule.authorName}</p>

      {confirming ? (
        <div className={styles.confirm}>
          <p className={styles.detailText}>이 일정을 지울까요? 섬원 모두의 캘린더에서 사라져요.</p>
          <div className={styles.actions}>
            <button
              type="button"
              className={styles.dangerButton}
              disabled={deleteSchedule.isPending}
              onClick={() => deleteSchedule.mutate(schedule.id, { onSuccess: onClose })}
            >
              {deleteSchedule.isPending ? '지우는 중' : '지우기'}
            </button>
            <button
              type="button"
              className={styles.secondaryButton}
              onClick={() => setConfirming(false)}
            >
              그만두기
            </button>
          </div>
        </div>
      ) : (
        <div className={styles.actions}>
          {schedule.editable && (
            <button type="button" className={styles.primaryButton} onClick={onEdit}>
              고치기
            </button>
          )}
          {schedule.deletable && (
            <button
              type="button"
              className={styles.dangerButton}
              onClick={() => setConfirming(true)}
            >
              지우기
            </button>
          )}
          <button type="button" className={styles.secondaryButton} onClick={onClose}>
            닫기
          </button>
        </div>
      )}
      {deleteError && (
        <p className={styles.error} role="alert">
          {deleteError}
        </p>
      )}
    </section>
  )
}
