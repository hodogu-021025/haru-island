import type { CSSProperties } from 'react'
import type { Schedule } from './api'
import { addDays, formatDate } from './scheduleForm'
import styles from './UpcomingSchedules.module.css'
import { toDateString } from '@/shared/lib'
import { HaruLoader } from '@/shared/ui'

/** 오늘부터 며칠 앞까지 보여 줄지 */
export const UPCOMING_DAYS = 14

export type UpcomingSchedulesProps = {
  /**
   * 오늘부터 UPCOMING_DAYS일을 덮는 일정 (CalendarModal이 앞뒤로 하루씩 넓혀 불러 둔 것). 2주 밖은 여기서 거른다.
   * undefined면 받는 중
   */
  schedules: readonly Schedule[] | undefined
  loadFailed: boolean
  /** 오늘 'YYYY-MM-DD' (브라우저 시간대, 달력과 같은 기준) */
  today: string
  onOpen: (schedule: Schedule) => void
}

const timeFormat = new Intl.DateTimeFormat('ko-KR', { hour: 'numeric', minute: '2-digit' })

/** 같은 날 안의 순서: 종일(이어지는 것 포함) → 진행 중인 시간 일정 → 시간 일정 */
const Rank = { AllDay: 0, OngoingTime: 1, Time: 2 } as const
type Rank = (typeof Rank)[keyof typeof Rank]

type Item = {
  schedule: Schedule
  day: string
  time: string
  rank: Rank
  /** 같은 순위 안의 순서. 시간 일정은 시작 시각, 나머지는 0 (서버가 준 순서를 그대로 둔다) */
  order: number
  ongoing: boolean
  /** 목록 전체에서의 순서. 줄이 차례로 떠오르는 늦춤에 쓴다. */
  index: number
}

/**
 * 일정을 날짜별로 묶는다. 이미 끝난 일정과 2주 뒤(오늘 + UPCOMING_DAYS일)부터 시작하는 일정은 빼고, 오늘 전에 시작해 아직 이어지는
 * 일정은 "오늘"에 "진행 중"으로 둔다. 날짜는 모두 브라우저 날짜(달력과 같은 기준)다.
 * 같은 날 안에서는 종일 일정을 먼저, 진행 중인 시간 일정을 그다음, 나머지 시간 일정은 시작 시각 순서로 둔다.
 */
function groupByDay(schedules: readonly Schedule[], today: string, now: Date) {
  const end = addDays(today, UPCOMING_DAYS)
  const items: Item[] = []
  for (const schedule of schedules) {
    const start = schedule.allDay ? null : new Date(schedule.startAt ?? '')
    const startDay = start ? toDateString(start) : (schedule.startDate ?? '')
    const ended = start ? new Date(schedule.endAt ?? '') <= now : (schedule.endDate ?? '') <= today
    if (ended || startDay >= end) continue
    const ongoing = startDay < today
    items.push({
      schedule,
      day: ongoing ? today : startDay,
      time: ongoing ? '진행 중' : start ? timeFormat.format(start) : '종일',
      rank: !start ? Rank.AllDay : ongoing ? Rank.OngoingTime : Rank.Time,
      order: start && !ongoing ? start.getTime() : 0,
      ongoing,
      index: 0,
    })
  }
  // sort는 안정 정렬이라 순위·시각이 같으면 서버가 준 순서(시작 순, 같으면 번호 순)를 지킨다.
  items.sort((a, b) =>
    a.day !== b.day ? (a.day < b.day ? -1 : 1) : a.rank - b.rank || a.order - b.order,
  )
  items.forEach((item, index) => (item.index = index))

  const groups: { day: string; items: Item[] }[] = []
  for (const item of items) {
    const last = groups[groups.length - 1]
    if (last?.day === item.day) last.items.push(item)
    else groups.push({ day: item.day, items: [item] })
  }
  return groups
}

/** 날짜 머리. 오늘·내일은 그 말을 앞세우고 날짜를 흐리게 붙인다 ("오늘 12월 14일 (월)"). */
function DayHeading({ day, today }: { day: string; today: string }) {
  const date = formatDate(day)
  const lead = day === today ? '오늘' : day === addDays(today, 1) ? '내일' : null
  return (
    <h4 className={day === today ? `${styles.day} ${styles.dayToday}` : styles.day}>
      {lead ? (
        <>
          {lead} <span className={styles.dayDate}>{date}</span>
        </>
      ) : (
        date
      )}
    </h4>
  )
}

/**
 * 오늘부터 2주 동안의 일정 목록 (specs/calendar.md "다가오는 일정").
 * 달력 칸이 좁은 휴대폰에서도 앞으로의 일정을 한눈에 보게 한다. 넓은 화면에서는 입력 화면이 없을 때 오른쪽 칸에, 좁으면 달력 아래에 보인다.
 */
export function UpcomingSchedules({
  schedules,
  loadFailed,
  today,
  onOpen,
}: UpcomingSchedulesProps) {
  const groups = schedules ? groupByDay(schedules, today, new Date()) : []

  return (
    <section className={styles.upcoming} aria-labelledby="upcoming-title">
      <h3 id="upcoming-title" className={styles.title}>
        다가오는 일정 <span className={styles.range}>앞으로 2주</span>
      </h3>
      {loadFailed ? (
        <p className={styles.empty}>일정을 불러오지 못했어요.</p>
      ) : !schedules ? (
        <HaruLoader label="다가오는 일정을 불러오는 중" />
      ) : groups.length === 0 ? (
        <p className={styles.empty}>앞으로 2주 동안 잡힌 일정이 없어요.</p>
      ) : (
        <ol className={styles.days}>
          {groups.map((group) => (
            <li key={group.day}>
              <DayHeading day={group.day} today={today} />
              <ul className={styles.items}>
                {group.items.map(({ schedule, time, ongoing, index }) => (
                  <li key={schedule.id}>
                    <button
                      type="button"
                      className={styles.item}
                      data-schedule-id={schedule.id}
                      style={{ '--i': index } as CSSProperties}
                      onClick={() => onOpen(schedule)}
                    >
                      <span className={ongoing ? `${styles.time} ${styles.ongoing}` : styles.time}>
                        {time}
                      </span>
                      <span className={styles.name}>{schedule.title}</span>
                    </button>
                  </li>
                ))}
              </ul>
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}
