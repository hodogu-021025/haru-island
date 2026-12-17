import { useCallback, useEffect, useId, useState } from 'react'
import { useCreateSchedule } from '@/features/calendar'
import { HaruLoader } from '@/shared/ui'
import {
  MAX_INPUT_LENGTH,
  toDraftFailure,
  toRegisterErrorMessage,
  type DraftFailure,
  type ScheduleQueryResult,
} from './api'
import {
  draftToForm,
  formToSchedule,
  pastNotice,
  toggleAllDay,
  validateForm,
  type DraftForm,
} from './draftForm'
import { formatScheduleWhen } from './queryFormat'
import { useAskSchedules, useCreateScheduleDraft } from './queries'
import { useSpeechRecognition } from './useSpeechRecognition'
import styles from './AiWindow.module.css'

export type AiWindowProps = {
  open: boolean
  islandId: number
  onClose: () => void
  /**
   * AI가 422·429·503으로 실패했을 때 일반 일정 추가 화면을 연다. 인식한 글자를 제목으로 넘긴다 (specs/ai.md).
   * 캘린더 모달에 `newScheduleTitle={title}`로 넘겨 열면 일정 추가 화면이 그 제목으로 열린다. 부른 뒤 AI 창은 스스로 닫힌다.
   * 429(횟수 제한)는 바로 부르지 않고, 이유를 보여 준 뒤 [캘린더에서 직접 추가하기]를 누르면 부른다.
   * 넘기지 않으면 AI 창 안에서 말한 내용과 "캘린더에서 직접 추가해 주세요" 안내만 보여 준다.
   */
  onFallbackToScheduleForm?: (title: string) => void
  /**
   * 캘린더 모달을 연다 (newScheduleTitle 없이, 이번 주가 보이는 처음 화면). 일정 조회 답의 [캘린더에서 보기]와,
   * 조회가 422·429·503으로 실패했을 때 쓴다. 부른 뒤 AI 창은 스스로 닫힌다. 넘기지 않으면 [캘린더에서 보기]를 숨기고 안내만 보여 준다.
   */
  /** 캘린더 모달을 연다. from('YYYY-MM-DD')이 있으면 그 날이 든 달을 보여 준다. */
  onOpenCalendar?: (from?: string) => void
}

/**
 * AI 섬지기 창. 섬지기에게 말을 걸거나 AI 버튼을 누르면 열린다 (specs/ai.md 1~5번).
 * 열 때마다 처음 상태로 시작하도록, 닫혀 있으면 안쪽 화면을 그리지 않는다.
 */
export function AiWindow({ open, ...props }: AiWindowProps) {
  if (!open) return null
  return <AiWindowPanel {...props} />
}

const NOTICE_KEY = 'haru.ai.notice-confirmed.v1'

function readNoticeConfirmed(): boolean {
  try {
    return localStorage.getItem(NOTICE_KEY) === 'true'
  } catch {
    return false
  }
}

/**
 * 실패했을 때 일정 제목으로 넘기는 글자. 서버가 줄바꿈 든 제목을 400으로 막으므로
 * 초안 제목처럼 공백 하나로 바꾼다 (specs/ai.md).
 */
function toFallbackTitle(input: string): string {
  return input.replace(/(?:\r\n|[\n\v\f\r\u0085\u2028\u2029])+/g, ' ').trim()
}

type Step =
  | { name: 'input' }
  | { name: 'confirm'; form: DraftForm }
  | { name: 'fallback'; failure: DraftFailure; mode: 'draft' | 'query' }
  | { name: 'done'; title: string }
  | { name: 'answer'; result: ScheduleQueryResult }

