import { useEffect, useRef } from 'react'

/** 좁은 화면에서 목록 아래에 뜬 확인 바까지 내려 준다. */
export function useLeaveConfirmScroll(request: object | undefined) {
  const ref = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (!request || !window.matchMedia('(max-width: 960px)').matches) return
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    ref.current?.scrollIntoView({
      block: 'nearest',
      behavior: reduceMotion ? 'instant' : 'smooth',
    })
  }, [request])
  return ref
}
