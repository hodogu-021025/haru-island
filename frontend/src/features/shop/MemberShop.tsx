import { useCallback, useLayoutEffect, useRef, useState } from 'react'
import { useIsMutating, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getApiError } from '@/shared/api'
import { HaruLoader, WindowHeader, windowStyles } from '@/shared/ui'
import nightImage from './assets/night.jpg'
import sunsetImage from './assets/sunset.jpg'
import {
  isDrawType,
  shopApi,
  type DrawType,
  type ShopApi,
  type ShopItem,
  type Wallet,
} from './shopApi'
import styles from './MemberShop.module.css'
import { ChargePackages } from './ChargePackages'
import { DrawPanel, type AvatarControl } from './DrawPanel'
import { MemberPaymentHistory } from './MemberPaymentHistory'
import { OwnedItems, type IslandThemeControl } from './OwnedItems'
import { shopKeys } from './queries'
import { dateFormat, focusOnMount, number } from './shared'

const themePreviews = new Map([
  ['sunset', { image: sunsetImage, description: '주황빛 하늘과 노을이 비치는 바다' }],
  ['night', { image: nightImage, description: '남색 하늘과 달빛이 비치는 바다' }],
])
const reasons: Record<string, string> = {
  CHARGE: '조개 충전',
  PURCHASE: '아이템 구매',
  DRAW: '캐릭터·펫 뽑기',
  REFUND: '환불',
  REFUND_ROLLBACK: '환불 되돌림',
  ADMIN_GRANT: '조개 지급',
  ADMIN_REVOKE: '조개 회수',
}

export function MemberShop({
  userId,
  onClose,
  islandTheme,
  avatar,
  initialDraw,
}: {
  userId: number
  onClose: () => void
  islandTheme?: IslandThemeControl
  avatar?: AvatarControl
  /** 넘기면 그 뽑기 탭을 연 채로 시작한다 (캐릭터 창에서 잠긴 것을 눌렀을 때) */
  initialDraw?: DrawType
}) {
  return (
    <ShopPanel
      key={userId}
      userId={userId}
      api={shopApi}
      onClose={onClose}
      islandTheme={islandTheme}
      avatar={avatar}
      initialDraw={initialDraw}
    />
  )
}