function AiWindowPanel({
  islandId,
  onClose,
  onFallbackToScheduleForm,
  onOpenCalendar,
}: Omit<AiWindowProps, 'open'>) {
  const titleId = useId()
  const inputId = useId()
  const [noticeConfirmed, setNoticeConfirmed] = useState(readNoticeConfirmed)
  const [text, setText] = useState('')
  const [step, setStep] = useState<Step>({ name: 'input' })
  const [requestError, setRequestError] = useState<string | null>(null)

  const appendFinal = useCallback((spoken: string) => {
    setText((prev) => (prev ? `${prev} ${spoken}` : spoken).slice(0, MAX_INPUT_LENGTH))
  }, [])
  const speech = useSpeechRecognition({ onFinal: appendFinal })
  const createDraft = useCreateScheduleDraft(islandId)
  const askSchedules = useAskSchedules(islandId)
  const register = useCreateSchedule(islandId)
  const busy = createDraft.isPending || askSchedules.isPending

  // 안내를 확인한 뒤에는 창이 열리자마자 듣기 시작한다.
  const { supported, start } = speech
  useEffect(() => {
    if (noticeConfirmed && supported) start()
  }, [noticeConfirmed, supported, start])

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  const confirmNotice = () => {
    try {
      localStorage.setItem(NOTICE_KEY, 'true')
    } catch {
      // 저장하지 못하면 다음에 다시 안내할 뿐이다.
    }
    setNoticeConfirmed(true)
  }

  const requestDraft = () => {
    const input = text.trim()
    // 듣는 중에는 보내지 않는다: 멈춘 뒤에 도착하는 마지막 문장이 요청에서 빠질 수 있다.
    if (!input || busy || speech.listening) return
    setRequestError(null)
    createDraft.mutate(input, {
      onSuccess: (draft) => setStep({ name: 'confirm', form: draftToForm(draft) }),
      onError: (error) => {
        const failure = toDraftFailure(error)
        if (failure.kind === 'error') {
          setRequestError(failure.message)
          return
        }
        // 실패해도 말한 내용은 버리지 않는다: 일반 일정 추가 화면에 제목으로 넣어 둔다.
        // 횟수 제한(429)은 다시 해도 같으니 이유를 먼저 보여 주고, 버튼으로 넘어가게 한다.
        if (onFallbackToScheduleForm && !failure.rateLimited) {
          onFallbackToScheduleForm(toFallbackTitle(input))
          onClose()
          return
        }
        setStep({ name: 'fallback', failure, mode: 'draft' })
      },
    })
  }

  // [일정 물어보기]: 답과 서버가 실제로 조회한 목록을 함께 보여 준다.
  const requestQuery = () => {
    const input = text.trim()
    if (!input || busy || speech.listening) return
    setRequestError(null)
    askSchedules.mutate(input, {
      onSuccess: (result) => setStep({ name: 'answer', result }),
      onError: (error) => {
        const failure = toDraftFailure(error)
        if (failure.kind === 'error') {
          setRequestError(failure.message)
          return
        }
        // AI가 안 되면 캘린더를 직접 열어 보게 한다 (specs/ai.md "일정 조회"). 횟수 제한(429)은 이유를 먼저 보여 준다.
        if (onOpenCalendar && !failure.rateLimited) {
          onOpenCalendar()
          onClose()
          return
        }
        setStep({ name: 'fallback', failure, mode: 'query' })
      },
    })
  }

  // [캘린더에서 보기]
  // 조회한 기간이 든 달을 보여 준다 ("다음 달 일정"을 물었는데 이번 달이 열리지 않게).
  const openCalendar = () => {
    if (!onOpenCalendar) return
    onOpenCalendar(step.name === 'answer' ? step.result.from : undefined)
    onClose()
  }

  // 횟수 제한 안내의 [캘린더에서 직접 추가하기]·[캘린더 열기]: 자동으로 넘어갈 때와 같은 곳으로 간다.
  const continueInCalendar = (mode: 'draft' | 'query') => {
    if (mode === 'draft') onFallbackToScheduleForm?.(toFallbackTitle(text.trim()))
    else onOpenCalendar?.()
    onClose()
  }

  // [다시 말하기]: 입력 화면으로 돌아가며 바로 다시 듣는다.
  const backToInput = () => {
    setStep({ name: 'input' })
    setRequestError(null)
    register.reset()
    if (supported) start()
  }

  // [등록]: 확인한 값을 일반 일정 생성 API로 보낸다 (specs/ai.md 6번).
  const submitSchedule = (form: DraftForm) => {
    if (validateForm(form) || register.isPending) return
    register.mutate(formToSchedule(form), {
      onSuccess: (created) => setStep({ name: 'done', title: created.title }),
    })
  }

  // [하나 더 만들기]: 입력을 비우고 처음부터 다시 듣는다.
  const startOver = () => {
    setText('')
    backToInput()
  }

  return (
    <div className={styles.backdrop} onClick={onClose}>
      <section
        className={styles.panel}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        onClick={(event) => event.stopPropagation()}
      >
        <header className={styles.header}>
          <h2 id={titleId} className={styles.title}>
            AI 섬지기
          </h2>
          <button type="button" className={styles.closeButton} onClick={onClose} aria-label="닫기">
            ×
          </button>
        </header>

        {!noticeConfirmed ? (
          <div className={styles.body}>
            <p className={styles.greeting}>처음 오셨네요! 사용하기 전에 알려 드릴게요.</p>
            <ul className={styles.noticeList}>
              <li>
                입력한 내용이 Google Gemini로 전송되고, 무료 등급이라 학습에 쓰일 수 있으니
                개인정보는 말하지 마세요.
              </li>
              <li>일정 물어보기는 섬 일정 제목도 함께 전송됩니다.</li>
              <li>
                Chrome에서는 음성 인식을 위해 목소리가 Google 서버로 전송됩니다. 마이크 권한을
                물으면 허용해 주세요.
              </li>
            </ul>
            <div className={styles.actions}>
              <button
                type="button"
                className={styles.primaryButton}
                onClick={confirmNotice}
                autoFocus
              >
                확인했어요
              </button>
            </div>
          </div>
        ) : step.name === 'input' ? (
          <div className={styles.body}>
            <p className={styles.greeting}>일정을 적어 드릴까요, 알려 드릴까요?</p>

            {supported ? (
              <div className={styles.micRow}>
                <button
                  type="button"
                  className={speech.listening ? styles.micButtonActive : styles.micButton}
                  onClick={speech.listening ? speech.stop : speech.start}
                  aria-pressed={speech.listening}
                  aria-label={speech.listening ? '듣기 멈추기' : '말하기'}
                  // 정리하거나 찾아보는 동안 새로 들으면, 다음 화면으로 넘어간 뒤에도 보이지 않는 채로 계속 녹음된다.
                  disabled={busy}
                  autoFocus
                >
                  <MicIcon />
                </button>
                <p className={styles.micStatus} aria-live="polite">
                  {speech.listening
                    ? '듣는 중… 말을 마치면 자동으로 멈춰요'
                    : '마이크를 누르고 말해 보세요'}
                </p>
              </div>
            ) : (
              <p className={styles.info}>
                이 브라우저는 음성 인식을 지원하지 않아요. 아래에 직접 입력해 주세요.
                (Chrome·Edge·Safari에서는 말로 할 수 있어요)
              </p>
            )}

            {speech.error && (
              <p className={styles.error} role="alert">
                {speech.error}
              </p>
            )}

            <label htmlFor={inputId} className={styles.label}>
              잘못 들린 글자는 고쳐서 보내 주세요
            </label>
            <textarea
              id={inputId}
              className={styles.textarea}
              value={text}
              onChange={(event) => setText(event.target.value)}
              maxLength={MAX_INPUT_LENGTH}
              rows={3}
              readOnly={busy}
              placeholder="예: 다음 주 금요일 저녁 7시에 민수랑 저녁 약속"
              autoFocus={!supported}
            />
            <div className={styles.inputMeta}>
              <span className={styles.interim}>{speech.interim}</span>
              <span>
                {text.length}/{MAX_INPUT_LENGTH}
              </span>
            </div>

            {requestError && (
              <p className={styles.error} role="alert">
                {requestError}
              </p>
            )}

            <div className={styles.actions}>
              <button
                type="button"
                className={styles.primaryButton}
                onClick={requestDraft}
                disabled={!text.trim() || busy || speech.listening}
                aria-busy={createDraft.isPending}
                title={speech.listening ? '듣기가 끝나면 누를 수 있어요' : undefined}
              >
                {createDraft.isPending ? (
                  <HaruLoader size="inline" tone="onColor" label="정리하는 중" />
                ) : (
                  '일정 만들기'
                )}
              </button>
              <button
                type="button"
                className={styles.secondaryButton}
                onClick={requestQuery}
                disabled={!text.trim() || busy || speech.listening}
                aria-busy={askSchedules.isPending}
                title={speech.listening ? '듣기가 끝나면 누를 수 있어요' : undefined}
              >
                {askSchedules.isPending ? (
                  <HaruLoader size="inline" label="찾아보는 중" />
                ) : (
                  '일정 물어보기'
                )}
              </button>
            </div>
          </div>
        ) : step.name === 'confirm' ? (
          <ConfirmStep
            form={step.form}
            onChange={(form) => setStep({ name: 'confirm', form })}
            onBack={backToInput}
            onSubmit={submitSchedule}
            submitting={register.isPending}
            submitError={register.isError ? toRegisterErrorMessage(register.error) : null}
          />
        ) : step.name === 'answer' ? (
          <AnswerStep
            result={step.result}
            onOpenCalendar={onOpenCalendar ? openCalendar : undefined}
            onAskAgain={startOver}
          />
        ) : step.name === 'done' ? (
          <div className={styles.body}>
            <p className={styles.greeting} role="status">
              캘린더에 “{step.title}” 일정을 등록했어요.
            </p>
            <div className={styles.actions}>
              <button type="button" className={styles.primaryButton} onClick={onClose} autoFocus>
                닫기
              </button>
              <button type="button" className={styles.secondaryButton} onClick={startOver}>
                하나 더 만들기
              </button>
            </div>
          </div>
        ) : (
          <div className={styles.body}>
            <p className={styles.error} role="alert">
              {step.failure.message}
            </p>
            {step.mode === 'draft' ? (
              <>
                <p className={styles.info}>
                  말씀하신 내용은 아래에 그대로 두었어요. 캘린더에서 일정을 직접 추가해 주세요.
                </p>
                <p className={styles.quote}>“{text.trim()}”</p>
              </>
            ) : (
              <p className={styles.info}>캘린더에서 일정을 직접 확인해 주세요.</p>
            )}
            {step.failure.rateLimited ? (
              <div className={styles.actions}>
                {(step.mode === 'draft' ? onFallbackToScheduleForm : onOpenCalendar) && (
                  <button
                    type="button"
                    className={styles.primaryButton}
                    onClick={() => continueInCalendar(step.mode)}
                    autoFocus
                  >
                    {step.mode === 'draft' ? '캘린더에서 직접 추가하기' : '캘린더 열기'}
                  </button>
                )}
                <button
                  type="button"
                  className={styles.secondaryButton}
                  onClick={onClose}
                  autoFocus={!(step.mode === 'draft' ? onFallbackToScheduleForm : onOpenCalendar)}
                >
                  닫기
                </button>
              </div>
            ) : (
              <div className={styles.actions}>
                <button
                  type="button"
                  className={styles.secondaryButton}
                  onClick={backToInput}
                  autoFocus
                >
                  다시 말하기
                </button>
              </div>
            )}
          </div>
        )}

        <footer className={styles.footer}>
          입력 내용은 Google Gemini로 전송되며 학습에 쓰일 수 있어요. 개인정보는 말하지 마세요.
        </footer>
      </section>
    </div>
  )
}

