import { useId, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { getApiError } from '@/shared/api'
import type {
  AdminReport,
  ReportResolveAction,
  ReportResolveRequest,
  ReportResolveResult,
  ReportStatus,
} from './adminApi'
import { useAdminReports, useResolveReport } from './adminQueries'
import type { ReportReason } from './api'
import { BlindMessageButton } from './BlindMessageButton'
import styles from './AdminScreens.module.css'

/** 화면에 보이는 사유 이름 (specs/admin.md "신고 사유"). */
const REASON_LABEL: Record<ReportReason, string> = {
  ABUSE: '욕설·비방',
  SPAM: '도배·광고',
  SEXUAL: '음란물',
  IMPERSONATION: '사칭',
  ETC: '기타',
}
const STATUS_LABEL: Record<ReportStatus, string> = {
  OPEN: '미처리',
  DISMISSED: '기각',
  WARNED: '경고',
  SUSPENDED: '정지',
}
const ACTIONS: { value: ReportResolveAction; label: string; hint: string }[] = [
  { value: 'DISMISS', label: '기각', hint: '대상에게는 아무 일도 생기지 않습니다.' },
  {
    value: 'WARN',
    label: '경고',
    hint: '아래 사유가 대상에게 그대로 보입니다. 경고가 쌓이면 자동으로 정지됩니다.',
  },
  { value: 'SUSPEND', label: '정지', hint: '적은 기간 동안 이용할 수 없게 됩니다.' },
]
/** 서버의 사유 글자 수 제한과 같다 (ReportResolveRequest). */
const REASON_MAX_LENGTH = 500
const DEFAULT_SUSPEND_DAYS = '7'
/** 서버의 정지 기간 상한과 같다 (ReportResolveRequest). */
const MAX_SUSPEND_DAYS = 365
const TIME = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'short', timeStyle: 'short' })
const FAILED = '처리하지 못했습니다. 잠시 뒤에 다시 해 주세요'

/** 서버가 준 안내를 그대로 보여 준다 (관리자 계정에는 할 수 없습니다 등). 응답이 없으면 기본 안내. */
function failMessage(error: unknown): string {
  const apiError = getApiError(error)
  return apiError?.fieldErrors?.[0]?.message ?? apiError?.message ?? FAILED
}

function resultMessage(id: number, result: ReportResolveResult): string {
  const done =
    result.status === 'DISMISSED'
      ? '기각했습니다.'
      : result.status === 'SUSPENDED'
        ? '정지로 처리했습니다.'
        : '경고로 처리했습니다.'
  const auto = result.autoSuspended ? ' 경고가 쌓여 자동으로 정지되었습니다.' : ''
  return `신고 ${id}번을 ${done}${auto}`
}

/**
 * 관리자 신고 화면 (specs/admin.md "신고"). 관리자 화면의 [신고] 메뉴에 붙인다: <AdminReports />
 *
 * - 처음에는 미처리 신고만 보여 준다 (specs "미처리 먼저"). [전체]를 누르면 처리한 것도 본다.
 * - 메시지 신고는 신고하는 순간 복사해 둔 원문을 보여 준다. 원본이 지워지거나 가려져도 처리할 수 있다.
 *   [이 메시지 가리기]도 여기 붙는다 (BlindMessageButton). 가리기는 신고 처리와 따로라, 처리 전에도 뒤에도 할 수 있다.
 * - 처리는 기각·경고·정지 중 하나이고 사유가 꼭 있어야 한다. 경고의 사유는 받는 사람에게 그대로 보인다.
 * - 처리 요청은 이 컴포넌트가 들고 있다. 처리된 신고는 미처리 목록에서 빠져 그 줄이 사라지는데,
 *   줄 안에서 요청을 들고 있으면 끝났을 때 결과를 알릴 곳이 없어진다.
 * - 다른 관리자가 먼저 처리했으면(409 CONFLICT) 목록을 다시 불러오고 그렇게 알린다 (specs/errors.md).
 */