export function ShopPanel({
  userId,
  api,
  onClose,
  islandTheme,
  avatar,
  initialDraw,
}: {
  userId: number | 'preview'
  api: ShopApi
  onClose?: () => void
  /** 넘기면 보유 아이템의 테마를 내 섬에 적용할 수 있다 */
  islandTheme?: IslandThemeControl
  /** 넘기면 뽑기에 그림이 보이고 뽑은 것을 바로 쓸 수 있다 */
  avatar?: AvatarControl
  initialDraw?: DrawType
}) {
  const client = useQueryClient()
  // 구매와 뽑기는 둘 다 조개를 쓰므로 하나를 처리하는 동안 다른 하나도 막는다.
  const spending = useIsMutating({ mutationKey: shopKeys.all(userId) }) > 0
  const [charging, setCharging] = useState(false)
  const restoreBalanceFocus = useRef(false)
  const balanceCard = useRef<HTMLButtonElement>(null)
  useLayoutEffect(() => {
    if (!charging && restoreBalanceFocus.current) {
      restoreBalanceFocus.current = false
      balanceCard.current?.focus()
    }
  }, [charging])
  const wallet = useQuery({ queryKey: shopKeys.wallet(userId), queryFn: api.wallet })
  const items = useQuery({ queryKey: shopKeys.items(userId), queryFn: api.items })
  const owned = useQuery({ queryKey: shopKeys.owned(userId), queryFn: api.owned })
  const [tab, setTab] = useState<'items' | DrawType | 'owned' | 'history' | 'payments'>(
    initialDraw ?? 'items',
  )
  const [selected, setSelected] = useState<ShopItem>()
  const [drawConfirming, setDrawConfirming] = useState(false)
  const [purchasedName, setPurchasedName] = useState('')
  const submitting = useRef(false)
  const confirmationPanel = useRef<HTMLElement>(null)
  const focusConfirmation = useCallback((element: HTMLElement | null) => {
    confirmationPanel.current = element
    element?.focus()
  }, [])
  const shop = useRef<HTMLElement>(null)
  const itemsTab = useRef<HTMLButtonElement>(null)
  const purchase = useMutation({
    mutationKey: shopKeys.purchase(userId),
    mutationFn: (item: ShopItem) => api.purchase(item.id, item.price),
    onSuccess: (result, item) => {
      client.setQueryData<Wallet>(
        shopKeys.wallet(userId),
        (previous) => previous && { ...previous, balance: result.balance },
      )
      client.setQueryData<ShopItem[]>(shopKeys.items(userId), (previous) =>
        previous?.map((row) => (row.id === result.itemId ? { ...row, owned: true } : row)),
      )
      setPurchasedName(item.name)
      setSelected(undefined)
    },
    onSettled: async () => {
      await client.invalidateQueries({ queryKey: shopKeys.all(userId) })
      submitting.current = false
    },
  })
  const changeTab = (next: typeof tab) => {
    setTab(next)
    setPurchasedName('')
    setSelected(undefined)
    setDrawConfirming(false)
    purchase.reset()
  }
  const currentItem = items.data?.find((item) => item.id === selected?.id)
  const priceChanged = currentItem !== undefined && currentItem.price !== selected?.price
  const confirmedOwned = items.isSuccess && currentItem?.owned
  const shortage =
    currentItem && !currentItem.owned && wallet.isSuccess && items.isSuccess
      ? Math.max(0, currentItem.price - wallet.data.balance)
      : 0
  const canPurchase =
    currentItem !== undefined &&
    !currentItem.owned &&
    !priceChanged &&
    wallet.isSuccess &&
    items.isSuccess &&
    wallet.data.balance >= currentItem.price

  const confirmation = selected && (
    <section className={styles.notice} aria-label="구매 확인" tabIndex={-1} ref={focusConfirmation}>
      <h2>{selected.name} 구매</h2>
      {shortage === 0 && (
        <p>
          {confirmedOwned
            ? '이미 보유한 아이템이에요.'
            : priceChanged
              ? '가격이 바뀌었어요. 구매하기를 다시 눌러 새 가격을 확인해 주세요.'
              : currentItem
                ? `조개 ${number.format(currentItem.price)}개를 사용해요.`
                : '판매 상태를 다시 확인해 주세요.'}
        </p>
      )}
      {shortage > 0 && (
        <div className={styles.actions}>
          <p>조개가 {number.format(shortage)}개 더 필요해요.</p>
          <button type="button" disabled={spending} onClick={() => setCharging(true)}>
            충전하기
          </button>
        </div>
      )}
      {purchase.isError && !confirmedOwned && (
        <p role="alert">
          {getApiError(purchase.error)?.message ??
            '구매 결과를 확인하지 못했어요. 잔액과 보유 상태를 확인해 주세요.'}
        </p>
      )}
      <div className={styles.actions}>
        <button
          type="button"
          disabled={spending}
          onClick={() => {
            setSelected(undefined)
            const target =
              shop.current?.querySelector<HTMLButtonElement>(
                `[data-purchase-item="${selected.id}"]`,
              ) ?? itemsTab.current
            target?.focus()
          }}
        >
          {confirmedOwned ? '닫기' : '취소'}
        </button>
        {!confirmedOwned && (
          <button
            type="button"
            className={styles.primary}
            disabled={!canPurchase || spending}
            onClick={() => {
              if (!canPurchase || submitting.current) return
              confirmationPanel.current?.focus()
              submitting.current = true
              purchase.mutate(currentItem)
            }}
          >
            {spending ? <HaruLoader size="inline" tone="onColor" label="구매 중" /> : '구매 확정'}
          </button>
        )}
      </div>
    </section>
  )

  return (
    <section
      ref={shop}
      className={styles.shop}
      aria-label="상점"
      onKeyDown={(event) => {
        if (!charging || event.key !== 'Escape') return
        event.preventDefault()
        setCharging(false)
      }}
    >
      <WindowHeader
        title={charging ? '조개 충전' : '상점'}
        leading={
          charging && (
            <button
              type="button"
              className={styles.backButton}
              aria-label="상점으로 돌아가기"
              title="상점으로 돌아가기"
              disabled={spending}
              onClick={() => setCharging(false)}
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
            </button>
          )
        }
        onClose={onClose}
        closeDisabled={spending}
      >
        {charging ? (
          <p className={styles.balanceAmount}>
            보유 조개
            <strong>{wallet.data ? `${number.format(wallet.data.balance)}개` : '—'}</strong>
          </p>
        ) : (
          <button
            ref={balanceCard}
            type="button"
            className={styles.balanceCard}
            disabled={spending}
            onClick={() => {
              restoreBalanceFocus.current = true
              setCharging(true)
            }}
          >
            <span className={styles.balanceAmount}>
              보유 조개
              <strong>{wallet.data ? `${number.format(wallet.data.balance)}개` : '—'}</strong>
            </span>
            <span className={styles.chargeAction}>+ 충전</span>
          </button>
        )}
      </WindowHeader>
      <div className={styles.content}>
        {!charging && tab !== 'history' && wallet.isError && (
          <p role="alert">
            조개 잔액을 불러오지 못했어요.{' '}
            <button type="button" onClick={() => void wallet.refetch()}>
              다시 시도
            </button>
          </p>
        )}
        {charging ? (
          <ChargePackages userId={userId} loadPackages={api.packages} />
        ) : (
          <>
            <nav className={`${windowStyles.tabs} ${styles.tabs}`} aria-label="상점 메뉴">
              <button
                ref={itemsTab}
                type="button"
                aria-pressed={tab === 'items'}
                disabled={spending}
                onClick={() => changeTab('items')}
              >
                아이템
              </button>
              <button
                type="button"
                aria-pressed={tab === 'CHARACTER'}
                disabled={spending}
                onClick={() => changeTab('CHARACTER')}
              >
                캐릭터
              </button>
              <button
                type="button"
                aria-pressed={tab === 'PET'}
                disabled={spending}
                onClick={() => changeTab('PET')}
              >
                펫
              </button>
              <button
                type="button"
                aria-pressed={tab === 'owned'}
                disabled={spending}
                onClick={() => changeTab('owned')}
              >
                보유 아이템
              </button>
              <button
                type="button"
                aria-pressed={tab === 'history'}
                disabled={spending}
                onClick={() => changeTab('history')}
              >
                재화 내역
              </button>
              <button
                type="button"
                aria-pressed={tab === 'payments'}
                disabled={spending}
                onClick={() => changeTab('payments')}
              >
                결제 내역
              </button>
            </nav>
            {purchasedName && (
              <p role="status" className={styles.notice} tabIndex={-1} ref={focusOnMount}>
                구매 완료 · {purchasedName}
              </p>
            )}
            {tab === 'items' && (
              <section aria-label="판매 아이템">
                {items.isPending && <HaruLoader label="아이템을 불러오는 중" />}
                {items.isError && (
                  <p role="alert">
                    아이템을 불러오지 못했어요.{' '}
                    <button type="button" onClick={() => void items.refetch()}>
                      다시 시도
                    </button>
                  </p>
                )}
                {items.isSuccess && items.data.length === 0 && <p>판매 중인 아이템이 없어요.</p>}
                <ul className={styles.cards}>
                  {items.data?.map((item) => {
                    const preview =
                      item.type === 'THEME' ? themePreviews.get(item.assetKey) : undefined
                    return (
                      <li key={item.id} className={styles.card}>
                        {preview && (
                          <img
                            className={styles.themeImage}
                            src={preview.image}
                            alt={`${item.name} 테마를 적용한 3D 섬`}
                            width={1280}
                            height={640}
                          />
                        )}
                        <div className={styles.cardBody}>
                          <h2>{item.name}</h2>
                          {preview && <p>{preview.description}</p>}
                          {item.owned ? (
                            <p>보유 중</p>
                          ) : (
                            <button
                              type="button"
                              className={styles.purchaseButton}
                              aria-label={`${item.name} 구매하기 · 조개 ${number.format(item.price)}개`}
                              disabled={spending}
                              data-purchase-item={item.id}
                              onClick={() => {
                                setPurchasedName('')
                                purchase.reset()
                                setSelected(item)
                              }}
                            >
                              <span className={styles.purchasePrice}>
                                조개 {number.format(item.price)}개
                              </span>
                              <span className={styles.purchaseAction}>구매하기</span>
                            </button>
                          )}
                        </div>
                        {selected?.id === item.id && confirmation}
                      </li>
                    )
                  })}
                </ul>
                {!currentItem && confirmation}
              </section>
            )}
            {isDrawType(tab) && (
              <DrawPanel
                key={tab}
                type={tab}
                userId={userId}
                api={api}
                wallet={wallet.data}
                busy={spending}
                avatar={avatar}
                confirming={drawConfirming}
                onConfirmingChange={setDrawConfirming}
                onCharge={() => setCharging(true)}
              />
            )}
            {tab === 'owned' && (
              <section aria-label="보유 아이템">
                {owned.isPending && <HaruLoader label="보유 아이템을 불러오는 중" />}
                {owned.isError && (
                  <p role="alert">
                    보유 아이템을 불러오지 못했어요.{' '}
                    <button type="button" onClick={() => void owned.refetch()}>
                      다시 시도
                    </button>
                  </p>
                )}
                {owned.isSuccess && owned.data.length === 0 && <p>보유한 아이템이 없어요.</p>}
                {owned.isSuccess && (
                  <OwnedItems
                    items={owned.data}
                    islandTheme={islandTheme}
                    disabled={spending}
                    onFailure={() => void owned.refetch()}
                  />
                )}
              </section>
            )}
            {tab === 'payments' && (
              <MemberPaymentHistory userId={userId} loadPayments={api.listPayments} />
            )}
            {tab === 'history' && (
              <section aria-label="재화 내역">
                <p>최근 20개 내역</p>
                {wallet.isPending && <HaruLoader label="재화 내역을 불러오는 중" />}
                {wallet.isError && (
                  <div className={styles.notice}>
                    <p role="alert">재화 내역을 불러오지 못했어요.</p>
                    <button
                      type="button"
                      disabled={wallet.isFetching}
                      onClick={() => void wallet.refetch()}
                    >
                      다시 시도
                    </button>
                  </div>
                )}
                {wallet.isSuccess && wallet.data.recentEntries.length === 0 && (
                  <p>아직 재화 내역이 없어요.</p>
                )}
                <ul className={styles.rows}>
                  {wallet.data?.recentEntries.map((entry) => (
                    <li key={entry.id}>
                      <div>
                        <strong>{reasons[entry.reason] ?? '재화 변경'}</strong>
                        <span>{dateFormat.format(new Date(entry.createdAt))}</span>
                      </div>
                      <strong data-credit={entry.amount > 0}>
                        {entry.amount > 0 && '+'}
                        {number.format(entry.amount)} 조개
                      </strong>
                    </li>
                  ))}
                </ul>
              </section>
            )}
          </>
        )}
      </div>
    </section>
  )
}
