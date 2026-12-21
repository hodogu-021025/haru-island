import { useEffect, useState } from 'react'

/**
 * 사라지는 값을 잠깐 더 붙들어, 사라지는 움직임을 틀 시간을 준다. 말풍선처럼 값이 null이 되면 바로 떼어 내던 것에 쓴다.
 *
 * - value가 있으면 그대로 돌려준다 (leaving false).
 * - value가 null이 되면 ms 동안 마지막 값을 leaving true로 돌려주고, 그 뒤 null을 돌려준다. 그 사이 사라지는 움직임을 튼다.
 * - 그 사이 다시 값이 오면 바로 그 값으로 돌아간다 (leaving false).
 *
 * @param value 지금 보일 값. 없으면 null
 * @param ms 사라지는 움직임의 길이. CSS 애니메이션 길이와 같게 둔다
 */
export function useFadeOut<T>(value: T | null, ms: number): { shown: T | null; leaving: boolean } {
  const [last, setLast] = useState(value)
  // 새 값이 오면 기억해 둔다 (그리는 중에 앞 값과 비교해 바꾸는 React 방식. Effect로 하면 한 번 더 그린다).
  if (value !== null && value !== last) setLast(value)

  useEffect(() => {
    if (value !== null) return
    const timer = window.setTimeout(() => setLast(null), ms)
    return () => window.clearTimeout(timer)
  }, [value, ms])

  return value !== null ? { shown: value, leaving: false } : { shown: last, leaving: last !== null }
}
