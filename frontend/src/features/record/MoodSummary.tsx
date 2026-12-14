import type { DailyRecord } from './api'
import { MOODS } from './moods'
import styles from './MoodSummary.module.css'

export type MoodSummaryProps = {
  /** 달력이 받아 온 기록. 앞뒤 달의 날짜가 섞여 있어도 된다 (month 밖은 세지 않는다). */
  records: readonly DailyRecord[]
  /** 센 달: 'YYYY-MM-DD', to는 다음 달 1일 (포함하지 않음) */
  month: { from: string; to: string }
}

/**
 * 한 달 동안 남긴 기분을 한 줄로 모아 보여 준다: "12월 기분 · 😆 2 🙂 5 😐 1 · 8일 기록".
 * 기분은 고르는 순서(MOODS)대로, 남긴 날이 있는 것만. 그 달에 기록이 없으면 아무것도 그리지 않는다.
 */
export function MoodSummary({ records, month }: MoodSummaryProps) {
  const inMonth = records.filter((record) => record.date >= month.from && record.date < month.to)
  if (inMonth.length === 0) return null

  const counts = MOODS.map((item) => ({
    ...item,
    count: inMonth.filter((record) => record.mood === item.mood).length,
  })).filter((item) => item.count > 0)
  const monthNumber = Number(month.from.slice(5, 7))
  const spoken = counts.map((item) => `${item.label} ${item.count}일`).join(', ')

  return (
    <p className={styles.summary}>
      <span className={styles.title}>{monthNumber}월 기분</span>
      {/* 문단의 aria-label은 화면 읽기 프로그램이 무시할 수 있어, 읽을 글은 숨긴 글자로 둔다. 이모지·숫자는 읽지 않는다. */}
      <span className={styles.srOnly}>
        : {spoken}. {inMonth.length}일 기록
      </span>
      {counts.map((item) => (
        <span key={item.mood} className={styles.mood} title={item.label} aria-hidden="true">
          {item.emoji}
          <span className={styles.count}>{item.count}</span>
        </span>
      ))}
      <span className={styles.total} aria-hidden="true">
        {inMonth.length}일 기록
      </span>
    </p>
  )
}
