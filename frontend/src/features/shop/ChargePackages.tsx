import { useCallback, useEffect, useId, useRef, useState } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { getApiError } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { canOpenTestCheckout, ChargePackageChanged, prepareTestCheckout } from './checkout'
import type { ChargePackage, ShopApi } from './shopApi'
import styles from './MemberShop.module.css'

const number = new Intl.NumberFormat('ko-KR')

export function ChargePackages({
  userId,
  loadPackages,
}: {
  userId: number | 'preview'
  loadPackages: ShopApi['packages']
}) {
  const navigate = useNavigate()
  const group = useId()
  const heading = useRef<HTMLHeadingElement>(null)
  const focusHeading = useCallback((element: HTMLHeadingElement | null) => {
    heading.current = element
    element?.focus()
  }, [])
  const [selectedId, setSelectedId] = useState<number>()
  const packages = useQuery({
    queryKey: ['member-shop', userId, 'packages'],
    queryFn: loadPackages,
  })

  const active = useRef<AbortController | null>(null)
  useEffect(() => () => active.current?.abort(), [])
  const checkout = useMutation({
    mutationFn: async (item: ChargePackage) => {
      const request = new AbortController()
      active.current = request
      try {
        const order = await prepareTestCheckout(item, request.signal)
        void navigate('/payments/checkout', { state: { order } })
      } catch (error) {
        if (!request.signal.aborted) throw error
      } finally {
        active.current = null
      }
    },
    onError: (error) => {
      if (error instanceof ChargePackageChanged) {
        setSelectedId(undefined)
        void packages.refetch()
      }
    },
  })
  const selected = packages.isSuccess
    ? packages.data.find((item) => item.id === selectedId)
    : undefined
  const checkoutAvailable = canOpenTestCheckout

  return (
    <section className={styles.chargePackages} aria-labelledby={group}>
      <h2 id={group} tabIndex={-1} ref={focusHeading}>
        충전 상품 선택
      </h2>
      {packages.isPending && <HaruLoader label="충전 상품을 불러오는 중" />}
      {packages.isError && (
        <p role="alert">
          충전 상품을 불러오지 못했어요.{' '}
          <button
            type="button"
            disabled={packages.isFetching}
            onClick={() => {
              heading.current?.focus()
              void packages.refetch()
            }}
          >
            다시 시도
          </button>
        </p>
      )}
      {packages.isSuccess && packages.data.length === 0 && <p>판매 중인 충전 상품이 없어요.</p>}
      {packages.isSuccess && packages.data.length > 0 && (
        <div role="radiogroup" aria-labelledby={group} className={styles.packageList}>
          {packages.data.map((item) => (
            <label key={item.id} className={styles.packageOption}>
              <input
                type="radio"
                name={group}
                checked={selectedId === item.id}
                disabled={checkout.isPending}
                onChange={() => {
                  setSelectedId(item.id)
                  checkout.reset()
                }}
              />
              <span className={styles.packageCheck} aria-hidden="true">
                ✓
              </span>
              <strong className={styles.packageQuantity}>
                조개 {number.format(item.currencyAmount)}개
              </strong>
              <span className={styles.packagePrice}>{number.format(item.price)}원</span>
            </label>
          ))}
        </div>
      )}
      {checkout.error && (
        <p role="alert">
          {getApiError(checkout.error)?.message ??
            (checkout.error instanceof ChargePackageChanged
              ? checkout.error.message
              : '결제창을 열지 못했어요. 다시 시도해 주세요.')}
        </p>
      )}
      {packages.isSuccess && packages.data.length > 0 && (
        <div className={styles.actions}>
          {checkoutAvailable ? (
            <button
              type="button"
              className={styles.primary}
              disabled={!selected || checkout.isPending || packages.isFetching}
              onClick={() => {
                if (!selected || active.current || checkout.isPending) return
                if (userId === 'preview') {
                  void navigate('/dev/shop?widget=1', {
                    state: {
                      order: {
                        orderId: 'preview',
                        orderName: selected.name,
                        amount: selected.price,
                        currencyAmount: selected.currencyAmount,
                      },
                    },
                  })
                } else checkout.mutate(selected)
              }}
            >
              {checkout.isPending ? (
                <HaruLoader size="inline" tone="onColor" label="결제 주문을 만드는 중" />
              ) : userId === 'preview' ? (
                '토스 결제창 미리보기'
              ) : (
                '토스 테스트 결제'
              )}
            </button>
          ) : (
            <p>
              {userId === 'preview'
                ? '미리보기에서는 상품만 선택할 수 있어요.'
                : '테스트 결제 설정을 확인해 주세요.'}
            </p>
          )}
        </div>
      )}
    </section>
  )
}
