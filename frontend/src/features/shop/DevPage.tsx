import { useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import { ShopPanel } from './MemberShop'
import { ShopDialog } from './ShopDialog'
import type { OwnedItem, ShopApi, ShopItem, Wallet } from './shopApi'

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
  const wallet: Wallet = {
    balance: mode === 'empty' ? 0 : 70,
    recentEntries:
      mode === 'empty'
        ? []
        : [{ id: 1, amount: 70, reason: 'ADMIN_GRANT', itemId: null, createdAt }],
  }
  const pendingFailures = new Set(
    mode === 'load-error' ? ['wallet', 'items', 'owned', 'packages'] : [],
  )
  let rejectOnce = mode === 'reject'
  return {
    async packages() {
      if (pendingFailures.delete('packages')) throw new Error('충전 상품 조회 실패')
      return mode === 'empty'
        ? []
        : [{ id: 1, name: '조개 100개', currencyAmount: 100, price: 1000 }]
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
  }
}

export function DevPage() {
  const [params] = useSearchParams()
  return <ShopPreview scenario={params.get('preview')} />
}

export function ShopPreview({
  scenario,
  dialog,
}: {
  scenario: string | null
  dialog?: { open: boolean; onClose: () => void }
}) {
  const mode = modes.find((value) => value === scenario) ?? 'sample'
  return <ShopPreviewSession key={mode} mode={mode} dialog={dialog} />
}

function ShopPreviewSession({
  mode,
  dialog,
}: {
  mode: Mode
  dialog?: { open: boolean; onClose: () => void }
}) {
  const [client] = useState(
    () =>
      new QueryClient({
        defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } },
      }),
  )
  const [api] = useState(() => createPreview(mode))

  return (
    <QueryClientProvider client={client}>
      {dialog ? (
        dialog.open && (
          <ShopDialog onClose={dialog.onClose}>
            <ShopPanel userId="preview" api={api} onClose={dialog.onClose} />
          </ShopDialog>
        )
      ) : (
        <main>
          <p>상점 미리보기 · 샘플 조개로 구매를 체험할 수 있어요.</p>
          <ShopPanel userId="preview" api={api} />
        </main>
      )}
    </QueryClientProvider>
  )
}
