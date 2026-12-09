import { useId, useState, type FormEvent } from 'react'
import { getApiError } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import type { DailyRecord, Mood } from './api'
import { CONTENT_MAX_LENGTH, contentLength, isWritableDate, moodInfo, MOODS } from './moods'
import { useDeleteDailyRecord, usePutDailyRecord } from './queries'
import styles from './DailyRecordPanel.module.css'

export type DailyRecordPanelProps = {
  /** 'YYYY-MM-DD' */
  date: string
  /** 그 날짜의 내 기록. 없으면 undefined */
  record: DailyRecord | undefined
  /** 기록 목록을 아직 불러오는 중이면 true */
  loading?: boolean
  /** 기록 목록을 불러오지 못했으면 true. 있던 기록을 모르고 덮어쓰지 않도록 쓰기 화면을 열지 않는다. */
  loadFailed?: boolean
  /** 쓰던 내용이 처음과 달라졌는지 알린다. 닫기 전에 한 번 물어볼 때 쓴다. */
  onDirtyChange?: (dirty: boolean) => void
}

/**
 * 하루 기록 보기·쓰기 (specs/record.md). 기록이 있으면 보기, 없으면 바로 쓰기 화면이다.
 * 오늘과 지난 날짜만 쓸 수 있다.
 */
export function DailyRecordPanel({
  date,
  record,
  loading,
  loadFailed,
  onDirtyChange,
}: DailyRecordPanelProps) {
  if (!isWritableDate(date)) {
    return (
      <section className={styles.panel} aria-label="하루 기록">
        <h3 className={styles.heading}>하루 기록</h3>
        <p className={styles.muted}>하루 기록은 오늘과 지난 날짜에만 쓸 수 있어요.</p>
      </section>
    )
  }
  if (loadFailed && !record) {
    return (
      <section className={styles.panel} aria-label="하루 기록">
        <h3 className={styles.heading}>하루 기록</h3>
        <p className={styles.error} role="alert">
          기록을 불러오지 못했어요. 연결을 확인하고 다시 열어 주세요.
        </p>
      </section>
    )
  }
  if (loading) {
    return (
      <section className={styles.panel} aria-label="하루 기록">
        <h3 className={styles.heading}>하루 기록</h3>
        <p className={styles.muted}>
          <HaruLoader label="불러오는 중" />
        </p>
      </section>
    )
  }
  // 기록이 생기거나 지워지면 보기 ↔ 쓰기 화면을 새로 시작한다.
  return (
    <RecordBody
      key={`${date}-${record ? 'saved' : 'empty'}`}
      date={date}
      record={record}
      onDirtyChange={onDirtyChange}
    />
  )
}

