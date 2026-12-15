import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router'
import type { TossPaymentsWidgets } from '@tosspayments/tosspayments-sdk'
import { HaruLoader } from '@/shared/ui'
import { canOpenTestCheckout, testWidgetKey } from './checkout'
import type { shopApi } from './shopApi'
import styles from './MemberShop.module.css'

function widgetErrorCode(error: unknown) {
  if (!error || typeof error !== 'object' || !('code' in error)) return ''
  return typeof error.code === 'string' && /^[A-Z0-9_]{3,80}$/.test(error.code) ? error.code : ''
}

type Order = Awaited<ReturnType<typeof shopApi.createOrder>>
const widgetTimeoutMs = 60_000
const number = new Intl.NumberFormat('ko-KR')
const sample = { orderId: 'preview', orderName: '조개 100개', amount: 1000, currencyAmount: 100 }

export function ChargeWidgetPage({ preview = false }: { preview?: boolean }) {
  const location = useLocation()
  const order: Order | undefined = preview
    ? (location.state?.order ?? sample)
    : location.state?.order
  const [message, setMessage] = useState('')
  const [loading, setLoading] = useState(false)
  const [paying, setPaying] = useState(false)
  const [timedOut, setTimedOut] = useState(false)
  const [ready, setReady] = useState(false)
  const run = useRef<AbortController | null>(null)
  const checkout = useRef<{
    widgets: TossPaymentsWidgets
    methods: Awaited<ReturnType<TossPaymentsWidgets['renderPaymentMethods']>>
  } | null>(null)
  const cleanup = useRef<(() => void)[]>([])
  useEffect(
    () => () => {
      run.current?.abort()
      cleanup.current.forEach((dispose) => dispose())
    },
    [],
  )

  async function open() {
    if (!order || !canOpenTestCheckout || run.current || ready) return
    const current = new AbortController()
    const timeout = window.setTimeout(() => {
      current.abort()
      cleanup.current.splice(0).forEach((destroy) => destroy())
      setTimedOut(true)
      setLoading(false)
      setMessage('토스 결제수단을 불러오지 못했어요. 다시 불러와도 새 주문은 만들어지지 않아요.')
    }, widgetTimeoutMs)
    current.signal.addEventListener('abort', () => window.clearTimeout(timeout), { once: true })
    run.current = current
    setLoading(true)
    setMessage('')
    try {
      const { ANONYMOUS, loadTossPayments } = await import('@tosspayments/tosspayments-sdk')
      const toss = await loadTossPayments(testWidgetKey)
      current.signal.throwIfAborted()
      const widgets = toss.widgets({ customerKey: ANONYMOUS })
      await widgets.setAmount({ currency: 'KRW', value: order.amount })
      current.signal.throwIfAborted()
      const methods = await widgets.renderPaymentMethods({
        selector: '#toss-payment-methods',
        variantKey: 'DEFAULT',
      })
      if (current.signal.aborted) {
        await methods.destroy()
        return
      }
      cleanup.current.push(() => void methods.destroy().catch(() => undefined))
      const agreement = await widgets.renderAgreement({
        selector: '#toss-agreement',
        variantKey: 'AGREEMENT',
      })
      if (current.signal.aborted) {
        await agreement.destroy()
        return
      }
      cleanup.current.push(() => void agreement.destroy().catch(() => undefined))
      checkout.current = { widgets, methods }
      setReady(true)
    } catch (error) {
      if (!current.signal.aborted) {
        const dispose = cleanup.current.splice(0)
        dispose.forEach((destroy) => destroy())
        const code = widgetErrorCode(error)
        setMessage(`토스 결제 위젯을 불러오지 못했어요.${code ? ` (${code})` : ''}`)
      }
    } finally {
      window.clearTimeout(timeout)
      if (!current.signal.aborted) {
        run.current = null
        setLoading(false)
      }
    }
  }

  async function pay() {
    const payment = checkout.current
    if (!payment || !order || preview || paying) return
    setPaying(true)
    setMessage('')
    try {
      const method = await payment.methods.getSelectedPaymentMethod()
      if (method.method !== 'CARD') {
        setMessage('카드 결제수단을 선택해 주세요.')
        return
      }
      await payment.widgets.requestPayment({
        orderId: order.orderId,
        orderName: order.orderName,
        successUrl: `${window.location.origin}/payments/success`,
        failUrl: `${window.location.origin}/payments/fail`,
      })
    } catch (error) {
      const code = widgetErrorCode(error)
      setMessage(
        code === 'USER_CANCEL'
          ? '결제를 취소했어요.'
          : `결제를 시작하지 못했어요.${code ? ` (${code})` : ''}`,
      )
    } finally {
      setPaying(false)
    }
  }

  return (
    <main className={`${styles.shop} ${styles.checkoutPage}`} aria-labelledby="checkout-title">
      <header className={styles.shopTitle}>
        <Link
          to={preview ? '/dev/world?preview=member-shop' : '/'}
          className={styles.checkoutBack}
          aria-label={preview ? '상점 미리보기로 돌아가기' : '섬으로 돌아가기'}
        >
          <svg width="24" height="24" viewBox="0 0 24 24" fill="none" aria-hidden="true">
            <circle cx="12" cy="12" r="9.5" stroke="currentColor" strokeWidth="1.5" />
            <path
              d="m13.5 8-4 4 4 4"
              stroke="currentColor"
              strokeWidth="1.7"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </svg>
        </Link>
        <h1 id="checkout-title">조개 충전</h1>
      </header>
      {order && (
        <dl className={styles.checkoutSummary}>
          <div>
            <dt>충전 수량</dt>
            <dd>조개 {number.format(order.currencyAmount)}개</dd>
          </div>
          <div>
            <dt>결제 금액</dt>
            <dd>{number.format(order.amount)}원</dd>
          </div>
        </dl>
      )}
      {message && <p role="alert">{message}</p>}
      {order && canOpenTestCheckout ? (
        <>
          {timedOut && (
            <button
              type="button"
              className={`${styles.primary} ${styles.checkoutPay}`}
              onClick={() => window.location.reload()}
            >
              결제수단 다시 불러오기
            </button>
          )}
          {!ready && !timedOut && (
            <button
              type="button"
              className={`${styles.primary} ${styles.checkoutPay}`}
              disabled={loading}
              onClick={() => void open()}
            >
              {loading ? (
                <HaruLoader size="inline" tone="onColor" label="결제수단과 약관을 불러오는 중" />
              ) : (
                '토스 테스트 결제창 열기'
              )}
            </button>
          )}
          <div id="toss-payment-methods" />
          <div id="toss-agreement" />
          {ready && !preview && (
            <button
              type="button"
              className={`${styles.primary} ${styles.checkoutPay}`}
              disabled={paying}
              onClick={() => void pay()}
            >
              {paying ? (
                <HaruLoader size="inline" tone="onColor" label="결제 요청 중" />
              ) : (
                '토스로 테스트 결제하기'
              )}
            </button>
          )}
        </>
      ) : (
        <p>
          {order
            ? '테스트 결제 키 설정을 확인해 주세요.'
            : '상점에서 충전 상품을 먼저 선택해 주세요.'}
        </p>
      )}
      {preview && <p className={styles.checkoutNote}>미리보기에서는 결제창만 확인할 수 있어요.</p>}
    </main>
  )
}