export function AdminReports() {
  const [openOnly, setOpenOnly] = useState(true)
  const reports = useAdminReports(openOnly ? 'OPEN' : undefined)
  const resolve = useResolveReport()
  const [resolvingId, setResolvingId] = useState<number | null>(null)
  const [result, setResult] = useState<string | null>(null)

  const items = reports.data?.pages.flatMap((page) => page.items) ?? []

  const start = (id: number) => {
    resolve.reset()
    setResult(null)
    setResolvingId(id)
  }

  const submit = (id: number, request: ReportResolveRequest) => {
    resolve.mutate(
      { id, request },
      {
        onSuccess: (data) => {
          setResolvingId(null)
          setResult(resultMessage(id, data))
        },
        onError: (error) => {
          if (getApiError(error)?.code !== 'CONFLICT') return
          setResolvingId(null)
          setResult(`신고 ${id}번은 이미 처리된 신고입니다. 목록을 다시 불러왔습니다.`)
        },
      },
    )
  }

  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>신고</h2>
      <div className={styles.filters} role="group" aria-label="보여 줄 신고">
        <button
          type="button"
          className={openOnly ? styles.filterActive : styles.filter}
          aria-pressed={openOnly}
          onClick={() => setOpenOnly(true)}
        >
          미처리
        </button>
        <button
          type="button"
          className={openOnly ? styles.filter : styles.filterActive}
          aria-pressed={!openOnly}
          onClick={() => setOpenOnly(false)}
        >
          전체
        </button>
      </div>
      {result !== null && (
        <p className={styles.result} role="status">
          {result}
        </p>
      )}
      {reports.isPending && <p className={styles.info}>불러오는 중…</p>}
      {reports.isError && <p className={styles.errorText}>신고 목록을 불러오지 못했습니다</p>}
      {reports.isSuccess && items.length === 0 && (
        <p className={styles.info}>{openOnly ? '처리할 신고가 없습니다' : '신고가 없습니다'}</p>
      )}
      <ul className={styles.list}>
        {items.map((report) => (
          <li key={report.id} className={styles.card}>
            <ReportSummary report={report} />
            {report.targetType === 'CHAT_MESSAGE' && (
              <BlindMessageButton messageId={report.targetId} label="이 메시지 가리기" />
            )}
            {report.status === 'OPEN' && resolvingId !== report.id && (
              <button type="button" className={styles.button} onClick={() => start(report.id)}>
                처리하기
              </button>
            )}
            {report.status === 'OPEN' && resolvingId === report.id && (
              <ResolveForm
                pending={resolve.isPending}
                error={resolve.isError ? failMessage(resolve.error) : null}
                onCancel={() => setResolvingId(null)}
                onSubmit={(request) => submit(report.id, request)}
              />
            )}
          </li>
        ))}
      </ul>
      {reports.hasNextPage && (
        <button
          type="button"
          className={styles.button}
          onClick={() => void reports.fetchNextPage()}
          disabled={reports.isFetchingNextPage}
        >
          {reports.isFetchingNextPage ? '불러오는 중…' : '더 보기'}
        </button>
      )}
    </section>
  )
}

