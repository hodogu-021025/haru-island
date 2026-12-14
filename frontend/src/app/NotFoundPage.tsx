import { Link } from 'react-router'
import styles from './CenteredPage.module.css'

export function NotFoundPage() {
  return (
    <main className={styles.page}>
      <h1 className={styles.title}>페이지를 찾을 수 없습니다</h1>
      <Link to="/">처음으로</Link>
    </main>
  )
}
