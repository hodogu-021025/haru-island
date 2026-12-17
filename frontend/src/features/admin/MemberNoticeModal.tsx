import { useEffect, useId, useRef, useState } from 'react'
import { skipToken, useInfiniteQuery, useQuery, useQueryClient } from '@tanstack/react-query'
import { getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { fetchNotice, fetchNotices, type NoticeSummary } from './noticeApi'
import styles from './MemberInquiryModal.module.css'

const date = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium' })
const noticeApi = { list: fetchNotices, detail: fetchNotice }
type NoticeReader = typeof noticeApi
const listKey = ['member-notices', 'list'] as const

function readSeenAt(key: string) {
  try {
    const value = Number(localStorage.getItem(key))
    return Number.isFinite(value) && value > 0 ? value : 0
  } catch {
    return 0
  }
}

export function MemberNoticeModal({
  open,
  userId,
  onClose,
}: {
  open: boolean
  userId: number
  onClose: () => void
}) {
  return open ? (
    <MemberNoticePanel
      key={userId}
      storageKey={`member-notices:seen:${userId}`}
      onClose={onClose}
    />
  ) : null
}

export function MemberNoticePanel({
  storageKey,
  onClose,
  api = noticeApi,
}: {
  storageKey: string
  onClose: () => void
  api?: NoticeReader
}) {
  const client = useQueryClient()
  const dialog = useRef<HTMLDialogElement>(null)
  const details = useRef<HTMLElement>(null)
  const listHeading = useRef<HTMLHeadingElement>(null)
  const selectedRow = useRef<HTMLButtonElement>(null)
  const headingId = useId()
  const [selected, setSelected] = useState<number>()
  const [seenAt, setSeenAt] = useState(() => readSeenAt(storageKey))

  const list = useInfiniteQuery({
    queryKey: listKey,
    queryFn: ({ pageParam }) => api.list(pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (page) => (page.hasMore ? page.items.at(-1)?.id : undefined),
  })
  const detail = useQuery({
    queryKey: ['member-notices', 'detail', selected],
    queryFn:
      selected === undefined
        ? skipToken
        : async () => {
            try {
              return await api.detail(selected)
            } catch (error) {
              if (getHttpStatus(error) === 404) return null
              throw error
            }
          },
  })
  const missingNotice = detail.data === null ? selected : undefined

  useEffect(() => {
    if (missingNotice === undefined) return
    void client.invalidateQueries({ queryKey: listKey, exact: true })
  }, [client, missingNotice])

  useEffect(() => {
    const panel = dialog.current
    panel?.showModal()
    return () => panel?.close()
  }, [])

  useEffect(() => {
    if (selected !== undefined) {
      details.current?.focus()
    } else {
      const target = selectedRow.current?.isConnected ? selectedRow.current : listHeading.current
      target?.focus()
    }
  }, [selected])

  const openedAt =
    detail.isSuccess && detail.data && detail.isFetchedAfterMount && !detail.isFetching
      ? Date.parse(detail.data.createdAt)
      : 0
  if (openedAt > seenAt) setSeenAt(openedAt)

  useEffect(() => {
    if (!seenAt) return
    const next = Math.max(seenAt, readSeenAt(storageKey))
    try {
      localStorage.setItem(storageKey, String(next))
    } catch {
      // 저장소를 사용할 수 없어도 열린 창에서는 읽은 시각을 유지한다.
    }
  }, [seenAt, storageKey])

  const pages = list.data?.pages ?? []
  const uniqueRows = new Map<number, NoticeSummary>()
  for (const row of [...(pages[0]?.pinned ?? []), ...pages.flatMap((page) => page.items)]) {
    // 다음 쪽을 받기 전에 고정이 풀린 공지도 목록에서 한 번만 보여 준다.
    if (!uniqueRows.has(row.id)) uniqueRows.set(row.id, row)
  }
  const rows = [...uniqueRows.values()]

  return (
    <dialog
      ref={dialog}
      aria-labelledby={headingId}
      aria-modal="true"
      className={styles.dialog}
      onClose={(event) => {
        if (!event.currentTarget.open) onClose()
      }}
    >
      <header className={styles.header}>
        <h2 id={headingId}>공지사항</h2>
        <button type="button" onClick={onClose}>
          닫기
        </button>
      </header>
      <div className={styles.layout} data-selected={selected !== undefined}>
        <section className={styles.list} aria-label="공지 목록">
          <h3 ref={listHeading} tabIndex={-1}>
            공지 목록
          </h3>
          {list.isPending && <HaruLoader label="공지를 불러오는 중" />}
          {list.isError && !list.isFetchNextPageError && (
            <p role="alert">
              공지 목록을 불러오지 못했어요.{' '}
              <button type="button" onClick={() => void list.refetch()}>
                다시 시도
              </button>
            </p>
          )}
          {list.isSuccess && rows.length === 0 && <p>등록된 공지가 없어요.</p>}
          <ul>
            {rows.map((row) => (
              <li key={row.id}>
                <button
                  type="button"
                  aria-pressed={row.id === selected}
                  disabled={row.id === missingNotice}
                  onClick={(event) => {
                    selectedRow.current = event.currentTarget
                    setSelected(row.id)
                  }}
                >
                  <strong>{row.title}</strong>
                  <span>
                    {row.pinned && '고정 · '}
                    {Date.parse(row.createdAt) > seenAt && '새 공지 · '}
                    {date.format(new Date(row.createdAt))}
                  </span>
                </button>
              </li>
            ))}
          </ul>
          {list.isFetchNextPageError && <p role="alert">다음 공지를 불러오지 못했어요.</p>}
          {list.hasNextPage && (
            <button
              type="button"
              disabled={list.isFetching}
              onClick={() => void list.fetchNextPage()}
            >
              {list.isFetchingNextPage ? (
                <HaruLoader size="inline" label="다음 공지를 불러오는 중" />
              ) : list.isFetchNextPageError ? (
                '다음 공지 다시 시도'
              ) : (
                '더 보기'
              )}
            </button>
          )}
        </section>
        <section ref={details} tabIndex={-1} className={styles.detail} aria-label="공지 상세">
          {selected === undefined ? (
            <p>목록에서 공지를 고르면 내용을 볼 수 있어요.</p>
          ) : (
            <>
              <button type="button" onClick={() => setSelected(undefined)}>
                목록으로
              </button>
              {detail.isPending && <HaruLoader label="공지 내용을 불러오는 중" />}
              {missingNotice !== undefined && <p role="alert">공지를 찾을 수 없어요.</p>}
              {detail.isError && (
                <p role="alert">
                  공지 내용을 불러오지 못했어요.{' '}
                  <button type="button" onClick={() => void detail.refetch()}>
                    다시 시도
                  </button>
                </p>
              )}
              {detail.isSuccess && detail.data && (
                <>
                  <h3>{detail.data.title}</h3>
                  <p>{date.format(new Date(detail.data.createdAt))}</p>
                  <p className={styles.text}>{detail.data.content}</p>
                </>
              )}
            </>
          )}
        </section>
      </div>
    </dialog>
  )
}
