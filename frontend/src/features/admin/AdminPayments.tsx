import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import {
  useInfiniteQuery,
  useIsMutating,
  useMutation,
  useQuery,
  useQueryClient,
} from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { adminKeys, useAdminMe } from './queries'
import { isWalletAdjustmentUncertain } from './walletAdjustmentRequest'
import {
  LEDGER_LABELS,
  PAYMENT_STATUS_LABELS,
  paymentApi,
  type AdminPayment,
  type PaymentApi,
  type PaymentStatus,
  type WalletAdjustment,
} from './paymentApi'
import common from './AdminPage.module.css'
import styles from './AdminPayments.module.css'

const number = new Intl.NumberFormat('ko-KR')
const time = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium', timeStyle: 'short' })
const paymentKey = ['admin', 'payments'] as const
const walletKey = ['admin', 'wallet'] as const

function date(value: string | null) {
  return value ? time.format(new Date(value)) : '—'
}

function errorMessage(error: unknown, fallback: string) {
  const response = getApiError(error)
  return response?.fieldErrors?.[0]?.message ?? response?.message ?? fallback
}

function positiveId(value: string | null) {
  const id = Number(value)
  return Number.isSafeInteger(id) && id > 0 ? id : undefined
}

function validReason(text: string) {
  const length = [...text.trim()].length
  return length > 0 && length <= 200 && !/[\p{Cc}\p{Zl}\p{Zp}]/u.test(text.trim())
}

function useDetailScroll(id: number | undefined) {
  const detail = useRef<HTMLElement>(null)
  useEffect(() => {
    if (id === undefined || !window.matchMedia('(max-width: 960px)').matches) return
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    detail.current?.scrollIntoView({
      block: 'start',
      behavior: reduceMotion ? 'instant' : 'smooth',
    })
  }, [id])
  return detail
}

export function AdminPayments({ api = paymentApi }: { api?: PaymentApi }) {
  const [params, setParams] = useSearchParams()
  const wallet = params.get('paymentTab') === 'wallet'
  const memberId = positiveId(params.get('paymentMember'))

  function navigate(tab: 'payments' | 'wallet', member?: number) {
    setParams((previous) => {
      const next = new URLSearchParams(previous)
      if (tab === 'wallet') next.set('paymentTab', 'wallet')
      else next.delete('paymentTab')
      if (member) next.set('paymentMember', String(member))
      else next.delete('paymentMember')
      return next
    })
  }

  return (
    <section className={common.section}>
      <h2 className={common.sectionTitle}>결제·재화</h2>
      <nav className={styles.tabs} aria-label="결제·재화 메뉴">
        <button
          type="button"
          className={common.button}
          aria-pressed={!wallet}
          onClick={() => navigate('payments')}
        >
          결제 내역
        </button>
        <button
          type="button"
          className={common.button}
          aria-pressed={wallet}
          onClick={() => navigate('wallet', wallet ? memberId : undefined)}
        >
          회원 재화
        </button>
      </nav>
      {wallet ? (
        <WalletTab api={api} memberId={memberId} onSelect={(id) => navigate('wallet', id)} />
      ) : (
        <PaymentTab api={api} onMember={(id) => navigate('wallet', id)} />
      )}
    </section>
  )
}

