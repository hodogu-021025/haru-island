import { useCallback, useId, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { HaruLoader } from '@/shared/ui'
import type { ShopApi } from './shopApi'
import styles from './MemberShop.module.css'

const number = new Intl.NumberFormat('ko-KR')

export function ChargePackages({
  userId,
  loadPackages,
}: {
  userId: number | 'preview'
  loadPackages: ShopApi['packages']
}) {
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
                onChange={() => setSelectedId(item.id)}
              />
              <span className={styles.packageDetails}>
                <strong>{item.name}</strong>
                <span>조개 {number.format(item.currencyAmount)}개</span>
              </span>
              <strong>{number.format(item.price)}원</strong>
            </label>
          ))}
        </div>
      )}
    </section>
  )
}
