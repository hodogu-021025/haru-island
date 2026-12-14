import { Suspense, type ReactNode } from 'react'
import styles from './WorldPage.module.css'
import { HaruLoader } from '@/shared/ui'

/** 창(캘린더, AI 섬지기)을 받는 동안 화면 가운데에 띄우는 안내. 창은 lazyWindow로 만든다. */
export function WindowLoading({ label, children }: { label: string; children: ReactNode }) {
  return (
    <Suspense
      fallback={
        <div className={styles.windowLoading}>
          <HaruLoader label={label} />
        </div>
      }
    >
      {children}
    </Suspense>
  )
}

/** 창을 받지 못했을 때 화면 가운데에 띄우는 안내와 [닫기]. */
export function WindowLoadFailed({ message, onClose }: { message: string; onClose: () => void }) {
  return (
    <div className={styles.windowStatus} role="alert">
      <p className={styles.realtimeText}>{message}</p>
      <button type="button" className={styles.realtimeButton} onClick={onClose}>
        닫기
      </button>
    </div>
  )
}
