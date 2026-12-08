import { useId, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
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

/** 고른 문의는 주소의 ?inquiry= 에 둔다. 새로고침해도 같은 문의가 열린다. */
const SELECTED_PARAM = 'inquiry'

/** 서버처럼 앞뒤 공백을 뺀 뒤 센다 (이모지도 한 글자). */
function countChars(text: string): number {
  return [...text.trim()].length
}

/** 문의 메뉴 (specs/admin.md 1순위): 목록에서 고르고, 옆에서 읽고 답하거나 종료한다. */
export function AdminInquiries() {
  const [status, setStatus] = useState<InquiryStatus | undefined>('OPEN')
  const [searchParams, setSearchParams] = useSearchParams()
  const selectedId = Number(searchParams.get(SELECTED_PARAM)) || undefined
  const stats = useAdminStats()
  const openCount = stats.data?.openInquiries

  const select = (id: number) => {
    setSearchParams((params) => {
      params.set(SELECTED_PARAM, String(id))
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
            onClick={() => setStatus(filter.status)}
          >
            {filter.label}
            {filter.status === 'OPEN' && openCount != null && ` ${openCount}`}
          </button>
        ))}
      </div>
      <div className={styles.layout}>
        <InquiryList status={status} selectedId={selectedId} onSelect={select} />
        {selectedId === undefined ? (
          <p className={`${styles.panel} ${common.hint}`}>목록에서 문의를 골라 주세요.</p>
        ) : (
          // 다른 문의를 고르면 쓰던 답변과 안내 문구를 비운다.
          <InquiryDetail key={selectedId} id={selectedId} />
        )}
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
    return <p className={common.hint}>불러오는 중…</p>
  }
  if (inquiries.isError) {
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
      {inquiries.hasNextPage && (
        <button
          type="button"
          className={common.button}
          onClick={() => void inquiries.fetchNextPage()}
          disabled={inquiries.isFetchingNextPage}
        >
          {inquiries.isFetchingNextPage ? '불러오는 중…' : '더 보기'}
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

function InquiryDetail({ id }: { id: number }) {
  const inquiry = useAdminInquiry(id)

  if (inquiry.isPending) {
    return <p className={`${styles.panel} ${common.hint}`}>불러오는 중…</p>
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
  return <InquiryView inquiry={inquiry.data} />
}

function InquiryView({ inquiry }: { inquiry: AdminInquiry }) {
  const changeStatus = useChangeInquiryStatus(inquiry.id)
  // 답변 요청은 여기서 들고 있는다. 409(다른 관리자가 먼저 답함)면 새로 받은 답변이 보이며 답변 칸이 사라지는데, 안내 문구는 남아야 한다.
  const answer = useAnswerInquiry(inquiry.id)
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
        <AnswerForm answer={answer} />
      )}
      {answer.isError && (
        <p className={common.errorText} role="alert">
          {failureMessage(
            answer.error,
            '다른 관리자가 먼저 답변했어요. 새로 불러온 답변을 확인해 주세요.',
          )}
        </p>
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

function AnswerForm({ answer }: { answer: ReturnType<typeof useAnswerInquiry> }) {
  const fieldId = useId()
  const [draft, setDraft] = useState('')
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
    answer.mutate(draft.trim())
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
          setDraft(event.target.value)
          setInputError(undefined)
          answer.reset()
        }}
      />
      <div className={styles.formFooter}>
        <span className={length > ANSWER_MAX_LENGTH ? common.errorText : styles.meta}>
          {length} / {ANSWER_MAX_LENGTH}
        </span>
        <button type="submit" className={styles.primaryButton} disabled={answer.isPending}>
          {answer.isPending ? '등록하는 중…' : '답변 등록'}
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
            {pending ? '종료하는 중…' : label}
          </button>
        </span>
      </div>
    </form>
  )
}
