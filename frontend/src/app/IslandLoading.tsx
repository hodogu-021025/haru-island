import styles from './CenteredPage.module.css'
import { HaruLoader } from '@/shared/ui'

/** 첫 화면(3D 섬)을 처음 열 때 3D 코드(약 1MB)를 받는 동안 보여 준다. */
export function IslandLoading() {
  return (
    <main className={styles.page}>
      <HaruLoader size="page" label="섬을 불러오는 중" />
    </main>
  )
}
