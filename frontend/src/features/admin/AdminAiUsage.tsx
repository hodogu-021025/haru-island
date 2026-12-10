import { useState } from 'react'
import {
  useAiFailures,
  useAiUsage,
  type AiCallKind,
  type AiCallResult,
  type AiFailure,
  type AiUsage,
} from './aiUsageApi'
import page from './AdminPage.module.css'
import styles from './AdminAiUsage.module.css'
import { HaruLoader } from '@/shared/ui'

const COUNT = new Intl.NumberFormat('ko-KR')
const TIME = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'short', timeStyle: 'medium' })

const RESULT_LABELS: Record<AiCallResult, string> = {
  SUCCESS: '성공',
  PARSE_FAILED: '해석 실패',
  RATE_LIMITED: '호출 제한',
  QUOTA_EXCEEDED: '하루 한도',
  PROVIDER_ERROR: '제공자 오류',
  TIMEOUT: '시간 초과',
}

const KIND_LABELS: Record<AiCallKind, string> = {
  DRAFT: '일정 만들기',
  QUERY: '일정 물어보기',
}

const RANGES = [7, 30] as const

/** 'YYYY-MM-DD' → '12/7'. 서버가 한국 날짜로 주므로 Date로 바꾸지 않고 글자만 나눈다. */
function shortDate(value: string): string {
  const [, month, day] = value.split('-')
  return `${Number(month)}/${Number(day)}`
}

/** AI 사용량 메뉴 (specs/admin.md 2순위, specs/ai.md#ai-usage). 말한 내용은 저장하지 않아서 숫자와 실패 원인만 보여 준다. */
export function AdminAiUsage() {
  const [days, setDays] = useState<(typeof RANGES)[number]>(7)
  const usage = useAiUsage(days)

  return (
    <section className={page.section}>
      <h2 className={page.sectionTitle}>AI 사용량</h2>

      <div className={styles.rangeRow} role="group" aria-label="기간">
        {RANGES.map((range) => (
          <button
            key={range}
            type="button"
            className={range === days ? styles.rangeActive : styles.range}
            aria-pressed={range === days}
            onClick={() => setDays(range)}
          >
            최근 {range}일
          </button>
        ))}
      </div>

      {usage.isPending ? (
        <p className={page.hint}>
          <HaruLoader label="불러오는 중" />
        </p>
      ) : usage.isError ? (
        <ErrorRow message="AI 사용량을 불러오지 못했어요." onRetry={() => void usage.refetch()} />
      ) : (
        <UsageSummary usage={usage.data} days={days} />
      )}

      <h3 className={styles.subTitle}>실패 기록</h3>
      <FailureList />
    </section>
  )
}

function ErrorRow({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div className={styles.errorRow} role="alert">
      <p className={styles.errorText}>{message}</p>
      <button type="button" className={styles.button} onClick={onRetry}>
        다시 시도
      </button>
    </div>
  )
}

