import { useEffect, useRef, type ReactNode } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { getApiError } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { shopApi } from './shopApi'
import styles from './ChargeResultPage.module.css'

const number = new Intl.NumberFormat('ko-KR')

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
        return await shopApi.confirmCharge({ paymentKey, orderId, amount })
      } catch (cause) {
        if (getApiError(cause)?.code !== 'PAYMENT_ALREADY_PROCESSED') throw cause
        const order = (await shopApi.listPayments()).find((entry) => entry.orderId === orderId)
        if (order?.status !== 'DONE' || order.amount !== amount) throw cause
        return { currencyAmount: order.currencyAmount }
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
    return (
      <ChargeResult
        title="충전 결과를 확인하지 못했어요"
        tone="error"
        onRetry={valid ? () => mutate() : undefined}
      >
        <p role="alert">
          {valid
            ? (getApiError(error)?.message ?? '잠시 후 다시 확인해 주세요.')
            : '결제 정보를 확인할 수 없어요.'}
        </p>
      </ChargeResult>
    )
  }

  if (data) {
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
