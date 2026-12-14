import { Link } from 'react-router'
import { devPages } from './devRoutes'
import styles from './CenteredPage.module.css'

/** 개발용 화면 목록 (/dev). */
export function DevIndexPage() {
  return (
    <main className={styles.page}>
      <h1 className={styles.title}>개발 화면</h1>
      <ul>
        {devPages.map((page) => (
          <li key={page.path}>
            <Link to={`/dev/${page.path}`}>{page.label}</Link>
          </li>
        ))}
      </ul>
    </main>
  )
}
