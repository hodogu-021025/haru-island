import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import {
  ANSWER_MAX_LENGTH,
  CATEGORY_LABELS,
  CLOSE_REASON_MAX_LENGTH,
  STATUS_LABELS,
  useAdminInquiries,
  useAdminInquiry,
  useAnswerInquiry,
  useChangeInquiryStatus,
  type AdminInquiry,
  type InquiryStatus,
} from './inquiryApi'
import { useAdminStats } from './queries'
import styles from './AdminInquiries.module.css'
import common from './AdminPage.module.css'

const TIME = new Intl.DateTimeFormat('ko-KR', {
  month: 'numeric',
  day: 'numeric',
  hour: 'numeric',
  minute: '2-digit',
})

/** 상태 칩 순서. 처음 들어오면 처리할 것(답변 대기)이 골라져 있다. */
const FILTERS: { status: InquiryStatus | undefined; label: string }[] = [
  { status: undefined, label: '전체' },
  { status: 'OPEN', label: STATUS_LABELS.OPEN },
  { status: 'ANSWERED', label: STATUS_LABELS.ANSWERED },
  { status: 'CLOSED', label: STATUS_LABELS.CLOSED },
]

/** 고른 문의는 주소의 ?inquiry= 에, 고른 상태 칩은 ?status= 에 둔다. 새로고침이나 뒤로 가기에도 같은 화면이 열린다. */
const SELECTED_PARAM = 'inquiry'
const STATUS_PARAM = 'status'
/** [전체] 칩을 주소에 남길 때 쓰는 값. 칩 값이 없으면(처음 들어옴) 답변 대기다. */
const ALL = 'ALL'

function statusFromParam(value: string | null): InquiryStatus | undefined {
  if (value === ALL) return undefined
  return (
    FILTERS.find((filter) => filter.status !== undefined && filter.status === value)?.status ??
    'OPEN'
  )
}

/** 서버처럼 앞뒤 공백을 뺀 뒤 센다 (이모지도 한 글자). */
function countChars(text: string): number {
  return [...text.trim()].length
}

