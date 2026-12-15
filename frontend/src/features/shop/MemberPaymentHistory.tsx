import { useQuery } from '@tanstack/react-query'
import { HaruLoader } from '@/shared/ui'
import type { ShopApi } from './shopApi'
import { dateFormat } from './shared'
import styles from './MemberShop.module.css'

const won = new Intl.NumberFormat('ko-KR')
const statusLabels = new Map([
  ['DONE', '결제 완료'],
  ['FAILED', '결제 실패'],
  ['REFUNDING', '환불 확인 중'],
  ['CANCEL_REQUIRED', '취소 확인 중'],
  ['CANCELED', '환불 완료'],
])

export function MemberPaymentHistory({
  userId,
  loadPayments,
}: {
  userId: number | 'preview'
  loadPayments: ShopApi['listPayments']
}) {
  const payments = useQuery({
    queryKey: ['member-shop', userId, 'payments'],
    queryFn: ({ signal }) => loadPayments(signal),
  })

  return (
    <section aria-label="내 결제 내역">
      {payments.isPending && <HaruLoader label="결제 내역을 불러오는 중" />}
      {payments.isError && (
        <div className={styles.notice}>
          <p role="alert">결제 내역을 불러오지 못했어요.</p>
          <button
            type="button"
            disabled={payments.isFetching}
            onClick={() => void payments.refetch()}
          >
            다시 시도
          </button>
        </div>
      )}
      {payments.isSuccess && payments.data.length === 0 && <p>아직 결제 내역이 없어요.</p>}
      {!!payments.data?.length && (
        <ul className={styles.rows}>
          {payments.data.map((payment) => {
            const date = payment.approvedAt ?? payment.createdAt
            return (
              <li key={payment.orderId}>
                <div>
                  <strong>{payment.packageName}</strong>
                  <span>
                    {payment.approvedAt ? '결제일' : '주문일'}{' '}
                    <time dateTime={date}>{dateFormat.format(new Date(date))}</time>
                  </span>
                  {payment.canceledAt && (
                    <span>
                      환불일{' '}
                      <time dateTime={payment.canceledAt}>
                        {dateFormat.format(new Date(payment.canceledAt))}
                      </time>
                    </span>
                  )}
                </div>
                <div className={styles.paymentAmount}>
                  <strong>{won.format(payment.amount)}원</strong>
                  <span data-credit={payment.status === 'DONE'}>
                    {statusLabels.get(payment.status) ?? '상태 확인 중'}
                  </span>
                </div>
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}