function RecordBody({
  date,
  record,
  onDirtyChange,
}: {
  date: string
  record: DailyRecord | undefined
  onDirtyChange?: (dirty: boolean) => void
}) {
  const [editing, setEditing] = useState(record === undefined)
  const [confirming, setConfirming] = useState(false)
  const deleteRecord = useDeleteDailyRecord()

  if (editing) {
    return (
      <RecordForm
        date={date}
        record={record}
        onDirtyChange={onDirtyChange}
        onDone={() => setEditing(false)}
        onCancel={record ? () => setEditing(false) : undefined}
      />
    )
  }
  if (!record) return null

  const info = moodInfo(record.mood)
  const deleteError = deleteRecord.isError
    ? (getApiError(deleteRecord.error)?.message ??
      '지우지 못했어요. 연결을 확인하고 다시 해 주세요.')
    : null

  return (
    <section className={styles.panel} aria-label="하루 기록">
      <h3 className={styles.heading}>하루 기록</h3>
      <p className={styles.saved}>
        <span className={styles.bigEmoji} aria-hidden="true">
          {info.emoji}
        </span>
        <span>{info.label}</span>
      </p>
      {record.content && <p className={styles.content}>{record.content}</p>}

      {confirming ? (
        <div className={styles.confirm}>
          <p className={styles.text}>이 날의 기록을 지울까요?</p>
          <div className={styles.actions}>
            <button
              type="button"
              className={styles.dangerButton}
              disabled={deleteRecord.isPending}
              onClick={() => deleteRecord.mutate(date)}
            >
              {deleteRecord.isPending ? '지우는 중' : '지우기'}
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
          <button type="button" className={styles.primaryButton} onClick={() => setEditing(true)}>
            고치기
          </button>
          <button type="button" className={styles.dangerButton} onClick={() => setConfirming(true)}>
            지우기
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

type FieldError = { field: 'mood' | 'content' | null; message: string }

function toFieldError(error: unknown): FieldError {
  const apiError = getApiError(error)
  if (!apiError)
    return { field: null, message: '저장하지 못했어요. 연결을 확인하고 다시 해 주세요.' }
  const fieldError = apiError.fieldErrors?.find((e) => e.field === 'mood' || e.field === 'content')
  if (fieldError)
    return { field: fieldError.field as 'mood' | 'content', message: fieldError.message }
  return { field: null, message: apiError.message }
}

function RecordForm({
  date,
  record,
  onDirtyChange,
  onDone,
  onCancel,
}: {
  date: string
  record: DailyRecord | undefined
  onDirtyChange?: (dirty: boolean) => void
  onDone: () => void
  /** 이미 있는 기록을 고칠 때만 있다 */
  onCancel?: () => void
}) {
  const moodLabelId = useId()
  const contentId = useId()
  const contentErrorId = useId()
  const initial = { mood: record?.mood ?? null, content: record?.content ?? '' }
  const [mood, setMood] = useState<Mood | null>(initial.mood)
  const [content, setContent] = useState(initial.content)
  const [error, setError] = useState<FieldError | null>(null)
  const putRecord = usePutDailyRecord()
  const length = contentLength(content)

  const change = (next: { mood: Mood | null; content: string }) => {
    setMood(next.mood)
    setContent(next.content)
    setError(null)
    onDirtyChange?.(next.mood !== initial.mood || next.content !== initial.content)
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (!mood) {
      setError({ field: 'mood', message: '오늘의 기분을 골라 주세요.' })
      return
    }
    if (length > CONTENT_MAX_LENGTH) {
      setError({ field: 'content', message: `한 줄은 ${CONTENT_MAX_LENGTH}자까지 쓸 수 있어요.` })
      return
    }
    const trimmed = content.trim()
    putRecord.mutate(
      { date, input: { mood, content: trimmed === '' ? null : trimmed } },
      {
        onSuccess: () => {
          onDirtyChange?.(false)
          onDone()
        },
        onError: (e) => setError(toFieldError(e)),
      },
    )
  }

  return (
    <form className={styles.panel} onSubmit={submit} noValidate aria-label="하루 기록 쓰기">
      <h3 className={styles.heading}>하루 기록</h3>

      <p id={moodLabelId} className={styles.label}>
        기분
      </p>
      <div className={styles.moods} role="radiogroup" aria-labelledby={moodLabelId}>
        {MOODS.map((item) => (
          <button
            key={item.mood}
            type="button"
            role="radio"
            aria-checked={mood === item.mood}
            aria-label={item.label}
            title={item.label}
            className={mood === item.mood ? styles.moodSelected : styles.mood}
            onClick={() => change({ mood: item.mood, content })}
          >
            {item.emoji}
          </button>
        ))}
      </div>
      {error?.field === 'mood' && (
        <p className={styles.error} role="alert">
          {error.message}
        </p>
      )}

      <label htmlFor={contentId} className={styles.labelRow}>
        한 줄 (없어도 돼요)
        <span className={length > CONTENT_MAX_LENGTH ? styles.counterOver : styles.counter}>
          {length}/{CONTENT_MAX_LENGTH}
        </span>
      </label>
      <input
        id={contentId}
        className={styles.input}
        value={content}
        onChange={(event) => change({ mood, content: event.target.value })}
        placeholder="오늘 하루를 한 줄로"
        aria-invalid={error?.field === 'content'}
        aria-describedby={error?.field === 'content' ? contentErrorId : undefined}
      />
      {error?.field === 'content' && (
        <p id={contentErrorId} className={styles.error} role="alert">
          {error.message}
        </p>
      )}
      {error?.field === null && (
        <p className={styles.error} role="alert">
          {error.message}
        </p>
      )}

      <div className={styles.actions}>
        <button type="submit" className={styles.primaryButton} disabled={putRecord.isPending}>
          {putRecord.isPending ? (
            <HaruLoader size="inline" tone="onColor" label="저장하는 중" />
          ) : (
            '저장'
          )}
        </button>
        {onCancel && (
          <button
            type="button"
            className={styles.secondaryButton}
            onClick={() => {
              onDirtyChange?.(false)
              onCancel()
            }}
          >
            취소
          </button>
        )}
      </div>
    </form>
  )
}