/** 신고 하나의 내용. 누가, 무엇을, 왜 신고했는지와 처리 결과. */
function ReportSummary({ report }: { report: AdminReport }) {
  return (
    <>
      <div className={styles.cardHead}>
        <strong>{report.id}번</strong>
        <span>{report.targetType === 'USER' ? '사용자 신고' : '메시지 신고'}</span>
        <span>{REASON_LABEL[report.reason]}</span>
        <span className={report.status === 'OPEN' ? styles.badgeOpen : styles.badge}>
          {STATUS_LABEL[report.status]}
        </span>
        <time className={styles.time} dateTime={report.createdAt}>
          {TIME.format(new Date(report.createdAt))}
        </time>
      </div>
      <dl className={styles.fields}>
        <div>
          <dt>신고한 사람</dt>
          <dd>{report.reporterName}</dd>
        </div>
        {report.targetType === 'USER' ? (
          <div>
            <dt>대상</dt>
            <dd>
              {/* 관리자 화면 [회원] 메뉴의 그 회원 상세 (조치 이력·접속 세션의 링크와 같은 주소) */}
              <Link className={styles.memberLink} to={`?menu=members&member=${report.targetId}`}>
                회원 번호 {report.targetId}
              </Link>
            </dd>
          </div>
        ) : (
          <div>
            <dt>신고된 메시지 {report.targetId}번 (신고할 때 복사해 둔 원문)</dt>
            <dd className={styles.quote}>{report.copiedContent}</dd>
          </div>
        )}
        {report.description !== null && (
          <div>
            <dt>설명</dt>
            <dd className={styles.pre}>{report.description}</dd>
          </div>
        )}
        {report.resolvedAt !== null && (
          <div>
            <dt>처리</dt>
            <dd>
              {report.resolvedByName} · {TIME.format(new Date(report.resolvedAt))}
            </dd>
          </div>
        )}
      </dl>
    </>
  )
}

/** 처리 방법과 사유를 적는 칸. 요청은 부모가 보낸다 (AdminReports 주석). */
function ResolveForm({
  pending,
  error,
  onCancel,
  onSubmit,
}: {
  pending: boolean
  error: string | null
  onCancel: () => void
  onSubmit: (request: ReportResolveRequest) => void
}) {
  const name = useId()
  const [action, setAction] = useState<ReportResolveAction | null>(null)
  const [reason, setReason] = useState('')
  const [days, setDays] = useState(DEFAULT_SUSPEND_DAYS)

  const suspendDays = Number(days)
  const daysValid =
    action !== 'SUSPEND' ||
    (Number.isInteger(suspendDays) && suspendDays >= 1 && suspendDays <= MAX_SUSPEND_DAYS)
  const ready = action !== null && reason.trim() !== '' && daysValid
  const hint = ACTIONS.find((item) => item.value === action)?.hint

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (action === null || !ready || pending) return
    onSubmit({
      action,
      reason: reason.trim(),
      suspendDays: action === 'SUSPEND' ? suspendDays : undefined,
    })
  }

  return (
    <form className={styles.form} onSubmit={submit}>
      <fieldset className={styles.choices}>
        <legend className={styles.label}>처리 방법</legend>
        {ACTIONS.map((item) => (
          <label key={item.value} className={styles.choice}>
            <input
              type="radio"
              name={name}
              value={item.value}
              checked={action === item.value}
              onChange={() => setAction(item.value)}
            />
            {item.label}
          </label>
        ))}
      </fieldset>
      {hint !== undefined && <p className={styles.hint}>{hint}</p>}
      <label className={styles.field}>
        <span className={styles.label}>사유 (꼭 적어야 합니다)</span>
        <textarea
          className={styles.textarea}
          value={reason}
          onChange={(event) => setReason(event.target.value)}
          maxLength={REASON_MAX_LENGTH}
          rows={2}
        />
      </label>
      {action === 'SUSPEND' && (
        <label className={styles.field}>
          <span className={styles.label}>정지 기간 (일, 1~{MAX_SUSPEND_DAYS})</span>
          <input
            className={styles.daysInput}
            type="number"
            min={1}
            max={MAX_SUSPEND_DAYS}
            value={days}
            onChange={(event) => setDays(event.target.value)}
          />
        </label>
      )}
      {error !== null && (
        <p className={styles.errorText} role="alert">
          {error}
        </p>
      )}
      <div className={styles.actions}>
        <button type="button" className={styles.button} onClick={onCancel}>
          취소
        </button>
        <button
          type="submit"
          className={action === 'DISMISS' ? styles.button : styles.dangerButton}
          disabled={!ready || pending}
        >
          {pending ? '처리하는 중…' : '처리하기'}
        </button>
      </div>
    </form>
  )
}
