import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import {
  MAX_PINNED_NOTICES,
  NOTICE_CONTENT_MAX_LENGTH,
  NOTICE_TITLE_MAX_LENGTH,
  useDeleteNotice,
  useNotice,
  useNotices,
  useSaveNotice,
  type Notice,
  type NoticeInput,
  type NoticeSummary,
} from './noticeApi'
import styles from './AdminNotices.module.css'
import common from './AdminPage.module.css'

const TIME = new Intl.DateTimeFormat('ko-KR', {
  year: 'numeric',
  month: 'numeric',
  day: 'numeric',
  hour: 'numeric',
  minute: '2-digit',
})

/** 목록 줄에는 날짜만 짧게 쓴다. 올해가 아니면 연도도 붙인다. 시각까지는 줄에 마우스를 올리면 보인다. */
const SHORT_DATE = new Intl.DateTimeFormat('ko-KR', { month: 'numeric', day: 'numeric' })
const LONG_DATE = new Intl.DateTimeFormat('ko-KR', {
  year: 'numeric',
  month: 'numeric',
  day: 'numeric',
})

function listDate(date: Date): string {
  return date.getFullYear() === new Date().getFullYear()
    ? SHORT_DATE.format(date)
    : LONG_DATE.format(date)
}

/** 고른 공지는 주소의 ?notice= 에 둔다 (새 공지 쓰기는 ?notice=new). 새로고침해도 같은 화면이 열린다. */
const SELECTED_PARAM = 'notice'
const NEW = 'new'

/** 서버처럼 앞뒤 공백을 뺀 뒤 센다 (이모지도 한 글자). */
function countChars(text: string): number {
  return [...text.trim()].length
}

/** 요청 실패를 관리자에게 보여 줄 문구로 바꾼다. */
function failureMessage(error: unknown): string {
  const status = getHttpStatus(error)
  const apiError = getApiError(error)
  if (apiError?.code === 'TOO_MANY_PINNED_NOTICES') {
    return `고정은 ${MAX_PINNED_NOTICES}개까지예요. 다른 공지의 고정을 먼저 풀어 주세요.`
  }
  if (status === 404) return '그사이 다른 관리자가 삭제한 공지예요.'
  return (
    apiError?.fieldErrors?.[0]?.message ??
    apiError?.message ??
    '처리하지 못했어요. 잠시 뒤 다시 시도해 주세요.'
  )
}

