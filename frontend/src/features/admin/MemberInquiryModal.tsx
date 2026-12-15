import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import {
  skipToken,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from '@tanstack/react-query'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { CATEGORY_LABELS, STATUS_LABELS, type InquiryCategory } from './inquiryApi'
import { reserveInquiryRequest } from './inquiryRequest'
import { memberInquiryApi, type InquiryInput, type MemberInquiryApi } from './memberInquiryApi'
import styles from './MemberInquiryModal.module.css'

const listKey = ['member-inquiries', 'list'] as const
const detailKey = (id: number) => ['member-inquiries', 'detail', id] as const
const date = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium' })
const blankDraft: InquiryInput = { category: 'ETC', title: '', content: '' }
const blank = /^[\p{White_Space}\p{Cf}\u115F\u1160\u2800\u3164\uFFA0]*$/u

export function MemberInquiryModal({
  open,
  userId,
  onClose,
}: {
  open: boolean
  userId: number | undefined
  onClose: () => void
}) {
  return open ? (
    <MemberInquiryPanel
      key={userId}
      userId={userId ?? null}
      onClose={onClose}
      api={memberInquiryApi}
    />
  ) : null
}

export function MemberInquiryPanel({
  api,
  userId = 'preview',
  onClose,
}: {
  api: MemberInquiryApi
  userId?: number | 'preview' | null
  onClose: () => void
}) {
  const [selected, setSelected] = useState<number>()
  const [writing, setWriting] = useState(false)
  const [draft, setDraft] = useState(blankDraft)
  const [leaving, setLeaving] = useState<'list' | 'close'>()
  const [registered, setRegistered] = useState<number>()
  const dialog = useRef<HTMLDialogElement>(null)
  const detailPanel = useRef<HTMLElement>(null)
  const listHeading = useRef<HTMLHeadingElement>(null)
  const previousSelection = useRef<number | undefined>(undefined)
  const prompt = useRef<HTMLDivElement>(null)
  const titleInput = useRef<HTMLInputElement>(null)
  const submitting = useRef(false)
  const headingId = useId()
  const client = useQueryClient()

  useEffect(() => {
    const panel = dialog.current
    panel?.showModal()
    return () => panel?.close()
  }, [])

  useEffect(() => {
    if (leaving) prompt.current?.focus()
    else if (writing) titleInput.current?.focus()
  }, [leaving, writing])

  useEffect(() => {
    if (writing) return
    const previous = previousSelection.current
    previousSelection.current = selected
    if (selected === previous) return
    if (selected !== undefined) {
      detailPanel.current?.focus()
    } else if (previous !== undefined) {
      const row = dialog.current?.querySelector<HTMLButtonElement>(
        `[data-inquiry-id="${previous}"]`,
      )
      const target = row ?? listHeading.current
      target?.focus()
    }
  }, [selected, writing])

  const list = useInfiniteQuery({
    queryKey: listKey,
    queryFn: ({ pageParam }) => api.list(pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (last) => (last.hasMore ? last.items.at(-1)?.id : undefined),
  })
  const detail = useQuery({
    queryKey: detailKey(selected ?? 0),
    queryFn: selected === undefined ? skipToken : () => api.detail(selected),
    enabled: selected !== undefined && !writing,
  })
  const create = useMutation({
    mutationFn: async (input: InquiryInput) => {
      if (userId === null) throw new Error('회원 정보를 확인하지 못했어요.')
      const request = await reserveInquiryRequest(userId, input)
      try {
        const result = await api.create({ ...input, requestId: request.id })
        request.forget()
        return result
      } catch (error) {
        const status = getHttpStatus(error)
        if (status !== undefined && status !== 408 && status < 500) request.forget()
        throw error
      }
    },
    // 실패해도 목록을 다시 불러온다: 응답만 못 받고 서버에는 저장됐을 수 있다. 그때 목록에 보이지 않으면 내용을 조금 바꿔 다시 써서
    // 문의가 두 건 생긴다 (같은 내용의 재시도는 요청 번호가 막지만, 바꾼 내용은 새 문의다).
    onSettled: () => {
      submitting.current = false
      void client.invalidateQueries({ queryKey: listKey })
    },
  })
  const items = list.data?.pages.flatMap((page) => page.items) ?? []
  const title = draft.title.trim()
  const content = draft.content.trim()
  const titleLength = [...title].length
  const contentLength = [...content].length
  const invalid =
    userId === null ||
    blank.test(title) ||
    blank.test(content) ||
    titleLength > 100 ||
    contentLength > 2000 ||
    /[\p{Cc}\p{Zl}\p{Zp}]/u.test(title) ||
    /\p{Cc}/u.test(content.replace(/[\t\n\r]/g, ''))
  const dirty = draft.title !== '' || draft.content !== '' || draft.category !== blankDraft.category

  function leave(target: 'list' | 'close') {
    if (submitting.current || create.isPending) return
    if (writing && dirty) {
      setLeaving(target)
      return
    }
    finishLeave(target)
  }

  function finishLeave(target: 'list' | 'close') {
    if (target === 'close') onClose()
    else {
      setWriting(false)
      setSelected(undefined)
      setDraft(blankDraft)
      setLeaving(undefined)
      create.reset()
    }
  }

  function dismiss() {
    if (leaving) setLeaving(undefined)
    else leave('close')
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (invalid || leaving || submitting.current || create.isPending) return
    submitting.current = true
    create.mutate(
      { ...draft, title, content },
      {
        onSuccess: (item) => {
          client.setQueryData(detailKey(item.id), item)
          setDraft(blankDraft)
          setWriting(false)
          setSelected(item.id)
          setRegistered(item.id)
        },
      },
    )
  }

  const item = detail.data
  const error = getApiError(create.error)

  return (
    <dialog
      ref={dialog}
      role="dialog"
      aria-modal="true"
      aria-labelledby={headingId}
      className={styles.dialog}
      onKeyDown={(event) => {
        if (event.key !== 'Escape' || event.nativeEvent.isComposing) return
        if (
          CSS.supports('selector(select:open)') &&
          event.currentTarget.querySelector('select:open')
        )
          return
        // A second native cancel event can be non-cancelable in Chromium.
        event.preventDefault()
        event.stopPropagation()
        if (!event.repeat) dismiss()
      }}
      onCancel={(event) => {
        event.preventDefault()
        dismiss()
      }}
      onClose={(event) => {
        if (!event.currentTarget.open) onClose()
      }}
    >
      <header className={styles.header}>
        <h2 id={headingId}>내 문의</h2>
        <button
          type="button"
          onClick={() => leave('close')}
          disabled={create.isPending || !!leaving}
        >
          닫기
        </button>
      </header>
      {leaving && (
        <div ref={prompt} className={styles.confirm} role="alert" tabIndex={-1}>
          <p>저장하지 않은 문의가 있어요.</p>
          <button type="button" onClick={() => setLeaving(undefined)}>
            계속 쓰기
          </button>
          <button type="button" onClick={() => finishLeave(leaving)}>
            나가기
          </button>
        </div>
      )}
      {writing ? (
        <form
          className={styles.form}
          onSubmit={submit}
          inert={!!leaving}
          aria-busy={create.isPending}
        >
          <div className={styles.actions}>
            <h3>문의하기</h3>
            <button type="button" onClick={() => leave('list')} disabled={create.isPending}>
              목록으로
            </button>
          </div>
          <fieldset disabled={create.isPending}>
            <label>
              유형
              <select
                className={styles.categorySelect}
                value={draft.category}
                onChange={(event) =>
                  setDraft({ ...draft, category: event.target.value as InquiryCategory })
                }
              >
                {Object.entries(CATEGORY_LABELS).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </label>
            <label>
              제목 ({titleLength}/100)
              <input
                ref={titleInput}
                value={draft.title}
                onChange={(event) => setDraft({ ...draft, title: event.target.value })}
                onKeyDown={(event) => {
                  if (event.key === 'Enter' && !event.nativeEvent.isComposing)
                    event.preventDefault()
                }}
              />
            </label>
            <label>
              내용 ({contentLength}/2000)
              <textarea
                rows={7}
                value={draft.content}
                onChange={(event) => setDraft({ ...draft, content: event.target.value })}
              />
            </label>
          </fieldset>
          {create.isError && (
            <p role="alert" className={styles.error}>
              {error?.fieldErrors?.[0]?.message ??
                error?.message ??
                (getHttpStatus(create.error) === 429
                  ? '문의가 너무 많아요. 잠시 후 다시 시도해 주세요.'
                  : '문의를 등록하지 못했어요. 잠시 후 다시 시도해 주세요.')}
            </p>
          )}
          <button
            className={styles.primary}
            disabled={invalid || create.isPending}
            aria-busy={create.isPending}
          >
            {create.isPending ? (
              <HaruLoader size="inline" tone="onColor" label="등록하는 중" />
            ) : (
              '등록'
            )}
          </button>
        </form>
      ) : (
        <div className={styles.layout} data-selected={selected !== undefined}>
          <section className={styles.list} aria-label="문의 목록">
            <div className={styles.actions}>
              <h3 ref={listHeading} tabIndex={-1}>
                문의 목록
              </h3>
              <button className={styles.primary} type="button" onClick={() => setWriting(true)}>
                문의하기
              </button>
            </div>
            {list.isPending && <HaruLoader label="문의를 불러오는 중" />}
            {list.isError && !list.isFetchNextPageError && (
              <p role="alert">
                목록을 불러오지 못했어요.{' '}
                <button type="button" onClick={() => void list.refetch()}>
                  다시 시도
                </button>
              </p>
            )}
            {list.isSuccess && items.length === 0 && <p>아직 작성한 문의가 없어요.</p>}
            <ul>
              {items.map((row) => (
                <li key={row.id}>
                  <button
                    type="button"
                    aria-pressed={row.id === selected}
                    data-inquiry-id={row.id}
                    onClick={() => setSelected(row.id)}
                  >
                    <strong>{row.title}</strong>
                    <span>
                      {CATEGORY_LABELS[row.category]} · {date.format(new Date(row.createdAt))} ·{' '}
                      {STATUS_LABELS[row.status]}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
            {list.hasNextPage && (
              <button
                type="button"
                disabled={list.isFetching}
                onClick={() => void list.fetchNextPage()}
              >
                {list.isFetchingNextPage ? (
                  <HaruLoader size="inline" label="다음 문의를 불러오는 중" />
                ) : list.isFetchNextPageError ? (
                  '다음 목록 다시 시도'
                ) : (
                  '더 보기'
                )}
              </button>
            )}
            {list.isFetchNextPageError && <p role="alert">다음 목록을 불러오지 못했어요.</p>}
          </section>
          <section ref={detailPanel} tabIndex={-1} className={styles.detail} aria-label="문의 상세">
            {selected === undefined ? (
              <p>문의 목록에서 항목을 고르면 내용과 답변을 볼 수 있어요.</p>
            ) : (
              <>
                <button type="button" onClick={() => setSelected(undefined)}>
                  목록으로
                </button>
                {registered === selected && <p role="status">문의를 등록했어요.</p>}
                {detail.isPending && <HaruLoader label="문의 내용을 불러오는 중" />}
                {detail.isError && (
                  <p role="alert">
                    {getHttpStatus(detail.error) === 404
                      ? '문의를 찾을 수 없어요.'
                      : '문의를 불러오지 못했어요.'}{' '}
                    <button type="button" onClick={() => void detail.refetch()}>
                      다시 시도
                    </button>
                  </p>
                )}
                {!detail.isError && item && (
                  <>
                    <h3>{item.title}</h3>
                    <p>
                      {CATEGORY_LABELS[item.category]} · {date.format(new Date(item.createdAt))} ·{' '}
                      {STATUS_LABELS[item.status]}
                    </p>
                    <p className={styles.text}>{item.content}</p>
                    <h4>답변</h4>
                    <p className={styles.text}>
                      {item.answer ??
                        (item.status === 'CLOSED'
                          ? '답변 없이 종료된 문의예요.'
                          : '아직 답변이 없어요.')}
                    </p>
                    {item.answeredAt && <p>{date.format(new Date(item.answeredAt))}</p>}
                  </>
                )}
              </>
            )}
          </section>
        </div>
      )}
    </dialog>
  )
}
