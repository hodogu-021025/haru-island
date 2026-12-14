import { getHttpStatus } from '@/shared/api'
import type { WalletAdjustment } from './paymentApi'

const pending = new Map<string, string>()

export function isWalletAdjustmentUncertain(error: unknown) {
  const status = getHttpStatus(error)
  return status === undefined || status === 408 || status >= 500
}

/** 같은 탭에서 결과가 불명확한 요청의 번호를 보관한다. 사유 원문은 저장하지 않는다. */
export async function reserveWalletAdjustment(
  adminId: number | undefined,
  userId: number,
  { kind, amount, reason }: WalletAdjustment,
) {
  const bytes = new TextEncoder().encode(JSON.stringify([adminId, userId, kind, amount, reason]))
  const digest = await crypto.subtle.digest('SHA-256', bytes)
  const fingerprint = Array.from(new Uint8Array(digest), (byte) =>
    byte.toString(16).padStart(2, '0'),
  ).join('')
  const key = `wallet-adjustment:${fingerprint}`
  let requestId = pending.get(key)
  try {
    requestId ??= sessionStorage.getItem(key) ?? undefined
  } catch {
    // 브라우저 저장소를 쓸 수 없는 경우에는 열린 페이지의 기록으로 이어서 처리한다.
  }
  requestId ??= crypto.randomUUID()
  pending.set(key, requestId)
  try {
    sessionStorage.setItem(key, requestId)
  } catch {
    // 메모리에 둔 번호는 계속 쓸 수 있다.
  }

  return {
    requestId,
    forget() {
      if (pending.get(key) !== requestId) return
      pending.delete(key)
      try {
        sessionStorage.removeItem(key)
      } catch {
        // 브라우저 저장소가 막혀 있으면 메모리 기록만 지운다.
      }
    },
  }
}
