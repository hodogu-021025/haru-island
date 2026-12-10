import { useId, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { ActionHistory } from './AdminActions'
import { ROLE_LABELS, STATUS_LABELS } from './actionLabels'
import type { AdminMember, AdminMemberFilter, UserStatus } from './api'
import { MemberSuspension } from './MemberSuspension'
import { useAdminMember, useAdminMembers } from './queries'
import styles from './AdminPage.module.css'

const DATE = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium' })
const TIME = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'short', timeStyle: 'short' })

/** 상태 칸 글자. 정지면 기한까지 붙인다 (기한이 없으면 "기한 없음"). */
function statusText(member: Pick<AdminMember, 'status' | 'suspendedUntil'>): string {
  const label = STATUS_LABELS[member.status]
  if (member.status !== 'SUSPENDED') return label
  return member.suspendedUntil
    ? `${label} (${TIME.format(new Date(member.suspendedUntil))}까지)`
    : `${label} (기한 없음)`
}

function isUserStatus(value: string | null): value is UserStatus {
  return value !== null && value in STATUS_LABELS
}

/**
 * 회원 메뉴 (specs/admin.md 1순위). 검색어·상태·고른 회원을 주소(?q=&status=&member=)에 두어서,
 * 상세에서 [목록으로]나 뒤로 가기를 눌러도 같은 검색 결과로 돌아온다.
 */
export function AdminMembers() {
  const [searchParams, setSearchParams] = useSearchParams()
  const memberId = Number(searchParams.get('member'))
  const selected = Number.isInteger(memberId) && memberId > 0 ? memberId : undefined

  const status = searchParams.get('status')
  const filter: AdminMemberFilter = {
    query: searchParams.get('q') || undefined,
    status: isUserStatus(status) ? status : undefined,
  }

  // menu 같은 다른 값은 그대로 두고 회원 메뉴의 값만 바꾼다.
  const update = (changes: Record<string, string | undefined>) => {
    setSearchParams((prev) => {
      const next = new URLSearchParams(prev)
      for (const [key, value] of Object.entries(changes)) {
        if (value) next.set(key, value)
        else next.delete(key)
      }
      return next
    })
  }

  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>회원</h2>
      {selected === undefined ? (
        <MemberList
          filter={filter}
          onSearch={(next) => update({ q: next.query, status: next.status })}
          onSelect={(id) => update({ member: String(id) })}
        />
      ) : (
        <MemberDetail
          key={selected}
          memberId={selected}
          onBack={() => update({ member: undefined })}
        />
      )}
    </section>
  )
}

type MemberListProps = {
  filter: AdminMemberFilter
  onSearch: (filter: AdminMemberFilter) => void
  onSelect: (id: number) => void
}