/** 문의 메뉴 (specs/admin.md 1순위): 목록에서 고르고, 옆에서 읽고 답하거나 종료한다. */
export function AdminInquiries() {
  const [searchParams, setSearchParams] = useSearchParams()
  const status = statusFromParam(searchParams.get(STATUS_PARAM))
  const selected = searchParams.get(SELECTED_PARAM)
  // 주소를 손으로 고쳐 0, 음수, 소수, 글자가 들어오면 고르지 않은 것으로 본다.
  const selectedNumber = Number(selected)
  const selectedId =
    Number.isSafeInteger(selectedNumber) && selectedNumber > 0 ? selectedNumber : undefined
  const stats = useAdminStats()
  const openCount = stats.data?.openInquiries

  // 쓰던 답변이 있는데 다른 문의를 고르면 바로 옮기지 않고, 오른쪽 칸 위에서 버려도 되는지 묻는다 (공지 화면과 같음).
  // 어느 문의에서 생긴 것인지 함께 두어, 뒤로 가기처럼 주소만 바뀌면 저절로 없는 것으로 본다.
  const [dirtyAt, setDirtyAt] = useState<string | null>(null)
  const [leaveRequest, setLeaveRequest] = useState<{ from: string | null; id: number }>()
  const dirty = dirtyAt !== null && dirtyAt === selected
  const leaveTo = leaveRequest && leaveRequest.from === selected ? leaveRequest : undefined

  // 좁은 화면에서는 목록이 상세 위에 있어, 긴 목록의 위쪽 문의를 누르면 확인 바가 화면 밖(목록 아래)에 뜬다. 보이게 내려 준다.
  const leaveConfirmRef = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (!leaveTo) return
    const reduceMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false
    leaveConfirmRef.current?.scrollIntoView({
      block: 'nearest',
      behavior: reduceMotion ? 'auto' : 'smooth',
    })
  }, [leaveTo])

  const go = (id: number) => {
    setDirtyAt(null)
    setLeaveRequest(undefined)
    setSearchParams((params) => {
      params.set(SELECTED_PARAM, String(id))
      return params
    })
  }

  const select = (id: number) => {
    // 지금 보고 있는 문의를 다시 누르면 아무것도 하지 않는다.
    if (id === selectedId) return
    if (dirty) setLeaveRequest({ from: selected, id })
    else go(id)
  }

  const changeDirty = (next: boolean) => {
    setDirtyAt(next ? selected : null)
    if (!next) setLeaveRequest(undefined)
  }

  const setFilter = (next: InquiryStatus | undefined) => {
    setSearchParams((params) => {
      params.set(STATUS_PARAM, next ?? ALL)
      return params
    })
  }

  return (
    <section className={common.section}>
      <h2 className={common.sectionTitle}>문의</h2>
      <div className={styles.filters} role="group" aria-label="처리 상태로 거르기">
        {FILTERS.map((filter) => (
          <button
            key={filter.label}
            type="button"
            className={filter.status === status ? styles.chipActive : styles.chip}
            aria-pressed={filter.status === status}
            onClick={() => setFilter(filter.status)}
          >
            {filter.label}
            {filter.status === 'OPEN' && openCount != null && ` ${openCount}`}
          </button>
        ))}
      </div>
      <div className={styles.layout}>
        <InquiryList status={status} selectedId={selectedId} onSelect={select} />
        <div className={styles.side}>
          {leaveTo && (
            <div ref={leaveConfirmRef} className={styles.leaveConfirm} role="alert">
              <p className={styles.confirmText}>저장하지 않은 답변이 있어요.</p>
              <div className={styles.confirmButtons}>
                <button
                  type="button"
                  className={common.button}
                  onClick={() => setLeaveRequest(undefined)}
                >
                  계속 쓰기
                </button>
                <button
                  type="button"
                  className={styles.dangerButton}
                  onClick={() => go(leaveTo.id)}
                >
                  나가기
                </button>
              </div>
            </div>
          )}
          {selectedId === undefined ? (
            <p className={`${styles.panel} ${common.hint}`}>목록에서 문의를 골라 주세요.</p>
          ) : (
            // 다른 문의를 고르면 쓰던 답변과 안내 문구를 비운다.
            <InquiryDetail key={selectedId} id={selectedId} onDirtyChange={changeDirty} />
          )}
        </div>
      </div>
    </section>
  )
}

type InquiryListProps = {
  status: InquiryStatus | undefined
  selectedId: number | undefined
  onSelect: (id: number) => void
}

function InquiryList({ status, selectedId, onSelect }: InquiryListProps) {
  const inquiries = useAdminInquiries(status)
  const items = inquiries.data?.pages.flatMap((page) => page.items) ?? []

  if (inquiries.isPending) {
    return (
      <p className={common.hint}>
        <HaruLoader label="불러오는 중" />
      </p>
    )
  }
  if (inquiries.isError && items.length === 0) {
    return (
      <div className={common.errorRow} role="alert">
        <p className={common.errorText}>문의 목록을 불러오지 못했어요.</p>
        <button type="button" className={common.button} onClick={() => void inquiries.refetch()}>
          다시 시도
        </button>
      </div>
    )
  }
  if (items.length === 0) {
    return (
      <p className={common.hint}>
        {status === 'OPEN' ? '답변을 기다리는 문의가 없어요.' : '조건에 맞는 문의가 없어요.'}
      </p>
    )
  }

  return (
    <div className={styles.listColumn}>
      {/* 상세가 옆에 있어 칸이 좁으므로 표 대신 두 줄 목록으로 보여 준다: 제목·상태, 그 아래 유형·회원·시각. */}
      <ul className={styles.list}>
        {items.map((inquiry) => (
          <li key={inquiry.id}>
            <button
              type="button"
              className={inquiry.id === selectedId ? styles.itemSelected : styles.item}
              aria-current={inquiry.id === selectedId ? 'true' : undefined}
              onClick={() => onSelect(inquiry.id)}
            >
              <span className={styles.itemTop}>
                <span className={styles.itemTitle}>{inquiry.title}</span>
                <span className={inquiry.status === 'OPEN' ? styles.statusOpen : styles.statusDone}>
                  {STATUS_LABELS[inquiry.status]}
                </span>
              </span>
              <span className={styles.meta}>
                {CATEGORY_LABELS[inquiry.category]} · {inquiry.authorName} ·{' '}
                {TIME.format(new Date(inquiry.createdAt))}
              </span>
            </button>
          </li>
        ))}
      </ul>
      {inquiries.isError && (
        <p className={common.errorText} role="alert">
          {inquiries.isFetchNextPageError
            ? '다음 목록을 불러오지 못했어요.'
            : '목록을 새로 받지 못했어요.'}
        </p>
      )}
      {inquiries.isRefetchError && (
        <button
          type="button"
          className={common.button}
          disabled={inquiries.isFetching}
          onClick={() => void inquiries.refetch()}
        >
          목록 다시 불러오기
        </button>
      )}
      {inquiries.hasNextPage && !inquiries.isRefetchError && (
        <button
          type="button"
          className={common.button}
          onClick={() => void inquiries.fetchNextPage()}
          disabled={inquiries.isFetching}
        >
          {inquiries.isFetchingNextPage ? (
            <HaruLoader size="inline" label="불러오는 중" />
          ) : inquiries.isFetchNextPageError ? (
            '다음 목록 다시 시도'
          ) : (
            '더 보기'
          )}
        </button>
      )}
    </div>
  )
}

