import { toDateString } from '@/shared/lib'
import styles from './HomePage.module.css'

/** 뼈대 확인용 첫 화면. 섬 화면이 생기면 바꾼다. */
export function HomePage() {
  return (
    <main className={styles.page}>
      <h1 className={styles.title}>haru-island</h1>
      <p className={styles.text}>
        프론트 뼈대가 준비되었습니다. 오늘은 {toDateString(new Date())}입니다.
      </p>
    </main>
  )
}