function MemberList({ filter, onSearch, onSelect }: MemberListProps) {
  const queryId = useId()
  const statusId = useId()
  const [draft, setDraft] = useState({ query: filter.query ?? '', status: filter.status ?? '' })
  const members = useAdminMembers(filter)

  const search = (event: FormEvent) => {
    event.preventDefault()
    const next: AdminMemberFilter = {
      query: draft.query.trim() || undefined,
      status: isUserStatus(draft.status) ? draft.status : undefined,
    }
    // 같은 조건으로 다시 누르면 쿼리 키가 같아 새로 불러오지 않으므로 직접 다시 불러온다.
    if (next.query === filter.query && next.status === filter.status) {
      void members.refetch()
      return
    }
    onSearch(next)
  }

  const items = members.data?.pages.flatMap((page) => page.items) ?? []

  return (
    <>
      <form className={styles.filters} onSubmit={search} role="search">
        <label htmlFor={queryId} className={styles.field}>
          닉네임 또는 회원 번호
          <input
            id={queryId}
            type="search"
            value={draft.query}
            maxLength={30}
            onChange={(event) => setDraft({ ...draft, query: event.target.value })}
          />
        </label>
        <label htmlFor={statusId} className={styles.field}>
          상태
          <select
            id={statusId}
            value={draft.status}
            onChange={(event) => setDraft({ ...draft, status: event.target.value })}
          >
            <option value="">전체</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <button type="submit" className={styles.button}>
          검색
        </button>
      </form>

      {members.isPending ? (
        <p className={styles.hint}>
          <HaruLoader label="불러오는 중" />
        </p>
      ) : members.isError ? (
        <div className={styles.errorRow} role="alert">
          <p className={styles.errorText}>회원 목록을 불러오지 못했어요.</p>
          <button type="button" className={styles.button} onClick={() => void members.refetch()}>
            다시 시도
          </button>
        </div>
      ) : items.length === 0 ? (
        <p className={styles.hint}>조건에 맞는 회원이 없어요.</p>
      ) : (
        <div className={styles.tableWrap}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">번호</th>
                <th scope="col">닉네임</th>
                <th scope="col">상태</th>
                <th scope="col">권한</th>
                <th scope="col">가입일</th>
              </tr>
            </thead>
            <tbody>
              {items.map((member) => (
                <tr key={member.id}>
                  <td className={styles.nowrap}>#{member.id}</td>
                  <td>
                    <button
                      type="button"
                      className={styles.linkButton}
                      onClick={() => onSelect(member.id)}
                    >
                      {member.nickname}
                    </button>
                  </td>
                  <td className={styles.nowrap}>{statusText(member)}</td>
                  <td className={styles.nowrap}>{ROLE_LABELS[member.role]}</td>
                  <td className={styles.nowrap}>{DATE.format(new Date(member.createdAt))}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {members.hasNextPage && (
        <button
          type="button"
          className={styles.button}
          onClick={() => void members.fetchNextPage()}
          disabled={members.isFetchingNextPage}
        >
          {members.isFetchingNextPage ? (
            <HaruLoader size="inline" label="불러오는 중" />
          ) : (
            '더 보기'
          )}
        </button>
      )}
    </>
  )
}

type MemberDetailProps = {
  memberId: number
  onBack: () => void
}

/** 회원 상세와 그 회원이 받은 조치. 일정·하루 기록 같은 개인 기록은 보여 주지 않는다. */
function MemberDetail({ memberId, onBack }: MemberDetailProps) {
  const member = useAdminMember(memberId)

  return (
    <>
      <button type="button" className={styles.button} onClick={onBack}>
        ← 목록으로
      </button>

      {member.isPending ? (
        <p className={styles.hint}>
          <HaruLoader label="불러오는 중" />
        </p>
      ) : member.isError ? (
        getHttpStatus(member.error) === 404 ? (
          <p className={styles.hint}>#{memberId} 회원을 찾을 수 없어요.</p>
        ) : (
          <div className={styles.errorRow} role="alert">
            <p className={styles.errorText}>회원 정보를 불러오지 못했어요.</p>
            <button type="button" className={styles.button} onClick={() => void member.refetch()}>
              다시 시도
            </button>
          </div>
        )
      ) : (
        <>
          <dl className={styles.detailList}>
            <dt>번호</dt>
            <dd>#{member.data.id}</dd>
            <dt>닉네임</dt>
            <dd>{member.data.nickname}</dd>
            <dt>상태</dt>
            <dd>{statusText(member.data)}</dd>
            <dt>권한</dt>
            <dd>{ROLE_LABELS[member.data.role]}</dd>
            <dt>가입</dt>
            <dd>{TIME.format(new Date(member.data.createdAt))}</dd>
            {member.data.withdrawnAt && (
              <>
                <dt>탈퇴</dt>
                <dd>{TIME.format(new Date(member.data.withdrawnAt))}</dd>
              </>
            )}
            <dt>받은 경고</dt>
            <dd>{member.data.warningCount ?? '준비 중'}</dd>
            <dt>속한 섬</dt>
            <dd>{member.data.islandCount}</dd>
          </dl>
          <h3 className={styles.subTitle}>정지</h3>
          <MemberSuspension member={member.data} />

          <h3 className={styles.subTitle}>받은 조치</h3>
          <ActionHistory targetUserId={memberId} />
        </>
      )}
    </>
  )
}
