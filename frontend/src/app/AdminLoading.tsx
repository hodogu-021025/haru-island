import styles from './CenteredPage.module.css'

/** 관리자 화면을 처음 열 때 관리자 코드를 받는 동안 보여 준다. */
export function AdminLoading() {
  return (
    <main className={styles.page}>
      <p className={styles.text}>관리자 화면을 불러오는 중…</p>
    </main>
  )
}
