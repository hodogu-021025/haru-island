import { Link } from 'react-router'
import type { AdminStats } from './api'
import { useAdminStats } from './queries'
import styles from './AdminPage.module.css'
import { HaruLoader } from '@/shared/ui'

const COUNT = new Intl.NumberFormat('ko-KR')

type StatCard = {
  label: string
  /** 아직 셀 수 없으면 null ("준비 중") */
  value: (stats: AdminStats) => number | null
  unit: string
  /** 카드 아래 작은 글씨. 값을 셀 수 있을 때 보여 준다. */
  detail?: (stats: AdminStats) => string
  /** 값이 null일 때 어느 기능이 생기면 채워지는지 */
  source: string
  /** 누르면 열 관리자 메뉴(sections.tsx의 key). 자세히 볼 화면이 없으면 비운다. */
  menu?: string
}

/** 대시보드 숫자 (specs/admin.md 1순위). 순서는 명세의 대시보드 항목 순서다. 자세히 볼 메뉴가 있는 카드는 누르면 그 메뉴를 연다. */
const STAT_CARDS: StatCard[] = [
  {
    label: '가입자 수',
    value: (stats) => stats.members,
    unit: '명',
    detail: (stats) => `오늘 가입 ${COUNT.format(stats.todaySignups)}명`,
    source: '회원',
    menu: 'members',
  },
  {
    label: '오늘 접속자',
    value: (stats) => stats.todayVisitors,
    unit: '명',
    source: '실시간 동기화',
  },
  { label: '섬 수', value: (stats) => stats.islands, unit: '개', source: '섬' },
  {
    label: '미처리 신고',
    value: (stats) => stats.openReports,
    unit: '건',
    source: '신고',
    menu: 'reports',
  },
  {
    label: '미처리 문의',
    value: (stats) => stats.openInquiries,
    unit: '건',
    source: '문의',
    // 문의 화면은 처음에 답변 대기(OPEN)만 보여 준다.
    menu: 'inquiries',
  },
  {
    label: '오늘 AI 호출',
    value: (stats) => stats.ai.calls,
    unit: '회',
    detail: (stats) =>
      `한도 사용률 ${stats.ai.usagePercent}% (${COUNT.format(stats.ai.providerRequests)}/${COUNT.format(stats.ai.dailyLimit)})`,
    source: 'AI 섬지기',
    menu: 'ai-usage',
  },
]

export function AdminDashboard() {
  const stats = useAdminStats()

  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>대시보드</h2>
      {stats.isError && (
        <p className={styles.statError} role="alert">
          통계를 불러오지 못했어요.
          <button type="button" className={styles.statRetry} onClick={() => void stats.refetch()}>
            다시 시도
          </button>
        </p>
      )}
      <ul className={styles.statGrid}>
        {STAT_CARDS.map((card) => {
          const value = stats.data ? card.value(stats.data) : null
          const content = (
            <>
              <span className={styles.statLabel}>
                {card.label}
                {/* 누를 수 있는 카드 표시. 링크 이름에는 넣지 않는다. */}
                {card.menu && (
                  <span className={styles.statArrow} aria-hidden="true">
                    ›
                  </span>
                )}
              </span>
              {value === null ? (
                <span className={styles.statValue}>
                  {stats.isPending ? <HaruLoader size="inline" label="불러오는 중" /> : '—'}
                </span>
              ) : (
                <span className={styles.statValueReady}>
                  {COUNT.format(value)}
                  <span className={styles.statUnit}>{card.unit}</span>
                </span>
              )}
              <span className={styles.statSource}>
                {value !== null && stats.data && card.detail
                  ? card.detail(stats.data)
                  : value === null && stats.data
                    ? `준비 중 · ${card.source}`
                    : card.source}
              </span>
            </>
          )
          return (
            <li key={card.label} className={styles.statItem}>
              {card.menu ? (
                <Link to={`?menu=${card.menu}`} className={styles.statCardLink}>
                  {content}
                </Link>
              ) : (
                <div className={styles.statCard}>{content}</div>
              )}
            </li>
          )
        })}
      </ul>
    </section>
  )
}
