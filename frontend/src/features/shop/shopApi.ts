import { apiClient } from '@/shared/api'

export type ShopItem = {
  id: number
  name: string
  type: 'THEME' | 'AVATAR' | 'ISLAND'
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
    return (await apiClient.post<{ currencyAmount: number }>('/payments/confirm', input)).data
  },
  async payments() {
    return (
      await apiClient.get<{
        items: { orderId: string; status: string; amount: number; currencyAmount: number }[]
      }>('/payments/me')
    ).data.items
  },
  async packages() {
    return (await apiClient.get<{ items: ChargePackage[] }>('/shop/packages')).data.items
  },
  async listPayments(signal: AbortSignal) {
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
}

export type ShopApi = Pick<typeof shopApi, 'packages' | 'wallet' | 'items' | 'owned' | 'purchase'>