/** 요청 실패를 관리자에게 보여 줄 문구로 바꾼다. 409는 그사이 다른 관리자가 처리한 경우라 새로 불러온 상태를 보라고 한다. */
function failureMessage(error: unknown, conflict: string): string {
  const status = getHttpStatus(error)
  if (status === 409) return conflict
  if (status === 404) return '없는 문의예요. 목록을 새로 불러와 주세요.'
  const apiError = getApiError(error)
  return (
    apiError?.fieldErrors?.[0]?.message ??
    apiError?.message ??
    '처리하지 못했어요. 잠시 뒤 다시 시도해 주세요.'
  )
}

type InquiryDetailProps = {
  id: number
  /** 쓰던 답변이 있는지 알린다. 상세가 닫히면(다른 문의, 뒤로 가기) false로 알린다. */
  onDirtyChange: (dirty: boolean) => void
}

function InquiryDetail({ id, onDirtyChange }: InquiryDetailProps) {
  const inquiry = useAdminInquiry(id)

  if (inquiry.isPending) {
    return (
      <p className={`${styles.panel} ${common.hint}`}>
        <HaruLoader label="불러오는 중" />
      </p>
    )
  }
  if (inquiry.isError) {
    const notFound = getHttpStatus(inquiry.error) === 404
    return (
      <div className={styles.panel} role="alert">
        <p className={common.errorText}>
          {notFound ? '없는 문의예요.' : '문의를 불러오지 못했어요.'}
        </p>
        {!notFound && (
          <button type="button" className={common.button} onClick={() => void inquiry.refetch()}>
            다시 시도
          </button>
        )}
      </div>
    )
  }
  return <InquiryView inquiry={inquiry.data} onDirtyChange={onDirtyChange} />
}