function PaymentTab({ api, onMember }: { api: PaymentApi; onMember: (id: number) => void }) {
  const [status, setStatus] = useState<PaymentStatus | ''>('')
  const [selectedId, setSelectedId] = useState<number>()
  const [refundResult, setRefundResult] = useState<{
    orderId: string
    status: 'CANCELED' | 'REFUNDING'
  }>()
  const query = useInfiniteQuery({
    queryKey: [...paymentKey, status],
    queryFn: ({ pageParam }) => api.payments({ status: status || undefined }, pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (last) => (last.hasMore ? last.items.at(-1)?.id : undefined),
  })
  const payments = query.data?.pages.flatMap((page) => page.items) ?? []
  const selected = payments.find((payment) => payment.id === selectedId)
  const detail = useDetailScroll(selected?.id)

  return (
    <div className={styles.layout}>
      <section className={styles.panel} aria-label="결제 목록">
        <label className={common.field}>
          결제 상태
          <select
            value={status}
            onChange={(event) => {
              setStatus(event.target.value as PaymentStatus | '')
              setSelectedId(undefined)
            }}
          >
            <option value="">기본 목록 (승인 대기 제외)</option>
            {Object.entries(PAYMENT_STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        {query.isPending ? (
          <HaruLoader label="결제 목록을 불러오는 중" />
        ) : payments.length > 0 ? (
          <ul className={styles.list}>
            {payments.map((payment) => (
              <li key={payment.id}>
                <button
                  type="button"
                  className={styles.row}
                  aria-pressed={selectedId === payment.id}
                  onClick={() => setSelectedId(payment.id)}
                >
                  <span>
                    <strong>{payment.nickname ?? `회원 #${payment.userId}`}</strong>
                    <span>{payment.packageName}</span>
                  </span>
                  <span className={styles.rowEnd}>
                    <strong>{number.format(payment.amount)}원</strong>
                    <span>
                      {payment.status === 'CANCEL_REQUIRED'
                        ? '지급되지 않음'
                        : `${number.format(payment.currencyAmount)} 재화`}
                    </span>
                    <span data-status={payment.status}>
                      {PAYMENT_STATUS_LABELS[payment.status]}
                    </span>
                  </span>
                </button>
              </li>
            ))}
          </ul>
        ) : !query.isError ? (
          <p className={common.hint}>표시할 결제 내역이 없어요.</p>
        ) : null}
        <ListControls
          pending={query.isFetchingNextPage}
          hasMore={query.hasNextPage}
          error={query.isError}
          onMore={() => void query.fetchNextPage()}
          onRetry={() =>
            void (query.isFetchNextPageError ? query.fetchNextPage() : query.refetch())
          }
        />
        {refundResult && (
          <p role="status">
            주문 {refundResult.orderId} ·{' '}
            {refundResult.status === 'CANCELED' ? '환불이 완료됐어요.' : '환불 확인 필요'}
          </p>
        )}
      </section>
      <section ref={detail} className={`${styles.panel} ${styles.detail}`} aria-label="결제 상세">
        {selected ? (
          <PaymentDetail
            key={selected.id}
            payment={selected}
            api={api}
            onMember={() => onMember(selected.userId)}
            onRefund={(result) => setRefundResult({ orderId: selected.orderId, status: result })}
            canChange={!query.isError || query.isFetchNextPageError}
          />
        ) : (
          <p className={common.hint}>목록에서 결제를 고르면 주문 정보를 볼 수 있어요.</p>
        )}
      </section>
    </div>
  )
}

function PaymentDetail({
  payment,
  api,
  onMember,
  onRefund,
  canChange,
}: {
  payment: AdminPayment
  api: PaymentApi
  onMember: () => void
  onRefund: (status: 'CANCELED' | 'REFUNDING') => void
  canChange: boolean
}) {
  const client = useQueryClient()
  const [confirming, setConfirming] = useState(false)
  const [reason, setReason] = useState('')
  const mutationKey = [...paymentKey, 'refund', payment.id]
  const pending = useIsMutating({ mutationKey, exact: true }) > 0
  const refund = useMutation({
    mutationKey,
    mutationFn: () => api.refund(payment.id, reason.trim()),
    onSuccess: (result) => {
      setConfirming(false)
      setReason('')
      onRefund(result.status)
    },
    onSettled: async () => {
      await Promise.all([
        client.invalidateQueries({ queryKey: paymentKey }),
        client.invalidateQueries({ queryKey: [...walletKey, payment.userId] }),
        client.invalidateQueries({ queryKey: ['admin', 'actions'] }),
      ])
    },
  })
  // 응답을 받은 뒤에도 목록 갱신에 실패할 수 있으므로, 버튼과 안내에는 먼저 응답 상태를 쓴다.
  const status = refund.data?.status ?? payment.status
  const canRefund = status === 'DONE' || status === 'REFUNDING'
  const refundLabel = status === 'REFUNDING' ? '환불 다시 확인' : '환불'

  return (
    <>
      <div className={styles.heading}>
        <h3>{payment.packageName}</h3>
        <span data-status={status}>{PAYMENT_STATUS_LABELS[status]}</span>
      </div>
      <dl className={common.detailList}>
        <dt>주문 번호</dt>
        <dd className={styles.orderId}>{payment.orderId}</dd>
        <dt>회원</dt>
        <dd>
          {payment.nickname ?? '이름 없음'} (#{payment.userId})
        </dd>
        <dt>결제 금액</dt>
        <dd>{number.format(payment.amount)}원</dd>
        <dt>충전 재화</dt>
        <dd>
          {status === 'CANCEL_REQUIRED' ? '지급되지 않음' : number.format(payment.currencyAmount)}
        </dd>
        <dt>주문 시각</dt>
        <dd>{date(payment.createdAt)}</dd>
        <dt>승인 시각</dt>
        <dd>{date(payment.approvedAt)}</dd>
        <dt>취소 시각</dt>
        <dd>{date(payment.canceledAt)}</dd>
      </dl>
      {status === 'REFUNDING' && (
        <p className={common.hint}>
          토스에서 아직 취소 결과를 확인하지 못했어요. 같은 주문의 환불을 이어서 확인할 수 있어요.
        </p>
      )}
      {status === 'CANCEL_REQUIRED' && (
        <p className={common.hint}>
          결제 승인 중 회원이 탈퇴했어요. 주문 번호로 토스에서 승인 상태를 확인하고 취소해 주세요.
        </p>
      )}
      {refund.isError && (
        <p className={common.errorText} role="alert">
          {errorMessage(refund.error, '환불을 처리하지 못했어요. 주문 상태를 확인해 주세요.')}
        </p>
      )}
      {confirming && canRefund ? (
        <ConfirmAction
          title={refundLabel}
          description={`${payment.nickname ?? `회원 #${payment.userId}`} · ${number.format(payment.amount)}원 · 재화 ${number.format(payment.currencyAmount)}`}
          reason={reason}
          onReason={setReason}
          onCancel={() => setConfirming(false)}
          onConfirm={() => refund.mutate()}
          pending={pending}
          disabled={!canChange}
        />
      ) : (
        <div className={styles.buttons}>
          <button type="button" className={common.button} onClick={onMember}>
            회원 재화 보기
          </button>
          {canRefund && (
            <button
              type="button"
              className={common.button}
              disabled={pending || !canChange}
              onClick={() => {
                refund.reset()
                setConfirming(true)
              }}
            >
              {refundLabel}
            </button>
          )}
        </div>
      )}
    </>
  )
}

function WalletTab({
  api,
  memberId,
  onSelect,
}: {
  api: PaymentApi
  memberId?: number
  onSelect: (id: number) => void
}) {
  const [input, setInput] = useState('')
  const [search, setSearch] = useState('')
  const members = useInfiniteQuery({
    queryKey: adminKeys.members({ query: search || undefined }),
    queryFn: ({ pageParam }) => api.members({ query: search || undefined }, pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (last) => (last.hasMore ? last.items.at(-1)?.id : undefined),
  })
  const items = members.data?.pages.flatMap((page) => page.items) ?? []
  const detail = useDetailScroll(memberId)

  return (
    <div className={styles.layout}>
      <section className={styles.panel} aria-label="회원 목록">
        <form
          className={styles.search}
          role="search"
          onSubmit={(event) => {
            event.preventDefault()
            setSearch(input.trim())
          }}
        >
          <label className={common.field}>
            회원 검색
            <input
              type="search"
              placeholder="닉네임 또는 회원 번호"
              maxLength={30}
              value={input}
              onChange={(event) => setInput(event.target.value)}
            />
          </label>
          <button className={common.button}>검색</button>
        </form>
        {members.isPending ? (
          <HaruLoader label="회원 목록을 불러오는 중" />
        ) : items.length > 0 ? (
          <ul className={styles.list}>
            {items.map((member) => (
              <li key={member.id}>
                <button
                  type="button"
                  className={styles.row}
                  aria-pressed={memberId === member.id}
                  onClick={() => onSelect(member.id)}
                >
                  <strong>{member.nickname}</strong>
                  <span>#{member.id}</span>
                </button>
              </li>
            ))}
          </ul>
        ) : !members.isError ? (
          <p className={common.hint}>검색한 회원이 없어요.</p>
        ) : null}
        <ListControls
          pending={members.isFetchingNextPage}
          hasMore={members.hasNextPage}
          error={members.isError}
          onMore={() => void members.fetchNextPage()}
          onRetry={() =>
            void (members.isFetchNextPageError ? members.fetchNextPage() : members.refetch())
          }
        />
      </section>
      <section
        ref={detail}
        className={`${styles.panel} ${styles.detail}`}
        aria-label="회원 재화 상세"
      >
        {memberId ? (
          <WalletDetail key={memberId} api={api} memberId={memberId} />
        ) : (
          <p className={common.hint}>회원을 고르면 잔액과 재화 내역을 볼 수 있어요.</p>
        )}
      </section>
    </div>
  )
}

function WalletDetail({ api, memberId }: { api: PaymentApi; memberId: number }) {
  const client = useQueryClient()
  const me = useAdminMe(false)
  const member = useQuery({
    queryKey: adminKeys.member(memberId),
    queryFn: () => api.member(memberId),
    retry: false,
  })
  const wallet = useInfiniteQuery({
    queryKey: [...walletKey, memberId],
    queryFn: ({ pageParam }) => api.wallet(memberId, pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (last) => (last.hasMore ? last.entries.at(-1)?.id : undefined),
    retry: false,
  })
  const [kind, setKind] = useState<WalletAdjustment['kind']>()
  const [amount, setAmount] = useState('')
  const [reason, setReason] = useState('')
  const mutationKey = [...walletKey, memberId, 'adjust']
  const pending = useIsMutating({ mutationKey, exact: true }) > 0
  const adjust = useMutation({
    mutationKey,
    mutationFn: (input: WalletAdjustment) => api.adjust(memberId, input, me.data?.id),
    onSuccess: (result) => {
      client.setQueryData<typeof wallet.data>(
        [...walletKey, memberId],
        (data) =>
          data && {
            ...data,
            pages: data.pages.map((page) => ({ ...page, balance: result.balance })),
          },
      )
      setKind(undefined)
    },
    onSettled: async () => {
      await Promise.all([
        client.invalidateQueries({ queryKey: [...walletKey, memberId] }),
        client.invalidateQueries({ queryKey: ['admin', 'actions'] }),
      ])
    },
  })
  const first = wallet.data?.pages[0]
  const entries = wallet.data?.pages.flatMap((page) => page.entries) ?? []
  const quantity = Number(amount)
  const quantityValid = /^\d+$/.test(amount) && quantity >= 1 && quantity <= 1_000_000
  const uncertain = adjust.isError && isWalletAdjustmentUncertain(adjust.error)
  const retrying =
    uncertain &&
    adjust.variables?.kind === kind &&
    adjust.variables?.amount === quantity &&
    adjust.variables?.reason === reason.trim()
  const tooMuch = kind === 'revoke' && first !== undefined && quantity > first.balance && !retrying
  const ownWallet = me.data?.id === memberId
  const unavailable = getHttpStatus(wallet.error) === 404

  return (
    <>
      <h3>
        {member.data?.nickname ?? '회원'} #{memberId}
      </h3>
      {wallet.isPending ? (
        <HaruLoader label="회원 재화를 불러오는 중" />
      ) : unavailable ? (
        <p className={common.hint}>이 회원의 지갑이 없어요.</p>
      ) : first ? (
        <>
          <p className={styles.balance}>
            현재 잔액 <strong>{number.format(first.balance)}</strong>
          </p>
          {ownWallet ? (
            <p className={common.hint}>자기 계정에는 재화를 지급하거나 회수할 수 없어요.</p>
          ) : kind ? (
            <ConfirmAction
              title={kind === 'grant' ? '재화 지급' : '재화 회수'}
              description={`${member.data?.nickname ?? '회원'} #${memberId}`}
              reason={reason}
              onReason={setReason}
              onCancel={() => setKind(undefined)}
              onConfirm={() => adjust.mutate({ kind, amount: quantity, reason: reason.trim() })}
              pending={pending}
              disabled={!quantityValid || tooMuch || !member.isSuccess || wallet.isRefetchError}
            >
              <label className={common.field}>
                수량 (1~1,000,000)
                <input
                  inputMode="numeric"
                  value={amount}
                  onChange={(event) => setAmount(event.target.value)}
                />
              </label>
              {tooMuch && <p className={common.errorText}>현재 잔액보다 많이 회수할 수 없어요.</p>}
            </ConfirmAction>
          ) : (
            <div className={styles.buttons}>
              {(['grant', 'revoke'] as const).map((action) => (
                <button
                  type="button"
                  key={action}
                  className={common.button}
                  disabled={pending || !member.isSuccess || wallet.isRefetchError}
                  onClick={() => {
                    adjust.reset()
                    setAmount('')
                    setReason('')
                    setKind(action)
                  }}
                >
                  {action === 'grant' ? '지급' : '회수'}
                </button>
              ))}
            </div>
          )}
          {adjust.isError && (
            <p className={common.errorText} role="alert">
              {uncertain
                ? '결과를 확인하지 못했어요. 수량과 사유를 그대로 두고 다시 실행하면 같은 요청을 확인합니다.'
                : errorMessage(
                    adjust.error,
                    '재화를 변경하지 못했어요. 잔액과 내역을 확인해 주세요.',
                  )}
            </p>
          )}
          {adjust.isSuccess && (
            <p role="status">
              {adjust.data.replayed ? '이미 반영된 요청이에요.' : '재화 내역을 반영했어요.'}
            </p>
          )}
          <h4 className={common.subTitle}>재화 내역</h4>
          {entries.length > 0 ? (
            <ul className={styles.list}>
              {entries.map((entry) => (
                <li className={styles.entry} key={entry.id}>
                  <span>
                    <strong>{LEDGER_LABELS[entry.reason]}</strong>
                    <span>{date(entry.createdAt)}</span>
                    {(entry.paymentId !== null ||
                      entry.itemId !== null ||
                      entry.adminActionId !== null) && (
                      <span>
                        {[
                          entry.paymentId !== null && `결제 #${entry.paymentId}`,
                          entry.itemId !== null && `아이템 #${entry.itemId}`,
                          entry.adminActionId !== null && `조치 #${entry.adminActionId}`,
                        ]
                          .filter(Boolean)
                          .join(' · ')}
                      </span>
                    )}
                  </span>
                  <strong className={styles.rowEnd}>
                    {entry.amount > 0 ? '+' : ''}
                    {number.format(entry.amount)}
                  </strong>
                </li>
              ))}
            </ul>
          ) : (
            <p className={common.hint}>재화 내역이 없어요.</p>
          )}
        </>
      ) : null}
      {!unavailable && (
        <ListControls
          pending={wallet.isFetchingNextPage}
          hasMore={wallet.hasNextPage}
          error={wallet.isError}
          onMore={() => void wallet.fetchNextPage()}
          onRetry={() =>
            void (wallet.isFetchNextPageError ? wallet.fetchNextPage() : wallet.refetch())
          }
        />
      )}
    </>
  )
}

function ConfirmAction({
  title,
  description,
  reason,
  onReason,
  children,
  onCancel,
  onConfirm,
  pending,
  disabled,
}: {
  title: string
  description: string
  reason: string
  onReason: (reason: string) => void
  children?: ReactNode
  onCancel: () => void
  onConfirm: () => void
  pending: boolean
  disabled?: boolean
}) {
  const canSubmit = !disabled && !pending && validReason(reason)
  return (
    <form
      onSubmit={(event: FormEvent<HTMLFormElement>) => event.preventDefault()}
      className={styles.confirm}
      aria-label={title}
      aria-busy={pending}
    >
      <fieldset disabled={pending}>
        <legend>{title}</legend>
        <p>{description}</p>
        {children}
        <label className={common.field}>
          사유 (1~200자)
          <input value={reason} onChange={(event) => onReason(event.target.value)} />
        </label>
        <div className={styles.buttons}>
          <button type="button" className={common.button} onClick={onCancel}>
            취소
          </button>
          <button
            type="button"
            className={`${common.button} ${styles.confirmButton}`}
            disabled={!canSubmit}
            aria-busy={pending}
            onClick={onConfirm}
          >
            {pending ? <HaruLoader size="inline" label="처리하는 중" /> : title + ' 실행'}
          </button>
        </div>
      </fieldset>
    </form>
  )
}

function ListControls({
  pending,
  hasMore,
  error,
  onMore,
  onRetry,
}: {
  pending: boolean
  hasMore: boolean
  error: boolean
  onMore: () => void
  onRetry: () => void
}) {
  if (error) {
    return (
      <div className={common.errorRow} role="alert">
        불러오지 못했어요.
        <button type="button" className={common.button} onClick={onRetry}>
          다시 시도
        </button>
      </div>
    )
  }
  if (!hasMore) return null
  return (
    <button type="button" className={common.button} disabled={pending} onClick={onMore}>
      {pending ? <HaruLoader size="inline" label="불러오는 중" /> : '더 보기'}
    </button>
  )
}
