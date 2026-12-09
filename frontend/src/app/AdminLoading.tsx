import styles from './CenteredPage.module.css'
import { HaruLoader } from '@/shared/ui'

/** 관리자 화면을 처음 열 때 관리자 코드를 받는 동안 보여 준다. */
export function AdminLoading() {
  return (
    <main className={styles.page}>
      <HaruLoader size="page" label="관리자 화면을 불러오는 중" />
    </main>
  )
}