type ConfirmStepProps = {
  form: DraftForm
  onChange: (form: DraftForm) => void
  onBack: () => void
  onSubmit: (form: DraftForm) => void
  submitting: boolean
  submitError: string | null
}

function ConfirmStep({
  form,
  onChange,
  onBack,
  onSubmit,
  submitting,
  submitError,
}: ConfirmStepProps) {
  const titleId = useId()
  const startId = useId()
  const endId = useId()
  const problem = validateForm(form)
  const notice = pastNotice(form)
  const inputType = form.allDay ? 'date' : 'datetime-local'

  return (
    <div className={styles.body}>
      <p className={styles.greeting}>이렇게 등록할까요? 틀린 곳은 고쳐 주세요.</p>

      <label htmlFor={titleId} className={styles.label}>
        제목
      </label>
      <input
        id={titleId}
        className={styles.input}
        value={form.title}
        onChange={(event) => onChange({ ...form, title: event.target.value })}
        autoFocus
      />

      <label className={styles.checkbox}>
        <input
          type="checkbox"
          checked={form.allDay}
          onChange={(event) => onChange(toggleAllDay(form, event.target.checked))}
        />
        종일
      </label>

      <div className={styles.timeGrid}>
        <label htmlFor={startId} className={styles.label}>
          시작
        </label>
        <input
          id={startId}
          type={inputType}
          className={styles.input}
          value={form.start}
          onChange={(event) => onChange({ ...form, start: event.target.value })}
        />
        <label htmlFor={endId} className={styles.label}>
          {form.allDay ? '끝 (이날까지)' : '끝'}
        </label>
        <input
          id={endId}
          type={inputType}
          className={styles.input}
          value={form.end}
          onChange={(event) => onChange({ ...form, end: event.target.value })}
        />
      </div>

      {problem && <p className={styles.error}>{problem}</p>}
      {!problem && notice && <p className={styles.info}>{notice}</p>}
      {submitError && (
        <p className={styles.error} role="alert">
          {submitError}
        </p>
      )}

      <div className={styles.actions}>
        <button
          type="button"
          className={styles.primaryButton}
          onClick={() => onSubmit(form)}
          disabled={problem !== null || submitting}
          aria-busy={submitting}
        >
          {submitting ? <HaruLoader size="inline" tone="onColor" label="등록하는 중" /> : '등록'}
        </button>
        <button
          type="button"
          className={styles.secondaryButton}
          onClick={onBack}
          disabled={submitting}
        >
          다시 말하기
        </button>
      </div>
    </div>
  )
}

