import styles from './AdminPage.module.css'

/** 대시보드 숫자 (specs/admin.md 1순위). 값은 GET /api/admin/stats가 생기면 채운다. */
const STAT_CARDS = [
  { label: '가입자 수', source: '회원' },
  { label: '오늘 접속자', source: '실시간 동기화' },
  { label: '섬 수', source: '섬' },
  { label: '미처리 신고', source: '신고' },
  { label: '미처리 문의', source: '문의' },
  { label: '오늘 AI 호출', source: 'AI 섬지기' },
] as const

export function AdminDashboard() {
  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>대시보드</h2>
      <ul className={styles.statGrid}>
        {STAT_CARDS.map((card) => (
          <li key={card.label} className={styles.statCard}>
            <span className={styles.statLabel}>{card.label}</span>
            <span className={styles.statValue} aria-label="아직 값 없음">
              —
            </span>
            <span className={styles.statSource}>{card.source}</span>
          </li>
        ))}
      </ul>
      <p className={styles.hint}>
        숫자는 대시보드 통계 API(GET /api/admin/stats)를 만들면 채워집니다.
      </p>
    </section>
  )
}
