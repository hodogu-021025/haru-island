import { apiClient } from '@/shared/api'
import { fetchAdminMember, fetchAdminMembers } from './api'
import { isWalletAdjustmentUncertain, reserveWalletAdjustment } from './walletAdjustmentRequest'

export const PAYMENT_STATUS_LABELS = {
  READY: '승인 대기',
  DONE: '결제 완료',
  FAILED: '결제 실패',
  REFUNDING: '환불 확인 필요',
  CANCEL_REQUIRED: '수동 취소 필요',
  CANCELED: '환불 완료',
} as const

export type PaymentStatus = keyof typeof PAYMENT_STATUS_LABELS

export type AdminPayment = {
  id: number
  orderId: string
  userId: number
  nickname: string | null
  packageName: string
  amount: number
  currencyAmount: number
  status: PaymentStatus
  createdAt: string
  approvedAt: string | null
  canceledAt: string | null
}

type PaymentFilter = { userId?: number; status?: PaymentStatus }
type PaymentPage = { items: AdminPayment[]; hasMore: boolean }

export const LEDGER_LABELS = {
  CHARGE: '충전',
  PURCHASE: '구매',
  DRAW: '캐릭터·펫 뽑기',
  REFUND: '환불 회수',
  REFUND_ROLLBACK: '환불 회수 되돌림',
  ADMIN_GRANT: '관리자 지급',
  ADMIN_REVOKE: '관리자 회수',
} as const

export type LedgerEntry = {
  id: number
  amount: number
  reason: keyof typeof LEDGER_LABELS
  paymentId: number | null
  itemId: number | null
  adminActionId: number | null
  createdAt: string
}

export type AdminWallet = {
  userId: number
  balance: number
  entries: LedgerEntry[]
  hasMore: boolean
}

type RefundResult = { paymentId: number; status: 'CANCELED' | 'REFUNDING' }
export type WalletAdjustment = { kind: 'grant' | 'revoke'; amount: number; reason: string }

export const paymentApi = {
  members: fetchAdminMembers,
  member: fetchAdminMember,
  async payments(filter: PaymentFilter, before?: number): Promise<PaymentPage> {
    const { data } = await apiClient.get<PaymentPage>('/admin/payments', {
      params: { ...filter, before },
    })
    return data
  },
  async wallet(userId: number, before?: number): Promise<AdminWallet> {
    const { data } = await apiClient.get<AdminWallet>(`/admin/members/${userId}/wallet`, {
      params: { before },
    })
    return data
  },
  async refund(id: number, reason: string): Promise<RefundResult> {
    const { data } = await apiClient.post<RefundResult>(`/admin/payments/${id}/refund`, { reason })
    return data
  },
  async adjust(
    userId: number,
    input: WalletAdjustment,
    adminId?: number,
  ): Promise<{ userId: number; balance: number; replayed?: boolean }> {
    const { kind, amount, reason } = input
    const request = await reserveWalletAdjustment(adminId, userId, input)
    try {
      const { data } = await apiClient.post<{
        userId: number
        balance: number
        replayed?: boolean
      }>(`/admin/members/${userId}/wallet/${kind}`, {
        amount,
        reason,
        requestId: request.requestId,
      })
      request.forget()
      return data
    } catch (error) {
      if (!isWalletAdjustmentUncertain(error)) request.forget()
      throw error
    }
  },
}

export type PaymentApi = typeof paymentApi
