import styles from './DevPage.module.css'
import { IslandScene } from './IslandScene'

/**
 * 개발용 화면 (http://localhost:5173/dev/world). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 */
export function DevPage() {
  return (
    <main className={styles.page}>
      <IslandScene />
      <p className={styles.hint}>WASD 또는 방향키로 이동</p>
    </main>
  )
}