/** 공지사항 메뉴 (specs/admin.md 1순위): 목록에서 고르고, 옆에서 읽고 수정하거나 삭제한다. 새 공지도 옆에서 쓴다. */
export function AdminNotices() {
  const [searchParams, setSearchParams] = useSearchParams()
  const selected = searchParams.get(SELECTED_PARAM)
  // 주소를 손으로 고쳐 0, 음수, 소수, 글자가 들어오면 고르지 않은 것으로 본다.
  const selectedNumber = Number(selected)
  const selectedId =
    selected !== NEW && Number.isSafeInteger(selectedNumber) && selectedNumber > 0
      ? selectedNumber
      : undefined
  const notices = useNotices()
  const pinnedCount = notices.data?.pages[0]?.pinned.length ?? 0
  // 쓰던 글이 있는데 다른 공지를 고르거나 새 공지를 누르면 바로 옮기지 않고, 오른쪽 칸 위에서 버려도 되는지 묻는다.
  // 브라우저 확인 창(window.confirm)은 띄우지 않는 환경이 있어 화면 안에서 묻는다.
  // 둘 다 "어느 화면(selected)에서 생긴 것인지"를 함께 둔다. 뒤로 가기처럼 주소만 바뀌어 편집 칸이 닫히면
  // 그 화면의 값이 아니므로 저절로 없는 것으로 본다 (쓰던 글이 없는데 확인이 뜨지 않게).
  const [dirtyAt, setDirtyAt] = useState<string | null>(null)
  const [leaveRequest, setLeaveRequest] = useState<{ from: string | null; value: string | null }>()
  const dirty = dirtyAt !== null && dirtyAt === selected
  const leaveTo = leaveRequest && leaveRequest.from === selected ? leaveRequest : undefined
  const leaveConfirmRef = useRef<HTMLDivElement>(null)

  // 좁은 화면에서는 확인 바가 목록 아래에 뜨므로, 보이지 않으면 그 자리까지 내려 준다.
  useEffect(() => {
    if (!leaveTo || !window.matchMedia('(max-width: 960px)').matches) return
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    leaveConfirmRef.current?.scrollIntoView({
      block: 'nearest',
      behavior: reduceMotion ? 'instant' : 'smooth',
    })
  }, [leaveTo])

  const setLeaveTo = (value: { value: string | null } | undefined) =>
    setLeaveRequest(value && { from: selected, value: value.value })

  const go = (value: string | null) => {
    setDirtyAt(null)
    setLeaveTo(undefined)
    setSearchParams((params) => {
      if (value === null) params.delete(SELECTED_PARAM)
      else params.set(SELECTED_PARAM, value)
      return params
    })
  }

  const open = (value: string | null) => {
    if (dirty) setLeaveTo({ value })
    else go(value)
  }

  const changeDirty = (next: boolean) => {
    setDirtyAt(next ? selected : null)
    if (!next) setLeaveTo(undefined)
  }

  return (
    <section className={common.section}>
      <div className={styles.header}>
        <h2 className={common.sectionTitle}>공지사항</h2>
        <button
          type="button"
          className={styles.primaryButton}
          disabled={selected === NEW}
          onClick={() => open(NEW)}
        >
          새 공지
        </button>
      </div>
      <div className={styles.layout}>
        <NoticeList
          selectedId={selectedId}
          // 지금 보고 있는 공지를 다시 누르면 아무것도 하지 않는다 (고치던 글을 묻지도, 버리지도 않게).
          onSelect={(id) => {
            if (id !== selectedId) open(String(id))
          }}
        />
        <div className={styles.side}>
          {leaveTo && (
            <div ref={leaveConfirmRef} className={styles.leaveConfirm} role="alert">
              <p className={styles.confirmText}>저장하지 않은 내용이 있어요.</p>
              <div className={styles.buttons}>
                <button
                  type="button"
                  className={common.button}
                  onClick={() => setLeaveTo(undefined)}
                >
                  계속 쓰기
                </button>
                <button
                  type="button"
                  className={styles.dangerButton}
                  onClick={() => go(leaveTo.value)}
                >
                  나가기
                </button>
              </div>
            </div>
          )}
          {selected === NEW ? (
            <NoticeEditor
              key={NEW}
              notice={null}
              pinnedCount={pinnedCount}
              onDirtyChange={changeDirty}
              onSaved={(notice) => go(String(notice.id))}
              // 버려도 되는지는 편집 칸이 이미 물었다.
              onCancel={() => go(null)}
            />
          ) : selectedId === undefined ? (
            <p className={`${styles.panel} ${common.hint}`}>
              목록에서 공지를 고르거나 [새 공지]로 써 주세요.
            </p>
          ) : (
            // 다른 공지를 고르면 고치던 내용과 안내 문구를 비운다.
            <NoticeDetail
              key={selectedId}
              id={selectedId}
              pinnedCount={pinnedCount}
              onDirtyChange={changeDirty}
              onDeleted={() => go(null)}
            />
          )}
        </div>
      </div>
    </section>
  )
}