function UsageSummary({ usage, days }: { usage: AiUsage; days: number }) {
  const totalCalls = usage.days.reduce((sum, day) => sum + day.calls, 0)
  const totalFailures = usage.days.reduce((sum, day) => sum + day.failures, 0)
  const maxCalls = Math.max(1, ...usage.days.map((day) => day.calls))
  const maxResult = Math.max(1, ...usage.results.map((item) => item.count))
  const usagePercent = Math.min(100, usage.todayUsagePercent)

  return (
    <>
      <ul className={styles.tiles}>
        <li className={styles.tile}>
          <span className={styles.tileLabel}>오늘 한도 사용률</span>
          <span className={styles.tileValue}>
            {usage.todayUsagePercent}
            <span className={styles.tileUnit}>%</span>
          </span>
          <span
            className={styles.meter}
            role="meter"
            aria-label="오늘 한도 사용률"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={usagePercent}
          >
            <span className={styles.meterFill} style={{ width: `${usagePercent}%` }} />
          </span>
          <span className={styles.tileDetail}>
            Gemini 요청 {COUNT.format(usage.todayProviderRequests)} / 한도{' '}
            {COUNT.format(usage.dailyLimit)}
          </span>
        </li>
        <li className={styles.tile}>
          <span className={styles.tileLabel}>최근 {days}일 호출</span>
          <span className={styles.tileValue}>
            {COUNT.format(totalCalls)}
            <span className={styles.tileUnit}>회</span>
          </span>
          <span className={styles.tileDetail}>막힌 호출 포함</span>
        </li>
        <li className={styles.tile}>
          <span className={styles.tileLabel}>최근 {days}일 실패</span>
          <span className={styles.tileValue}>
            {COUNT.format(totalFailures)}
            <span className={styles.tileUnit}>회</span>
          </span>
          <span className={styles.tileDetail}>
            {totalCalls > 0
              ? `실패율 ${Math.round((totalFailures / totalCalls) * 1000) / 10}%`
              : '호출 없음'}
          </span>
        </li>
      </ul>

      <figure className={styles.chart}>
        <figcaption className={styles.chartTitle}>날짜별 호출 수</figcaption>
        <div className={styles.bars} data-dense={days > 7 || undefined}>
          {usage.days.map((day) => {
            const tooltip = `${day.date} · 호출 ${day.calls}회 (성공 ${day.successes}, 실패 ${day.failures}) · Gemini 요청 ${day.providerRequests}`
            return (
              <div key={day.date} className={styles.barColumn} title={tooltip}>
                <span className={styles.barValue}>{day.calls > 0 ? day.calls : ''}</span>
                <span className={styles.barTrack}>
                  <span
                    className={styles.bar}
                    style={{ height: `${(day.calls / maxCalls) * 100}%` }}
                  />
                </span>
                <span className={styles.barLabel}>{shortDate(day.date)}</span>
              </div>
            )
          })}
        </div>
        <details className={styles.tableToggle}>
          <summary>표로 보기</summary>
          <div className={page.tableWrap}>
            <table className={page.table}>
              <thead>
                <tr>
                  <th scope="col">날짜</th>
                  <th scope="col">호출</th>
                  <th scope="col">성공</th>
                  <th scope="col">실패</th>
                  <th scope="col">Gemini 요청</th>
                </tr>
              </thead>
              <tbody>
                {usage.days.map((day) => (
                  <tr key={day.date}>
                    <td className={page.nowrap}>{day.date}</td>
                    <td>{day.calls}</td>
                    <td>{day.successes}</td>
                    <td>{day.failures}</td>
                    <td>{day.providerRequests}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </details>
      </figure>

      <figure className={styles.chart}>
        <figcaption className={styles.chartTitle}>결과별 건수 (최근 {days}일)</figcaption>
        <ul className={styles.resultList}>
          {usage.results.map((item) => (
            <li key={item.result} className={styles.resultRow}>
              <span className={styles.resultLabel}>{RESULT_LABELS[item.result]}</span>
              <span className={styles.resultTrack}>
                <span
                  className={styles.resultBar}
                  style={{ width: `${(item.count / maxResult) * 100}%` }}
                />
              </span>
              <span className={styles.resultCount}>{COUNT.format(item.count)}</span>
            </li>
          ))}
        </ul>
      </figure>
    </>
  )
}

function failureCause(failure: AiFailure): string {
  const parts = [
    failure.failureStatus === null ? null : String(failure.failureStatus),
    failure.failureType,
    failure.failureMessage,
  ].filter((part): part is string => Boolean(part))
  return parts.length > 0 ? parts.join(' · ') : '—'
}

function FailureList() {
  const failures = useAiFailures()
  const items = failures.data?.pages.flatMap((p) => p.items) ?? []

  if (failures.isPending)
    return (
      <p className={page.hint}>
        <HaruLoader label="불러오는 중" />
      </p>
    )
  if (failures.isError) {
    return (
      <ErrorRow message="실패 기록을 불러오지 못했어요." onRetry={() => void failures.refetch()} />
    )
  }
  if (items.length === 0) return <p className={page.hint}>실패 기록이 없어요.</p>

  return (
    <>
      <div className={page.tableWrap}>
        <table className={page.table}>
          <thead>
            <tr>
              <th scope="col">시각</th>
              <th scope="col">종류</th>
              <th scope="col">결과</th>
              <th scope="col">원인</th>
              <th scope="col">걸린 시간</th>
              <th scope="col">회원 · 섬</th>
            </tr>
          </thead>
          <tbody>
            {items.map((failure) => (
              <tr key={failure.id}>
                <td className={page.nowrap}>{TIME.format(new Date(failure.createdAt))}</td>
                <td className={page.nowrap}>{KIND_LABELS[failure.kind]}</td>
                <td className={page.nowrap}>{RESULT_LABELS[failure.result]}</td>
                <td className={styles.cause}>{failureCause(failure)}</td>
                <td className={page.nowrap}>{(failure.durationMs / 1000).toFixed(1)}초</td>
                <td className={page.nowrap}>
                  #{failure.userId} · 섬 #{failure.islandId}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {failures.hasNextPage && (
        <button
          type="button"
          className={styles.button}
          onClick={() => void failures.fetchNextPage()}
          disabled={failures.isFetchingNextPage}
        >
          {failures.isFetchingNextPage ? (
            <HaruLoader size="inline" label="불러오는 중" />
          ) : (
            '더 보기'
          )}
        </button>
      )}
    </>
  )
}
