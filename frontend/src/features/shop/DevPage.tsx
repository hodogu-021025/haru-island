import { useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import { ShopPanel } from './MemberShop'
import { ChargeWidgetPage } from './ChargeWidgetPage'
import { ShopDialog } from './ShopDialog'
import type { IslandThemeControl } from './OwnedItems'
import type { AvatarControl } from './DrawPanel'
import type { DrawItem, OwnedItem, ShopApi, ShopItem, Wallet } from './shopApi'

const modes = ['sample', 'load-error', 'reject', 'lost-response', 'slow-response', 'empty'] as const
type Mode = (typeof modes)[number]

function createPreview(mode: Mode): ShopApi {
  const createdAt = '2026-12-14T00:00:00Z'
  const items: ShopItem[] =
    mode === 'empty'
      ? []
      : [
          { id: 1, name: '노을', type: 'THEME', price: 50, assetKey: 'sunset', owned: false },
          { id: 2, name: '밤바다', type: 'THEME', price: 50, assetKey: 'night', owned: false },
        ]
  const owned: OwnedItem[] = []
  // 둘만 남기면 모두 모은 화면까지 바로 가 볼 수 있다.
  const drawItems: DrawItem[] = [
    { itemId: 101, type: 'CHARACTER', name: '기사', assetKey: 'character-knight', owned: false },
    { itemId: 102, type: 'CHARACTER', name: '로봇', assetKey: 'character-robot', owned: false },
    { itemId: 103, type: 'PET', name: '강아지', assetKey: 'animal-dog', owned: false },
    { itemId: 104, type: 'PET', name: '고양이', assetKey: 'animal-cat', owned: false },
  ]
  const wallet: Wallet = {
    balance: mode === 'empty' ? 0 : 70,
    recentEntries:
      mode === 'empty'
        ? []
        : [{ id: 1, amount: 70, reason: 'ADMIN_GRANT', itemId: null, createdAt }],
  }
  const pendingFailures = new Set(
    mode === 'load-error' ? ['wallet', 'items', 'owned', 'packages', 'payments', 'draws'] : [],
  )
  let rejectOnce = mode === 'reject'
  return {
    async packages() {
      if (pendingFailures.delete('packages')) throw new Error('충전 상품 조회 실패')
      return mode === 'empty'
        ? []
        : [30, 50, 100, 200].map((currencyAmount) => ({
            id: currencyAmount,
            name: `조개 ${currencyAmount}개`,
            currencyAmount,
            price: currencyAmount * 10,
          }))
    },
    async listPayments(signal) {
      await Promise.resolve()
      signal?.throwIfAborted()
      if (pendingFailures.delete('payments')) throw new Error('결제 내역 조회 실패')
      if (mode === 'empty') return []
      return [
        {
          orderId: 'preview-3',
          packageName: '조개 100개',
          amount: 1000,
          currencyAmount: 100,
          status: 'DONE',
          createdAt,
          approvedAt: createdAt,
          canceledAt: null,
        },
        {
          orderId: 'preview-2',
          packageName: '조개 50개',
          amount: 500,
          currencyAmount: 50,
          status: 'CANCELED',
          createdAt: '2026-12-13T00:00:00Z',
          approvedAt: '2026-12-13T00:00:00Z',
          canceledAt: '2026-12-14T00:00:00Z',
        },
        {
          orderId: 'preview-1',
          packageName: '조개 30개',
          amount: 300,
          currencyAmount: 30,
          status: 'FAILED',
          createdAt: '2026-12-12T00:00:00Z',
          approvedAt: null,
          canceledAt: null,
        },
      ]
    },
    async wallet() {
      if (pendingFailures.delete('wallet')) throw new Error('지갑 조회 실패')
      return { ...wallet, recentEntries: [...wallet.recentEntries] }
    },
    async items() {
      if (pendingFailures.delete('items')) throw new Error('판매 목록 조회 실패')
      return items.map((item) => ({ ...item }))
    },
    async owned() {
      if (pendingFailures.delete('owned')) throw new Error('보유 목록 조회 실패')
      return [...owned]
    },
    async purchase(id) {
      if (mode === 'slow-response') await new Promise((resolve) => setTimeout(resolve, 3000))
      if (rejectOnce) {
        rejectOnce = false
        throw Object.assign(new Error('구매 요청 거절'), {
          isAxiosError: true,
          response: {
            status: 409,
            data: {
              code: 'CONFLICT',
              message: '구매 요청을 처리하지 못했어요. 다시 시도해 주세요.',
            },
          },
        })
      }
      const item = items.find((row) => row.id === id)
      if (!item || item.owned || wallet.balance < item.price)
        throw new Error('구매할 수 없는 아이템')
      const purchasedAt = new Date().toISOString()
      wallet.balance -= item.price
      item.owned = true
      owned.unshift({
        itemId: id,
        name: item.name,
        type: item.type,
        assetKey: item.assetKey,
        purchasedAt,
      })
      wallet.recentEntries.unshift({
        id: (wallet.recentEntries[0]?.id ?? 0) + 1,
        amount: -item.price,
        reason: 'PURCHASE',
        itemId: id,
        createdAt: purchasedAt,
      })
      if (mode === 'lost-response') throw new Error('구매 응답 끊김')
      return { itemId: id, balance: wallet.balance }
    },
    async draws() {
      if (pendingFailures.delete('draws')) throw new Error('뽑기 목록 조회 실패')
      return { price: 30, items: drawItems.map((item) => ({ ...item })) }
    },
    async draw(type, price) {
      if (mode === 'slow-response') await new Promise((resolve) => setTimeout(resolve, 3000))
      const remaining = drawItems.filter((item) => item.type === type && !item.owned)
      const item = remaining[Math.floor(Math.random() * remaining.length)]
      if (!item || wallet.balance < price) throw new Error('뽑을 수 없음')
      const createdAt = new Date().toISOString()
      item.owned = true
      wallet.balance -= price
      owned.unshift({ ...item, purchasedAt: createdAt })
      wallet.recentEntries.unshift({
        id: (wallet.recentEntries[0]?.id ?? 0) + 1,
        amount: -price,
        reason: 'DRAW',
        itemId: item.itemId,
        createdAt,
      })
      if (mode === 'lost-response') throw new Error('뽑기 응답 끊김')
      return { ...item, balance: wallet.balance }
    },
  }
}

export function DevPage() {
  const [params] = useSearchParams()
  if (params.get('widget') === '1') return <ChargeWidgetPage preview />
  return <ShopPreview scenario={params.get('preview')} />
}

export function ShopPreview({
  scenario,
  dialog,
  avatar,
}: {
  scenario: string | null
  dialog?: { open: boolean; onClose: () => void }
  avatar?: AvatarControl
}) {
  const mode = modes.find((value) => value === scenario) ?? 'sample'
  return <ShopPreviewSession key={mode} mode={mode} dialog={dialog} avatar={avatar} />
}

function ShopPreviewSession({
  mode,
  dialog,
  avatar,
}: {
  mode: Mode
  dialog?: { open: boolean; onClose: () => void }
  avatar?: AvatarControl
}) {
  const [client] = useState(
    () =>
      new QueryClient({
        defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } },
      }),
  )
  const [api] = useState(() => createPreview(mode))
  // 미리보기의 내 섬. 테마를 적용하면 이 값만 바뀐다 (3D 섬은 바뀌지 않음).
  const [applied, setApplied] = useState<string | null>(null)
  const islandTheme: IslandThemeControl = {
    islandName: '하루의 섬',
    appliedThemeCode: applied,
    apply: async (itemId) => {
      await new Promise((resolve) => setTimeout(resolve, 300))
      const item = itemId === null ? null : (await api.owned()).find((row) => row.itemId === itemId)
      if (itemId !== null && !item) throw new Error('갖지 않은 테마')
      setApplied(item?.assetKey ?? null)
    },
  }

  return (
    <QueryClientProvider client={client}>
      {dialog ? (
        dialog.open && (
          <ShopDialog onClose={dialog.onClose}>
            <ShopPanel
              userId="preview"
              api={api}
              onClose={dialog.onClose}
              islandTheme={islandTheme}
              avatar={avatar}
            />
          </ShopDialog>
        )
      ) : (
        <main>
          <p>상점 미리보기 · 샘플 조개로 구매와 뽑기, 테마 적용을 체험할 수 있어요.</p>
          <ShopPanel userId="preview" api={api} islandTheme={islandTheme} />
        </main>
      )}
    </QueryClientProvider>
  )
}