function InquiryView({
  inquiry,
  onDirtyChange,
}: {
  inquiry: AdminInquiry
  onDirtyChange: (dirty: boolean) => void
}) {
  const changeStatus = useChangeInquiryStatus(inquiry.id)
  // 답변 요청은 여기서 들고 있는다. 409(다른 관리자가 먼저 답함)면 새로 받은 답변이 보이며 답변 칸이 사라지는데, 안내 문구는 남아야 한다.
  const answer = useAnswerInquiry(inquiry.id)
  // 쓰던 답변도 여기서 들고 있는다. 409로 답변 칸이 사라져도 내가 쓴 글을 보여 줘 옮겨 적을 수 있게 한다.
  const [draft, setDraft] = useState('')
  const hasDraft = inquiry.answer === null && countChars(draft) > 0

  const onDirtyChangeRef = useRef(onDirtyChange)
  useEffect(() => {
    onDirtyChangeRef.current = onDirtyChange
  })
  useEffect(() => {
    onDirtyChangeRef.current(hasDraft)
  }, [hasDraft])
  useEffect(() => () => onDirtyChangeRef.current(false), [])
  // [종료]를 누르면 사유 칸을 펼친다. 끝나면(닫히면) 접는다.
  const [closing, setClosing] = useState(false)
  // 닫았는데 다른 관리자가 먼저 닫아서 내 사유 대신 그쪽 사유가 남았을 때의 안내.
  const [closeNotice, setCloseNotice] = useState<string>()
  const closed = inquiry.status === 'CLOSED'
  // 종료한 문의를 다시 열 때는 답변이 있으면 ANSWERED, 없으면 OPEN으로만 된다 (서버 규칙).
  const reopenStatus: InquiryStatus = inquiry.answer === null ? 'OPEN' : 'ANSWERED'
  const closeLabel = inquiry.answer === null ? '답변 없이 종료' : '문의 종료'

  return (
    <article className={styles.panel} aria-label="문의 상세">
      <header className={styles.detailHeader}>
        <h3 className={styles.detailTitle}>{inquiry.title}</h3>
        <p className={styles.meta}>
          {CATEGORY_LABELS[inquiry.category]} · {inquiry.authorName} (#{inquiry.authorId}) ·{' '}
          {TIME.format(new Date(inquiry.createdAt))} ·{' '}
          <span className={inquiry.status === 'OPEN' ? styles.statusOpen : undefined}>
            {STATUS_LABELS[inquiry.status]}
          </span>
        </p>
      </header>

      {/* 회원이 쓴 글은 일반 텍스트로만 보여 준다 (HTML로 그리지 않음). 줄바꿈은 살린다. */}
      <p className={styles.body}>{inquiry.content}</p>

      {inquiry.answer !== null ? (
        <section className={styles.answer} aria-label="답변">
          <p className={styles.meta}>
            답변 · {inquiry.answeredByName ?? '알 수 없음'}
            {inquiry.answeredById !== null && ` (#${inquiry.answeredById})`}
            {inquiry.answeredAt && ` · ${TIME.format(new Date(inquiry.answeredAt))}`}
          </p>
          <p className={styles.body}>{inquiry.answer}</p>
        </section>
      ) : (
        <AnswerForm
          answer={answer}
          draft={draft}
          onDraftChange={setDraft}
          onAnswered={() => setDraft('')}
        />
      )}
      {answer.isError && (
        <p className={common.errorText} role="alert">
          {failureMessage(
            answer.error,
            '다른 관리자가 먼저 답변했어요. 새로 불러온 답변을 확인해 주세요.',
          )}
        </p>
      )}
      {inquiry.answer !== null && getHttpStatus(answer.error) === 409 && countChars(draft) > 0 && (
        // 등록되지 않은 내 답변. 회원에게는 가지 않았고, 필요하면 옮겨 적을 수 있게 그대로 보여 준다.
        <section className={styles.answer} aria-label="등록되지 않은 내 답변">
          <p className={styles.meta}>등록되지 않은 내 답변</p>
          <p className={styles.body}>{draft}</p>
        </section>
      )}

      <div className={styles.statusRow}>
        {changeStatus.isError && (
          <p className={common.errorText} role="alert">
            {failureMessage(
              changeStatus.error,
              '그사이 다른 관리자가 처리했어요. 새로 불러온 상태를 확인해 주세요.',
            )}
          </p>
        )}
        {closed && closeNotice && (
          <p className={common.errorText} role="status">
            {closeNotice}
          </p>
        )}
        {closed && (
          // 종료 사유는 관리자끼리 보는 메모다. 회원에게는 보이지 않는다.
          <p className={`${styles.meta} ${styles.closeNote}`}>
            종료 사유 · {inquiry.closeReason ?? '남기지 않음'}
          </p>
        )}
        {closed ? (
          <button
            type="button"
            className={common.button}
            disabled={changeStatus.isPending}
            onClick={() => {
              setClosing(false)
              setCloseNotice(undefined)
              changeStatus.mutate({ status: reopenStatus })
            }}
          >
            다시 열기
          </button>
        ) : closing ? (
          <CloseForm
            label={closeLabel}
            pending={changeStatus.isPending}
            onSubmit={(closeReason) =>
              changeStatus.mutate(
                { status: 'CLOSED', closeReason },
                {
                  onSuccess: (saved) => {
                    setClosing(false)
                    // 이미 닫힌 문의를 또 닫으면 서버는 아무것도 바꾸지 않는다: 먼저 닫은 관리자의 사유가 남는다.
                    if (saved.closeReason !== (closeReason ?? null)) {
                      setCloseNotice(
                        '다른 관리자가 먼저 종료했어요. 남아 있는 종료 사유를 확인해 주세요.',
                      )
                    }
                  },
                },
              )
            }
            onCancel={() => {
              setClosing(false)
              changeStatus.reset()
            }}
          />
        ) : (
          <button type="button" className={common.button} onClick={() => setClosing(true)}>
            {closeLabel}
          </button>
        )}
      </div>
    </article>
  )
}

type AnswerFormProps = {
  answer: ReturnType<typeof useAnswerInquiry>
  draft: string
  onDraftChange: (draft: string) => void
  onAnswered: () => void
}

function AnswerForm({ answer, draft, onDraftChange, onAnswered }: AnswerFormProps) {
  const fieldId = useId()
  const [inputError, setInputError] = useState<string>()
  const length = countChars(draft)

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (length === 0) {
      setInputError('답변을 입력해 주세요.')
      return
    }
    if (length > ANSWER_MAX_LENGTH) {
      setInputError(`답변은 ${ANSWER_MAX_LENGTH}자까지 쓸 수 있어요.`)
      return
    }
    answer.mutate(draft.trim(), { onSuccess: onAnswered })
  }

  return (
    <form className={styles.answerForm} onSubmit={submit} noValidate>
      <label htmlFor={fieldId} className={styles.meta}>
        답변
      </label>
      <textarea
        id={fieldId}
        className={styles.textarea}
        value={draft}
        rows={6}
        placeholder="회원에게 보낼 답변을 써 주세요"
        aria-invalid={inputError ? true : undefined}
        onChange={(event) => {
          onDraftChange(event.target.value)
          setInputError(undefined)
          answer.reset()
        }}
      />
      <div className={styles.formFooter}>
        <span className={length > ANSWER_MAX_LENGTH ? common.errorText : styles.meta}>
          {length} / {ANSWER_MAX_LENGTH}
        </span>
        <button type="submit" className={styles.primaryButton} disabled={answer.isPending}>
          {answer.isPending ? (
            <HaruLoader size="inline" tone="onColor" label="등록하는 중" />
          ) : (
            '답변 등록'
          )}
        </button>
      </div>
      {inputError && (
        <p className={common.errorText} role="alert">
          {inputError}
        </p>
      )}
    </form>
  )
}

