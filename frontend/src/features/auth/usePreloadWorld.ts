import { useEffect } from 'react'

/**
 * 로그인·가입 화면에 있는 동안 섬 화면 코드(3D, 약 1MB)를 미리 받아 둔다. 로그인하자마자 섬이 바로 뜨게 한다.
 *
 * 화면을 다 그린 뒤 브라우저가 한가할 때 받는다. 데이터 절약 모드면 받지 않는다 (섬으로 갈 때 받는다). 실패해도 섬으로 갈 때 다시 받으니
 * 무시한다.
 */
export function usePreloadWorld(): void {
  useEffect(() => {
    const connection = (navigator as Navigator & { connection?: { saveData?: boolean } }).connection
    if (connection?.saveData) return
    const preload = () => {
      import('@/features/world').catch(() => {})
    }
    if (typeof requestIdleCallback === 'function') {
      const id = requestIdleCallback(preload, { timeout: 3000 })
      return () => cancelIdleCallback(id)
    }
    const id = setTimeout(preload, 1000)
    return () => clearTimeout(id)
  }, [])
}