function NoticeList({
  selectedId,
  onSelect,
}: {
  selectedId: number | undefined
  onSelect: (id: number) => void
}) {
  const notices = useNotices()
  const pinned = notices.data?.pages[0]?.pinned ?? []
  // 쪽을 넘기는 사이 다른 관리자가 고정을 풀면 그 공지가 다음 쪽 items에도 온다. 한 번만 보여 준다.
  const shown = new Set(pinned.map((notice) => notice.id))
  const items = (notices.data?.pages.flatMap((page) => page.items) ?? []).filter((notice) => {
    if (shown.has(notice.id)) return false
    shown.add(notice.id)
    return true
  })

  if (notices.isPending) {
    return (
      <p className={common.hint}>
        <HaruLoader label="불러오는 중" />
      </p>
    )
  }
  if (notices.isError && pinned.length === 0 && items.length === 0) {
    return (
      <div className={common.errorRow} role="alert">
        <p className={common.errorText}>공지 목록을 불러오지 못했어요.</p>
        <button type="button" className={common.button} onClick={() => void notices.refetch()}>
          다시 시도
        </button>
      </div>
    )
  }
  if (pinned.length === 0 && items.length === 0) {
    return <p className={common.hint}>아직 올린 공지가 없어요.</p>
  }

  const row = (notice: NoticeSummary) => {
    const createdAt = new Date(notice.createdAt)
    const selected = notice.id === selectedId
    return (
      <li key={notice.id}>
        <button
          type="button"
          className={`${styles.item} ${notice.pinned ? styles.itemPinned : ''} ${selected ? styles.itemSelected : ''}`}
          aria-current={selected ? 'true' : undefined}
          title={TIME.format(createdAt)}
          onClick={() => onSelect(notice.id)}
        >
          {notice.pinned && <span className={styles.pinBadge}>고정</span>}
          <span className={styles.itemTitle}>{notice.title}</span>
          <time className={styles.itemDate} dateTime={notice.createdAt}>
            {listDate(createdAt)}
          </time>
        </button>
      </li>
    )
  }

  // 고정 공지와 나머지를 한 카드에 담는다. 고정 공지는 맨 위에 두고 줄마다 [고정] 표시를 붙인다.
  return (
    <div className={styles.listColumn}>
      <section className={styles.listCard} aria-label="공지 목록">
        <div className={styles.listHead}>
          <span>공지 목록</span>
          <span>
            고정 {pinned.length}/{MAX_PINNED_NOTICES}
          </span>
        </div>
        <ul className={styles.list}>
          {pinned.map(row)}
          {items.map(row)}
        </ul>
      </section>
      {notices.isError && (
        <p className={common.errorText} role="alert">
          {notices.isFetchNextPageError
            ? '다음 목록을 불러오지 못했어요.'
            : '목록을 새로 받지 못했어요.'}
        </p>
      )}
      {notices.isRefetchError && (
        <button
          type="button"
          className={common.button}
          disabled={notices.isFetching}
          onClick={() => void notices.refetch()}
        >
          목록 다시 불러오기
        </button>
      )}
      {notices.hasNextPage && !notices.isRefetchError && (
        <button
          type="button"
          className={common.button}
          onClick={() => void notices.fetchNextPage()}
          disabled={notices.isFetching}
        >
          {notices.isFetchingNextPage ? (
            <HaruLoader size="inline" label="불러오는 중" />
          ) : notices.isFetchNextPageError ? (
            '다음 목록 다시 시도'
          ) : (
            '더 보기'
          )}
        </button>
      )}
    </div>
  )
}

function NoticeDetail({
  id,
  pinnedCount,
  onDirtyChange,
  onDeleted,
}: {
  id: number
  pinnedCount: number
  onDirtyChange: (dirty: boolean) => void
  onDeleted: () => void
}) {
  const notice = useNotice(id)
  const [editing, setEditing] = useState(false)

  if (notice.isPending) {
    return (
      <p className={`${styles.panel} ${common.hint}`}>
        <HaruLoader label="불러오는 중" />
      </p>
    )
  }
  const gone = getHttpStatus(notice.error) === 404
  // 받아 둔 내용이 있으면 다시 받기가 실패해도 그대로 보여 준다. 고치는 중이면 지워졌어도 편집 칸을 두어
  // 쓰던 글을 옮겨 적을 수 있게 한다 (저장하면 "다른 관리자가 삭제한 공지"라고 알려 준다).
  if (notice.isError && (!notice.data || (gone && !editing))) {
    return (
      <div className={styles.panel} role="alert">
        <p className={common.errorText}>
          {gone ? '없는 공지예요. 삭제됐을 수 있어요.' : '공지를 불러오지 못했어요.'}
        </p>
        {!gone && (
          <button type="button" className={common.button} onClick={() => void notice.refetch()}>
            다시 시도
          </button>
        )}
      </div>
    )
  }
  if (editing) {
    return (
      <NoticeEditor
        notice={notice.data}
        pinnedCount={pinnedCount}
        onDirtyChange={onDirtyChange}
        onSaved={() => {
          onDirtyChange(false)
          setEditing(false)
        }}
        onCancel={() => {
          onDirtyChange(false)
          setEditing(false)
        }}
      />
    )
  }
  return <NoticeView notice={notice.data} onEdit={() => setEditing(true)} onDeleted={onDeleted} />
}

