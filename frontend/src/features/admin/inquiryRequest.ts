import type { InquiryInput } from './memberInquiryApi'

const pending = new Map<string, string>()

/** 응답이 불확실한 등록은 같은 탭의 새로고침 뒤에도 이어받는다. */
export async function reserveInquiryRequest(userId: number | 'preview', input: InquiryInput) {
  const bytes = new TextEncoder().encode(
    JSON.stringify([userId, input.category, input.title, input.content]),
  )
  const digest = await crypto.subtle.digest('SHA-256', bytes)
  const fingerprint = Array.from(new Uint8Array(digest), (byte) =>
    byte.toString(16).padStart(2, '0'),
  ).join('')
  const key = `inquiry-request:${fingerprint}`
  let id = pending.get(key)
  try {
    id ??= sessionStorage.getItem(key) ?? undefined
  } catch {
    // 저장소를 쓸 수 없으면 페이지가 열린 동안만 같은 번호를 유지한다.
  }
  id ??= crypto.randomUUID()
  pending.set(key, id)
  try {
    sessionStorage.setItem(key, id)
  } catch {
    // 메모리의 번호로 재시도할 수 있다.
  }
  return {
    id,
    forget() {
      if (pending.get(key) !== id) return
      pending.delete(key)
      try {
        if (sessionStorage.getItem(key) === id) sessionStorage.removeItem(key)
      } catch {
        // 저장소를 사용할 수 없다.
      }
    },
  }
}
