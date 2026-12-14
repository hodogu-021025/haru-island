import { useId, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { toDateString } from '@/shared/lib'
import { HaruLoader } from '@/shared/ui'
import { ACTION_LABELS, TARGET_LABELS } from './actionLabels'
import type { AdminAction, AdminActionFilter, AdminActionType } from './api'
import { useAdminActions } from './queries'
import styles from './AdminPage.module.css'

const TIME = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'short', timeStyle: 'short' })

/**
 * 'YYYY-MM-DD'의 다음 날. 화면의 "끝 날짜"는 포함이고, API의 to는 포함하지 않아서 하루를 더한다.
 * 현지 날짜로 읽어 하루 더한 뒤 toDateString으로 만든다 (toISOString은 UTC 날짜라 쓰지 않음).
 */
function nextDay(value: string): string {
  const [year = 1970, month = 1, day = 1] = value.split('-').map(Number)
  return toDateString(new Date(year, month - 1, day + 1))
}

function targetText(action: AdminAction): string {
  const label = TARGET_LABELS[action.targetType]
  if (action.targetId === null) return label
  return action.targetName
    ? `${label} ${action.targetName} (#${action.targetId})`
    : `${label} #${action.targetId}`
}

/** 회원 메뉴의 그 회원 상세 주소 (AdminMembers의 ?member=). */
function memberPath(userId: number): string {
  return `?menu=members&member=${userId}`
}

/**
 * 대상 칸. 대상이 회원이고 회원 정보가 남아 있으면(이름이 있으면) 누르면 그 회원 상세로 간다.
 * 회원 상세 안의 받은 조치 목록(linkTarget=false)은 대상이 늘 그 회원이라 링크를 걸지 않는다.
 */
function TargetCell({ action, linkTarget }: { action: AdminAction; linkTarget: boolean }) {
  const text = targetText(action)
  if (
    !linkTarget ||
    action.targetType !== 'USER' ||
    action.targetId === null ||
    !action.targetName
  ) {
    return <>{text}</>
  }
  return (
    <Link to={memberPath(action.targetId)} className={styles.linkButton}>
      {text}
    </Link>
  )
}

/** 조치 이력 메뉴 (specs/admin.md 1순위). 관리자·종류·기간으로 거르고, 수정·삭제는 없다. */
export function AdminActions() {
  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>조치 이력</h2>
      <ActionHistory />
    </section>
  )
}

type ActionHistoryProps = {
  /** 회원 상세처럼 대상 회원이 정해진 곳에서 쓴다. 그 회원이 받은 조치만 보여 준다. */
  targetUserId?: number
}

/** 거르기 칸과 조치 목록. 회원 상세에서도 targetUserId를 넘겨 다시 쓴다. 관리자·대상 회원 이름을 누르면 그 회원 상세로 간다. */
export function ActionHistory({ targetUserId }: ActionHistoryProps) {
  const typeId = useId()
  const fromId = useId()
  const toId = useId()
  const adminIdId = useId()
  const [draft, setDraft] = useState({ type: '', from: '', to: '', adminId: '' })
  const [filter, setFilter] = useState<AdminActionFilter>({ targetUserId })
  const actions = useAdminActions(filter)

  const apply = (event: FormEvent) => {
    event.preventDefault()
    const adminId = Number(draft.adminId)
    const next: AdminActionFilter = {
      targetUserId,
      type: (draft.type || undefined) as AdminActionType | undefined,
      from: draft.from || undefined,
      to: draft.to ? nextDay(draft.to) : undefined,
      adminId: draft.adminId && Number.isInteger(adminId) && adminId > 0 ? adminId : undefined,
    }
    // 같은 조건으로 다시 누르면 쿼리 키가 같아 새로 불러오지 않으므로 직접 다시 불러온다.
    if (JSON.stringify(next) === JSON.stringify(filter)) {
      void actions.refetch()
      return
    }
    setFilter(next)
  }

  const items = actions.data?.pages.flatMap((page) => page.items) ?? []

  return (
    <>
      <form className={styles.filters} onSubmit={apply}>
        <label htmlFor={typeId} className={styles.field}>
          종류
          <select
            id={typeId}
            value={draft.type}
            onChange={(event) => setDraft({ ...draft, type: event.target.value })}
          >
            <option value="">전체</option>
            {Object.entries(ACTION_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <label htmlFor={fromId} className={styles.field}>
          시작 날짜
          <input
            id={fromId}
            type="date"
            value={draft.from}
            onChange={(event) => setDraft({ ...draft, from: event.target.value })}
          />
        </label>
        <label htmlFor={toId} className={styles.field}>
          끝 날짜
          <input
            id={toId}
            type="date"
            value={draft.to}
            min={draft.from || undefined}
            onChange={(event) => setDraft({ ...draft, to: event.target.value })}
          />
        </label>
        <label htmlFor={adminIdId} className={styles.field}>
          관리자 번호
          <input
            id={adminIdId}
            type="number"
            min={1}
            inputMode="numeric"
            value={draft.adminId}
            onChange={(event) => setDraft({ ...draft, adminId: event.target.value })}
            className={styles.narrowInput}
          />
        </label>
        <button type="submit" className={styles.button}>
          거르기
        </button>
      </form>

      {actions.isPending ? (
        <p className={styles.hint}>
          <HaruLoader label="불러오는 중" />
        </p>
      ) : actions.isError ? (
        <div className={styles.errorRow} role="alert">
          <p className={styles.errorText}>조치 이력을 불러오지 못했어요.</p>
          <button type="button" className={styles.button} onClick={() => void actions.refetch()}>
            다시 시도
          </button>
        </div>
      ) : items.length === 0 ? (
        <p className={styles.hint}>조건에 맞는 조치가 없어요.</p>
      ) : (
        <div className={styles.tableWrap}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">시각</th>
                <th scope="col">관리자</th>
                <th scope="col">종류</th>
                <th scope="col">대상</th>
                <th scope="col">사유</th>
              </tr>
            </thead>
            <tbody>
              {items.map((action) => (
                <tr key={action.id}>
                  <td className={styles.nowrap}>{TIME.format(new Date(action.createdAt))}</td>
                  <td className={styles.nowrap}>
                    {action.adminName ? (
                      <Link to={memberPath(action.adminId)} className={styles.linkButton}>
                        {action.adminName} (#{action.adminId})
                      </Link>
                    ) : (
                      <>알 수 없음 (#{action.adminId})</>
                    )}
                  </td>
                  <td className={styles.nowrap}>{ACTION_LABELS[action.actionType]}</td>
                  <td>
                    <TargetCell action={action} linkTarget={targetUserId === undefined} />
                  </td>
                  <td className={styles.reason}>{action.reason ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {actions.hasNextPage && (
        <button
          type="button"
          className={styles.button}
          onClick={() => void actions.fetchNextPage()}
          disabled={actions.isFetchingNextPage}
        >
          {actions.isFetchingNextPage ? (
            <HaruLoader size="inline" label="불러오는 중" />
          ) : (
            '더 보기'
          )}
        </button>
      )}
    </>
  )
}
