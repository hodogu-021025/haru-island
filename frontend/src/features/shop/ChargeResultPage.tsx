import { useEffect, useRef } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { getApiError } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { shopApi } from './shopApi'
import styles from './MemberShop.module.css'

const number = new Intl.NumberFormat('ko-KR')

export function ChargeSuccessPage() {
  const [params] = useSearchParams()
  const paymentKey = params.get('paymentKey') ?? ''
  const orderId = params.get('orderId') ?? ''
  const rawAmount = params.get('amount') ?? ''
  const amount = Number(rawAmount)
  const valid = Boolean(
    paymentKey && orderId && /^\d+$/.test(rawAmount) && Number.isSafeInteger(amount) && amount > 0,
  )
  const client = useQueryClient()
  const started = useRef(false)
  const { mutate, data, error, isPending } = useMutation({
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

  return (
    <main className={styles.shop} aria-labelledby="charge-result">
      <h1 id="charge-result">조개 충전 결과</h1>
      {!valid && <p role="alert">결제 정보를 확인할 수 없어요.</p>}
      {valid && isPending && <HaruLoader label="결제 결과를 확인하는 중" />}
      {data && <p role="status">조개 {number.format(data.currencyAmount)}개를 충전했어요.</p>}
      {error && (
        <p role="alert">
          {getApiError(error)?.message ?? '결제 결과를 확인하지 못했어요.'}{' '}
          <button type="button" onClick={() => mutate()}>
            다시 확인
          </button>
        </p>
      )}
      <Link to="/" replace>
        섬으로 돌아가기
      </Link>
    </main>
  )
}

export function ChargeFailPage() {
  const [params] = useSearchParams()
  const canceled = params.get('code') === 'PAY_PROCESS_CANCELED'
  return (
    <main className={styles.shop} aria-labelledby="charge-result">
      <h1 id="charge-result">{canceled ? '결제가 취소됐어요' : '결제를 완료하지 못했어요'}</h1>
      <p>섬으로 돌아가 상점에서 다시 시도할 수 있어요.</p>
      <Link to="/" replace>
        섬으로 돌아가기
      </Link>
    </main>
  )
}