function NoticeView({
  notice,
  onEdit,
  onDeleted,
}: {
  notice: Notice
  onEdit: () => void
  onDeleted: () => void
}) {
  const remove = useDeleteNotice(notice.id)
  const [confirming, setConfirming] = useState(false)
  // 고친 적이 있으면 고친 시각도 보여 준다 (만들 때 두 시각이 거의 같으므로 1분 넘게 차이 날 때만).
  const edited = Date.parse(notice.updatedAt) - Date.parse(notice.createdAt) > 60_000

  return (
    <article className={styles.panel} aria-label="공지 상세">
      <header className={styles.detailHeader}>
        <h3 className={styles.detailTitle}>{notice.title}</h3>
        <p className={styles.meta}>
          {notice.pinned && <strong className={styles.pinnedMark}>고정 · </strong>}
          {TIME.format(new Date(notice.createdAt))}
          {edited && ` · 수정 ${TIME.format(new Date(notice.updatedAt))}`}
        </p>
      </header>

      {/* 공지는 일반 텍스트로만 보여 준다 (HTML로 그리지 않음). 줄바꿈은 살린다. */}
      <p className={styles.body}>{notice.content}</p>

      <div className={styles.actionRow}>
        {remove.isError && (
          <p className={common.errorText} role="alert">
            {failureMessage(remove.error)}
          </p>
        )}
        {confirming ? (
          <div className={styles.confirm}>
            <p className={styles.confirmText}>
              이 공지를 삭제할까요? 회원 화면에서도 바로 사라져요.
            </p>
            <div className={styles.buttons}>
              <button
                type="button"
                className={common.button}
                disabled={remove.isPending}
                onClick={() => {
                  setConfirming(false)
                  remove.reset()
                }}
              >
                취소
              </button>
              <button
                type="button"
                className={styles.dangerButton}
                disabled={remove.isPending}
                onClick={() =>
                  remove.mutate(undefined, {
                    onSuccess: onDeleted,
                    // 404면 그사이 다른 관리자가 이미 지운 것이라 지운 것과 같다. 똑같이 닫는다.
                    onError: (error) => {
                      if (getHttpStatus(error) === 404) onDeleted()
                    },
                  })
                }
              >
                {remove.isPending ? <HaruLoader size="inline" label="삭제하는 중" /> : '삭제'}
              </button>
            </div>
          </div>
        ) : (
          <div className={styles.buttons}>
            <button type="button" className={common.button} onClick={() => setConfirming(true)}>
              삭제
            </button>
            <button type="button" className={styles.primaryButton} onClick={onEdit}>
              수정
            </button>
          </div>
        )}
      </div>
    </article>
  )
}