type CloseFormProps = {
  label: string
  pending: boolean
  /** 비웠으면 undefined로 넘긴다 (서버는 빈 사유를 400으로 막음). */
  onSubmit: (closeReason: string | undefined) => void
  onCancel: () => void
}

/** 종료 사유를 한 줄로 받는다. 비워 두고 닫아도 된다 (스팸처럼 따로 적을 게 없을 때). */
function CloseForm({ label, pending, onSubmit, onCancel }: CloseFormProps) {
  const fieldId = useId()
  const [reason, setReason] = useState('')
  const length = countChars(reason)
  const tooLong = length > CLOSE_REASON_MAX_LENGTH

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (tooLong) return
    onSubmit(length === 0 ? undefined : reason.trim())
  }

  return (
    <form className={styles.closeForm} onSubmit={submit} noValidate>
      <label htmlFor={fieldId} className={styles.meta}>
        종료 사유 (선택, 관리자만 봐요)
      </label>
      <input
        id={fieldId}
        className={styles.input}
        value={reason}
        placeholder="예: 광고 글, 중복 문의"
        aria-invalid={tooLong ? true : undefined}
        // [종료]를 눌러 펼친 칸이라 바로 쓸 수 있게 한다.
        autoFocus
        onChange={(event) => setReason(event.target.value)}
      />
      <div className={styles.formFooter}>
        <span className={tooLong ? common.errorText : styles.meta}>
          {length} / {CLOSE_REASON_MAX_LENGTH}
        </span>
        <span className={styles.formButtons}>
          <button type="button" className={common.button} onClick={onCancel} disabled={pending}>
            취소
          </button>
          <button type="submit" className={styles.primaryButton} disabled={pending || tooLong}>
            {pending ? <HaruLoader size="inline" tone="onColor" label="종료하는 중" /> : label}
          </button>
        </span>
      </div>
    </form>
  )
}
