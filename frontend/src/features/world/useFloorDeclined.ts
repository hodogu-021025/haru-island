import { useEffect, useRef, useState } from 'react'

/** 거절 안내를 보여 주는 시간 (ms). */
const DECLINED_NOTICE_MS = 5000

/**
 * 내 발언권 요청이 거절됐는지 (거절된 뒤 DECLINED_NOTICE_MS 동안 true).
 *
 * @param requested 내 요청이 기다리는 중인지
 * @param presenting 내가 지금 연설하는 사람인지
 * @returns declined와, 내가 [요청 취소]를 누를 때 부를 함수 (취소해서 사라진 것은 거절로 치지 않는다)
 */
export function useFloorDeclined(requested: boolean, presenting: boolean) {
  const [declined, setDeclined] = useState(false)
  const wasRequested = useRef(false)
  const cancelled = useRef(false)
  // 다시 요청했으면 앞의 거절 안내를 끈다. 가리기만 하면 이 요청이 수락되거나 취소된 뒤 앞의 안내가 다시 보인다.
  if (requested && declined) setDeclined(false)

  useEffect(() => {
    const before = wasRequested.current
    wasRequested.current = requested
    if (requested) {
      cancelled.current = false
      return
    }
    if (!before || presenting || cancelled.current) return
    // 요청이 사라진 것을 알게 된 때 한 번 켜고, 잠시 뒤 끈다. 끄기는 아래 Effect가 한다.
    setDeclined(true)
  }, [requested, presenting])

  useEffect(() => {
    if (!declined) return
    const timer = window.setTimeout(() => setDeclined(false), DECLINED_NOTICE_MS)
    return () => window.clearTimeout(timer)
  }, [declined])

  return {
    declined,
    markCancelled: () => {
      cancelled.current = true
    },
  }
}