function MicIcon() {
  return (
    <svg width="24" height="24" viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <rect x="9" y="3" width="6" height="11" rx="3" fill="currentColor" />
      <path
        d="M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M8.5 21h7"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
      />
    </svg>
  )
}

type AnswerStepProps = {
  result: ScheduleQueryResult
  onOpenCalendar?: () => void
  onAskAgain: () => void
}

/** 일정 조회 답. AI 답 아래에 서버가 실제로 조회한 목록을 보여 줘서, 답이 틀려도 바로 확인할 수 있게 한다. */
function AnswerStep({ result, onOpenCalendar, onAskAgain }: AnswerStepProps) {
  const hidden = result.total - result.schedules.length
  return (
    <div className={styles.body}>
      {/* AI가 쓴 글이라 일반 텍스트로만 보여 준다 (HTML·마크다운으로 그리지 않음). */}
      <p className={styles.quote} aria-live="polite">
        {result.answer}
      </p>

      {result.schedules.length > 0 && (
        <ul className={styles.scheduleList} aria-label="찾은 일정">
          {result.schedules.map((schedule) => (
            <li key={schedule.id} className={styles.scheduleItem}>
              <span className={styles.scheduleWhen}>{formatScheduleWhen(schedule)}</span>
              <span className={styles.scheduleTitle}>{schedule.title}</span>
            </li>
          ))}
        </ul>
      )}
      {hidden > 0 && <p className={styles.hint}>외 {hidden}개는 캘린더에서 볼 수 있어요.</p>}

      <div className={styles.actions}>
        {onOpenCalendar && (
          <button type="button" className={styles.primaryButton} onClick={onOpenCalendar} autoFocus>
            캘린더에서 보기
          </button>
        )}
        <button
          type="button"
          className={styles.secondaryButton}
          onClick={onAskAgain}
          autoFocus={!onOpenCalendar}
        >
          다시 물어보기
        </button>
      </div>
    </div>
  )
}
