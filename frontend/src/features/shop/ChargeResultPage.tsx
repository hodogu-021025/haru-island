import { useEffect, useRef, type ReactNode } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { shopApi } from './shopApi'
import styles from './ChargeResultPage.module.css'

const number = new Intl.NumberFormat('ko-KR')

const notices = {
  amountMismatch: [
    '결제 금액이 주문 정보와 일치하지 않아요',
    '상점의 결제 내역에서 실제 결제 금액을 확인해 주세요.',
  ],
  FAILED: ['결제가 승인되지 않았어요', '조개가 충전되지 않았어요.'],
  CANCELED: ['환불이 완료됐어요', '상점의 결제 내역에서 환불 내역을 확인할 수 있어요.'],
  REFUNDING: ['환불을 확인하고 있어요', '잠시 후 상점의 결제 내역을 확인해 주세요.'],
  unavailable: [
    '이미 처리된 주문이에요',
    '최근 결제 내역에서 이 주문을 확인할 수 없어요. 확인이 필요하면 섬의 더보기에서 내 문의를 열어 주세요.',
  ],
} as const

function ChargeResult({
  title,
  tone,
  children,
  onRetry,
}: {
  title: string
  tone: 'success' | 'neutral' | 'error'
  children?: ReactNode
  onRetry?: () => void
}) {
  return (
    <main className={styles.page} aria-labelledby="charge-result">
      <div className={styles.card} data-tone={tone}>
        {tone !== 'neutral' && <span className={styles.icon} aria-hidden="true" />}
        <h1 id="charge-result">{title}</h1>
        {children}
        <div className={styles.actions}>
          {onRetry && (
            <button type="button" className={styles.retry} onClick={onRetry}>
              다시 확인
            </button>
          )}
          <Link to="/" replace className={styles.returnLink}>
            섬으로 돌아가기
          </Link>
        </div>
      </div>
    </main>
  )
}

export function ChargeSuccessPage() {
  const [params] = useSearchParams()
  const paymentKey = params.get('paymentKey') ?? ''
  const orderId = params.get('orderId') ?? ''
  const rawAmount = params.get('amount') ?? ''
  const amount = Number(rawAmount)
  const valid = Boolean(
    paymentKey && orderId && /^\d+$/.test(rawAmount) && Number.isSafeInteger(amount) && amount > 0,
  )
  return (
    <ChargeConfirmation
      key={JSON.stringify([paymentKey, orderId, rawAmount])}
      paymentKey={paymentKey}
      orderId={orderId}
      amount={amount}
      valid={valid}
    />
  )
}

function ChargeConfirmation({
  paymentKey,
  orderId,
  amount,
  valid,
}: {
  paymentKey: string
  orderId: string
  amount: number
  valid: boolean
}) {
  const client = useQueryClient()
  const started = useRef(false)
  const { mutate, data, error } = useMutation({
    mutationFn: async () => {
      try {
        const charge = await shopApi.confirmCharge({ paymentKey, orderId, amount })
        return { status: 'charged', currencyAmount: charge.currencyAmount } as const
      } catch (cause) {
        const apiError = getApiError(cause)
        const code = apiError?.code
        if (code !== 'PAYMENT_ALREADY_PROCESSED' && code !== 'PAYMENT_CONFIRM_FAILED') throw cause
        const payments = await shopApi.listPayments().catch(() => {
          throw cause
        })
        const order = payments.find((entry) => entry.orderId === orderId)
        if (order && order.amount !== amount) return { status: 'amountMismatch' } as const
        switch (order?.status) {
          case 'DONE':
            return { status: 'charged', currencyAmount: order.currencyAmount } as const
          case 'FAILED':
            return {
              status: 'FAILED',
              reason:
                apiError?.code === 'PAYMENT_CONFIRM_FAILED' ? apiError.message.trim() : undefined,
            } as const
          case 'REFUNDING':
          case 'CANCELED':
            return { status: order.status } as const
          default:
            // READY 주문은 내역에 없으므로 승인 결과가 불확실할 때는 같은 주문을 재시도한다.
            if (code === 'PAYMENT_ALREADY_PROCESSED') return { status: 'unavailable' } as const
            throw cause
        }
      }
    },
    onSettled: () => client.invalidateQueries({ queryKey: ['member-shop'] }),
  })
  useEffect(() => {
    if (!valid || started.current) return
    started.current = true
    mutate()
  }, [mutate, valid])

  if (!valid || error) {
    const apiError = getApiError(error)
    const status = getHttpStatus(error)
    const canRetry =
      valid &&
      apiError?.code !== 'PAYMENT_AMOUNT_MISMATCH' &&
      (status == null ||
        status >= 500 ||
        status === 408 ||
        status === 429 ||
        apiError?.code === 'PAYMENT_ALREADY_PROCESSED')
    return (
      <ChargeResult
        title="충전 결과를 확인하지 못했어요"
        tone="error"
        onRetry={canRetry ? () => mutate() : undefined}
      >
        <p role="alert">
          {apiError?.message ||
            (canRetry ? '잠시 후 다시 확인해 주세요.' : '결제 정보를 확인할 수 없어요.')}
        </p>
        {canRetry && <p>다시 결제하기 전에 [다시 확인]을 눌러 주세요.</p>}
      </ChargeResult>
    )
  }

  if (data && data.status !== 'charged') {
    const [title, message] = notices[data.status]
    return (
      <ChargeResult
        title={title}
        tone={data.status === 'FAILED' || data.status === 'amountMismatch' ? 'error' : 'neutral'}
      >
        <p role="status">{data.status === 'FAILED' && data.reason ? data.reason : message}</p>
      </ChargeResult>
    )
  }

  if (data?.status === 'charged') {
    return (
      <ChargeResult title="조개 충전 완료" tone="success">
        <p role="status" className={styles.quantity}>
          + 조개 {number.format(data.currencyAmount)}개
        </p>
      </ChargeResult>
    )
  }

  return (
    <ChargeResult title="충전 결과 확인 중" tone="neutral">
      <HaruLoader label="결제 결과를 확인하는 중" />
    </ChargeResult>
  )
}

export function ChargeFailPage() {
  const [params] = useSearchParams()
  const canceled = params.get('code') === 'PAY_PROCESS_CANCELED'
  return (
    <ChargeResult title={canceled ? '결제가 취소됐어요' : '결제를 완료하지 못했어요'} tone="error">
      <p>섬으로 돌아가 상점에서 다시 시도할 수 있어요.</p>
    </ChargeResult>
  )
}
