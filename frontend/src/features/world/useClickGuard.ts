import { useCallback, useEffect, useRef } from 'react'

/** 버튼이 바뀐 뒤 누르기를 받지 않는 시간 (ms). 바뀐 것을 보고 누르기에는 짧고, 누르던 손이 멈추기에는 길다. */
const GUARD_MS = 400

/**
 * 버튼의 뜻이나 자리가 방금 바뀌었으면 누르기를 받지 않는다. 다른 사람의 행동으로 버튼이 바뀌는 곳에서, 누르려던 순간에 바뀐 버튼을
 * 잘못 누르지 않게 한다 (예: [요청 취소]를 누르려는데 수락되어 같은 자리가 [연설 마치기]가 됨).
 *
 * @param key 버튼들의 지금 모양을 나타내는 값. 바뀌면 GUARD_MS 동안 막는다
 * @returns 지금 눌러도 되는지 묻는 함수 (누를 때 부른다)
 */
export function useClickGuard(key: string): () => boolean {
  const changedAt = useRef(-Infinity)
  useEffect(() => {
    changedAt.current = performance.now()
  }, [key])
  return useCallback(() => performance.now() - changedAt.current >= GUARD_MS, [])
}