/** 새 공지(notice가 null) 쓰기와 고치기. 고정은 3개까지라, 다른 공지가 이미 3개 고정돼 있으면 고정 칸을 막는다. */
function NoticeEditor({
  notice,
  pinnedCount,
  onDirtyChange,
  onSaved,
  onCancel,
}: {
  notice: Notice | null
  pinnedCount: number
  onDirtyChange: (dirty: boolean) => void
  onSaved: (notice: Notice) => void
  onCancel: () => void
}) {
  const titleId = useId()
  const contentId = useId()
  const save = useSaveNotice(notice?.id ?? null)
  const initial: NoticeInput = {
    title: notice?.title ?? '',
    content: notice?.content ?? '',
    pinned: notice?.pinned ?? false,
  }
  const [draft, setDraft] = useState(initial)
  const [inputError, setInputError] = useState<string>()
  const titleLength = countChars(draft.title)
  const contentLength = countChars(draft.content)
  // 이 공지 말고 다른 공지가 이미 한도만큼 고정돼 있으면 고정할 수 없다.
  // 이미 체크한 상자는 잠그지 않는다 (그사이 다른 관리자가 고정해 한도가 찼어도 체크를 풀 수 있게).
  const pinFull = !initial.pinned && pinnedCount >= MAX_PINNED_NOTICES
  const pinLocked = pinFull && !draft.pinned

  const isDirty =
    draft.title !== initial.title ||
    draft.content !== initial.content ||
    draft.pinned !== initial.pinned

  // 새 공지든 수정이든, 쓰던 내용이 있으면 버튼 자리에서 버려도 되는지 묻고 닫는다.
  const [confirmingCancel, setConfirmingCancel] = useState(false)

  // 편집 칸이 닫히면(뒤로 가기 등 주소만 바뀐 경우 포함) 쓰던 글도 사라지므로 "저장하지 않은 내용" 표시를 지운다.
  const onDirtyChangeRef = useRef(onDirtyChange)
  useEffect(() => {
    onDirtyChangeRef.current = onDirtyChange
  })
  useEffect(() => () => onDirtyChangeRef.current(false), [])
  const cancel = () => {
    if (isDirty) setConfirmingCancel(true)
    else onCancel()
  }

  const change = (next: Partial<NoticeInput>) => {
    const updated = { ...draft, ...next }
    setDraft(updated)
    setInputError(undefined)
    save.reset()
    onDirtyChange(
      updated.title !== initial.title ||
        updated.content !== initial.content ||
        updated.pinned !== initial.pinned,
    )
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (titleLength === 0) return setInputError('제목을 입력해 주세요.')
    if (titleLength > NOTICE_TITLE_MAX_LENGTH) {
      return setInputError(`제목은 ${NOTICE_TITLE_MAX_LENGTH}자까지 쓸 수 있어요.`)
    }
    if (contentLength === 0) return setInputError('내용을 입력해 주세요.')
    if (contentLength > NOTICE_CONTENT_MAX_LENGTH) {
      return setInputError(`내용은 ${NOTICE_CONTENT_MAX_LENGTH}자까지 쓸 수 있어요.`)
    }
    save.mutate(
      { title: draft.title.trim(), content: draft.content.trim(), pinned: draft.pinned },
      { onSuccess: onSaved },
    )
  }

  return (
    <form
      className={styles.panel}
      onSubmit={submit}
      noValidate
      aria-label={notice ? '공지 수정' : '새 공지 쓰기'}
    >
      <h3 className={styles.detailTitle}>{notice ? '공지 수정' : '새 공지'}</h3>

      <div className={styles.field}>
        <div className={styles.fieldHead}>
          <label htmlFor={titleId} className={styles.label}>
            제목
          </label>
          <span className={titleLength > NOTICE_TITLE_MAX_LENGTH ? common.errorText : styles.meta}>
            {titleLength} / {NOTICE_TITLE_MAX_LENGTH}
          </span>
        </div>
        <input
          id={titleId}
          className={styles.input}
          value={draft.title}
          placeholder="예: 12월 20일 새벽 서버 점검 안내"
          // 제목 칸의 Enter로 바로 저장·게시되지 않게 한다 (한글 입력을 마치는 Enter 포함). 저장은 버튼으로만.
          onKeyDown={(event) => {
            if (event.key === 'Enter') event.preventDefault()
          }}
          // 제목은 한 줄이다. 붙여 넣은 줄바꿈·탭·줄 구분 문자는 서버가 받지 않으므로 띄어쓰기로 바꾼다.
          onChange={(event) =>
            change({ title: event.target.value.replace(/[\r\n\t\u2028\u2029]+/g, ' ') })
          }
        />
      </div>

      <div className={styles.field}>
        <div className={styles.fieldHead}>
          <label htmlFor={contentId} className={styles.label}>
            내용
          </label>
          <span
            className={contentLength > NOTICE_CONTENT_MAX_LENGTH ? common.errorText : styles.meta}
          >
            {contentLength} / {NOTICE_CONTENT_MAX_LENGTH}
          </span>
        </div>
        <textarea
          id={contentId}
          className={styles.textarea}
          value={draft.content}
          rows={10}
          placeholder="회원에게 보일 내용을 써 주세요. 글자로만 보이고 줄바꿈은 그대로 살아요."
          onChange={(event) => change({ content: event.target.value })}
        />
      </div>

      <div className={styles.pinRow}>
        <label className={styles.checkLabel}>
          <input
            type="checkbox"
            checked={draft.pinned}
            disabled={pinLocked}
            onChange={(event) => change({ pinned: event.target.checked })}
          />
          목록 맨 위에 고정
        </label>
        <span className={styles.meta}>
          {pinFull
            ? `이미 ${MAX_PINNED_NOTICES}개를 고정했어요. 다른 공지의 고정을 풀면 고정할 수 있어요.`
            : `${MAX_PINNED_NOTICES}개까지 고정할 수 있어요 (지금 ${pinnedCount}개).`}
        </span>
      </div>

      {(inputError || save.isError) && (
        <p className={common.errorText} role="alert">
          {inputError ?? failureMessage(save.error)}
        </p>
      )}

      {confirmingCancel ? (
        <div className={styles.inlineConfirm}>
          <p className={styles.confirmText}>저장하지 않은 내용이 있어요.</p>
          <div className={styles.buttons}>
            <button
              type="button"
              className={common.button}
              onClick={() => setConfirmingCancel(false)}
            >
              계속 쓰기
            </button>
            <button type="button" className={styles.dangerButton} onClick={onCancel}>
              나가기
            </button>
          </div>
        </div>
      ) : (
        <div className={styles.buttons}>
          <button
            type="button"
            className={common.button}
            onClick={cancel}
            disabled={save.isPending}
          >
            취소
          </button>
          <button type="submit" className={styles.primaryButton} disabled={save.isPending}>
            {save.isPending ? (
              <HaruLoader size="inline" tone="onColor" label="저장하는 중" />
            ) : notice ? (
              '저장'
            ) : (
              '올리기'
            )}
          </button>
        </div>
      )}
    </form>
  )
}
