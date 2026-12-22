import { apiClient } from '@/shared/api'

/** 뽑아서만 얻는 것. 한 번에 한 종류에서만 뽑는다. */
export type DrawType = 'CHARACTER' | 'PET'

export function isDrawType(type: string): type is DrawType {
  return type === 'CHARACTER' || type === 'PET'
}

/** 뽑기에서 나오는 캐릭터·펫. assetKey는 3D 모델 이름 (예: character-robot). */
export type DrawItem = {
  itemId: number
  type: DrawType
  name: string
  assetKey: string
  owned: boolean
}

/** 한 번 뽑는 값과 나오는 것 전부 */
export type DrawList = { price: number; items: DrawItem[] }

export type DrawResult = Omit<DrawItem, 'owned'> & { balance: number }

export type ShopItem = {
  id: number
  name: string
  type: 'THEME' | 'AVATAR' | 'ISLAND' | DrawType
  price: number
  assetKey: string
  owned: boolean
}

export type OwnedItem = Pick<ShopItem, 'name' | 'type' | 'assetKey'> & {
  itemId: number
  purchasedAt: string
}

export type LedgerEntry = {
  id: number
  amount: number
  reason: string
  itemId: number | null
  createdAt: string
}

export type ChargePackage = { id: number; name: string; currencyAmount: number; price: number }

export type Wallet = { balance: number; recentEntries: LedgerEntry[] }

export type MemberPayment = {
  orderId: string
  packageName: string
  amount: number
  currencyAmount: number
  status: string
  approvedAt: string | null
  canceledAt: string | null
  createdAt: string
}

/** 결제 승인 응답을 기다리는 시간. 서버가 토스를 기다리는 30초보다 길게 둔다. 서버가 승인 결과를 몰라 조회까지 하면 더 걸릴 수 있는데, 그때는 화면이 [다시 확인]을 안내한다. */
const CONFIRM_TIMEOUT_MS = 40_000

export const shopApi = {
  async createOrder(packageId: number, signal: AbortSignal) {
    return (
      await apiClient.post<{
        orderId: string
        orderName: string
        amount: number
        currencyAmount: number
      }>('/payments/orders', { packageId }, { signal })
    ).data
  },
  async confirmCharge(input: { paymentKey: string; orderId: string; amount: number }) {
    // 서버는 토스의 답을 30초까지 기다린다 (application.yml app.toss.read-timeout). 기본 10초로 끊으면 서버는 승인을 처리하는
    // 중인데 화면에는 실패로 보인다.
    return (
      await apiClient.post<{ currencyAmount: number }>('/payments/confirm', input, {
        timeout: CONFIRM_TIMEOUT_MS,
      })
    ).data
  },
  async packages() {
    return (await apiClient.get<{ items: ChargePackage[] }>('/shop/packages')).data.items
  },
  async listPayments(signal?: AbortSignal) {
    return (await apiClient.get<{ items: MemberPayment[] }>('/payments/me', { signal })).data.items
  },
  async wallet() {
    return (await apiClient.get<Wallet>('/me/wallet')).data
  },
  async items() {
    return (await apiClient.get<{ items: ShopItem[] }>('/shop/items')).data.items
  },
  async owned() {
    return (await apiClient.get<{ items: OwnedItem[] }>('/me/items')).data.items
  },
  async purchase(id: number, expectedPrice: number) {
    return (
      await apiClient.post<{ itemId: number; balance: number }>(
        `/shop/items/${id}/purchase`,
        null,
        { params: { expectedPrice } },
      )
    ).data
  },
  async draws() {
    return (await apiClient.get<DrawList>('/shop/draws')).data
  },
  async draw(type: DrawType, expectedPrice: number) {
    return (await apiClient.post<DrawResult>('/shop/draws', { type, expectedPrice })).data
  },
}

export type ShopApi = Pick<
  typeof shopApi,
  'packages' | 'wallet' | 'items' | 'owned' | 'purchase' | 'listPayments' | 'draws' | 'draw'
>
