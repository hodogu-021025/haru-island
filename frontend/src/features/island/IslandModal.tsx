import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useMe } from '@/features/auth'
import { ReportDialog } from '@/features/chat'
import { useDialogFocus } from '@/shared/lib'
import { HaruLoader } from '@/shared/ui'
import {
  MAX_MEMBERS,
  inviteLinkUrl,
  type CreatedInviteLink,
  type IslandMember,
  type MyIsland,
  type ReceivedInvite,
} from './api'
import { ConfirmBar } from './ConfirmBar'
import { avatarStyle, errorMessage, formatDate, initial } from './format'
import {
  useAcceptInvite,
  useBlockInvite,
  useCancelInvite,
  useCreateInviteLink,
  useDeclineInvite,
  useIsland,
  useKickMember,
  useLeaveIsland,
  useMyIslands,
  useReceivedInvites,
  useRevokeInviteLink,
  useSendInvite,
  useSentInvites,
} from './queries'
import styles from './IslandModal.module.css'

export type IslandModalProps = {
  open: boolean
  /** 처음에 보여 줄 섬. 없으면 내 섬 */
  islandId?: number
  onClose: () => void
}

/**
 * 섬 관리 모달 (specs/island.md): 내 섬 목록, 멤버와 나가기·내보내기·신고, 닉네임 초대, 초대 링크, 받은 초대.
 * 3D 화면 위에 띄우는 2D UI이고, 열 때마다 처음 상태로 시작하도록 닫혀 있으면 안쪽을 그리지 않는다.
 */
export function IslandModal({ open, ...props }: IslandModalProps) {
  if (!open) return null
  return <IslandPanel {...props} />
}

function IslandPanel({ islandId, onClose }: Omit<IslandModalProps, 'open'>) {
  const headingId = useId()
  const myIslands = useMyIslands()
  const [selectedId, setSelectedId] = useState<number | null>(islandId ?? null)
  const islands = myIslands.data ?? []
  // 고른 섬에서 나갔거나 내보내졌으면 내 섬을 보여 준다.
  const selected =
    islands.find((island) => island.islandId === selectedId) ??
    islands.find((island) => island.role === 'OWNER') ??
    null
  // 다른 섬에 속해 있으면 내 섬으로 초대할 수 없다 (specs/island.md "규칙").
  const inOtherIsland = islands.some((island) => island.role === 'MEMBER')
  const panelRef = useRef<HTMLDivElement>(null)
  useDialogFocus(panelRef)
  // 신고할 사람. 신고 창은 이 창 위에 겹쳐 뜬다.
  const [reporting, setReporting] = useState<IslandMember | null>(null)
  const isReporting = reporting !== null

  useEffect(() => {
    // 신고 창이 떠 있으면 Esc는 신고 창만 닫는다.
    if (isReporting) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [onClose, isReporting])

  return (
    <>
      {/* 신고 창이 떠 있는 동안 막는다. 막지 않으면 Tab으로 뒤의 버튼(내보내기 등)에 닿는다. */}
      <div className={styles.backdrop} onClick={onClose} inert={isReporting}>
        <div
          ref={panelRef}
          className={styles.panel}
          role="dialog"
          aria-modal="true"
          aria-labelledby={headingId}
          tabIndex={-1}
          onClick={(event) => event.stopPropagation()}
        >
          <header className={styles.header}>
            <div className={styles.titleGroup}>
              <h2 id={headingId} className={styles.title}>
                섬 관리
              </h2>
              {selected && (
                <p className={styles.subtitle}>
                  {selected.name} · {selected.role === 'OWNER' ? '내가 섬장' : '초대받아 들어온 섬'}
                </p>
              )}
            </div>
            {islands.length > 1 && (
              <div className={styles.tabs} role="tablist" aria-label="내가 속한 섬">
                {islands.map((island) => (
                  <button
                    key={island.islandId}
                    type="button"
                    role="tab"
                    aria-selected={island.islandId === selected?.islandId}
                    className={
                      island.islandId === selected?.islandId ? styles.tabActive : styles.tab
                    }
                    onClick={() => setSelectedId(island.islandId)}
                  >
                    {island.role === 'OWNER' ? '내 섬' : island.name}
                  </button>
                ))}
              </div>
            )}
            <button
              type="button"
              className={styles.closeButton}
              onClick={onClose}
              aria-label="닫기"
            >
              ×
            </button>
          </header>

          <div className={styles.body}>
            <ReceivedInvites />
            {myIslands.isPending && (
              <p className={styles.muted}>
                <HaruLoader label="불러오는 중" />
              </p>
            )}
            {myIslands.isError && <p className={styles.error}>{errorMessage(myIslands.error)}</p>}
            {selected && (
              <div className={styles.columns}>
                <MembersSection key={selected.islandId} island={selected} onReport={setReporting} />
                {selected.role === 'OWNER' && (
                  <div className={styles.side}>
                    {inOtherIsland ? (
                      <p className={styles.note}>
                        다른 섬에 들어가 있는 동안에는 내 섬으로 초대할 수 없어요.
                      </p>
                    ) : (
                      <InviteSection islandId={selected.islandId} />
                    )}
                  </div>
                )}
              </div>
            )}
          </div>
        </div>
      </div>
      {/* 바탕 안에 두면 신고 창을 누른 것이 바탕까지 올라가 섬 관리 창도 닫힌다. */}
      {reporting && (
        <ReportDialog
          target={{ type: 'USER', id: reporting.userId, label: reporting.nickname }}
          onClose={() => setReporting(null)}
        />
      )}
    </>
  )
}

// ---------------------------------------------------------------- 섬 사람들

function MembersSection({
  island,
  onReport,
}: {
  island: MyIsland
  onReport: (member: IslandMember) => void
}) {
  const titleId = useId()
  const myUserId = useMe().data?.id
  const detail = useIsland(island.islandId)
  const leave = useLeaveIsland()
  const kick = useKickMember()
  const isOwner = island.role === 'OWNER'
  const members = detail.data?.members ?? []
  const emptySeats = detail.data ? Math.max(0, MAX_MEMBERS - members.length) : 0
  // 확인을 묻고 있는 일. 내보내기는 누구를 내보낼지까지 들고 있는다.
  const [confirming, setConfirming] = useState<
    { kind: 'leave' } | { kind: 'kick'; member: IslandMember } | null
  >(null)

  const onLeave = () => {
    setConfirming(null)
    leave.mutate(island.islandId)
  }
  const onKick = (member: IslandMember) => {
    setConfirming(null)
    kick.mutate({ islandId: island.islandId, userId: member.userId })
  }

  return (
    <section className={styles.section} aria-labelledby={titleId}>
      <div className={styles.sectionHeader}>
        <h3 id={titleId} className={styles.sectionTitle}>
          섬 사람들
        </h3>
        {detail.data && (
          <span className={styles.count}>
            {members.length} / {MAX_MEMBERS}명
          </span>
        )}
      </div>
      {detail.isPending && (
        <p className={styles.muted}>
          <HaruLoader label="불러오는 중" />
        </p>
      )}
      {detail.isError && <p className={styles.error}>{errorMessage(detail.error)}</p>}
      {detail.data && (
        <ul className={styles.seats}>
          {members.map((member) => (
            <li key={member.userId} className={styles.seat}>
              <Avatar userId={member.userId} nickname={member.nickname} />
              <span className={styles.seatName}>{member.nickname}</span>
              {member.role === 'OWNER' ? (
                <span className={styles.ownerTag}>섬장</span>
              ) : (
                !isOwner && <span className={styles.seatRole}>섬원</span>
              )}
              <div className={styles.seatActions}>
                {isOwner && member.role !== 'OWNER' && (
                  <button
                    type="button"
                    className={styles.seatAction}
                    disabled={kick.isPending}
                    onClick={() => setConfirming({ kind: 'kick', member })}
                    aria-label={`${member.nickname}님 내보내기`}
                  >
                    내보내기
                  </button>
                )}
                {/* 내 정보를 받기 전에는 누가 나인지 몰라 그리지 않는다. */}
                {myUserId !== undefined && member.userId !== myUserId && (
                  <button
                    type="button"
                    className={styles.seatAction}
                    onClick={() => onReport(member)}
                    aria-label={`${member.nickname}님 신고`}
                  >
                    신고
                  </button>
                )}
              </div>
            </li>
          ))}
          {Array.from({ length: emptySeats }, (_, index) => (
            <li key={`empty-${index}`} className={styles.seatEmpty}>
              빈 자리
            </li>
          ))}
        </ul>
      )}
      {confirming?.kind === 'kick' && (
        <ConfirmBar
          key={confirming.member.userId}
          message={`${confirming.member.nickname}님을 섬에서 내보낼까요? 다시 들어오려면 초대를 받아야 해요.`}
          confirmLabel="내보내기"
          onConfirm={() => onKick(confirming.member)}
          onCancel={() => setConfirming(null)}
        />
      )}
      {kick.isError && <p className={styles.error}>{errorMessage(kick.error)}</p>}
      {!isOwner && (
        <>
          {confirming?.kind === 'leave' ? (
            <ConfirmBar
              message={`${island.name}에서 나갈까요? 다시 들어가려면 초대를 받아야 해요.`}
              confirmLabel="나가기"
              onConfirm={onLeave}
              onCancel={() => setConfirming(null)}
            />
          ) : (
            <button
              type="button"
              className={styles.leaveButton}
              disabled={leave.isPending}
              onClick={() => setConfirming({ kind: 'leave' })}
            >
              이 섬에서 나가기
            </button>
          )}
          {leave.isError && <p className={styles.error}>{errorMessage(leave.error)}</p>}
        </>
      )}
    </section>
  )
}

function Avatar({
  userId,
  nickname,
  small = false,
}: {
  userId: number
  nickname: string
  small?: boolean
}) {
  return (
    <span
      className={small ? styles.avatarSmall : styles.avatar}
      style={avatarStyle(userId)}
      aria-hidden="true"
    >
      {initial(nickname)}
    </span>
  )
}

// ---------------------------------------------------------------- 초대

function InviteSection({ islandId }: { islandId: number }) {
  const titleId = useId()
  const sent = useSentInvites(islandId, true)
  const send = useSendInvite()
  const cancel = useCancelInvite()
  const [nickname, setNickname] = useState('')
  const pending = sent.data?.items ?? []

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const value = nickname.trim()
    if (!value) return
    send.mutate({ islandId, nickname: value }, { onSuccess: () => setNickname('') })
  }

  return (
    <>
      <section className={styles.section} aria-labelledby={titleId}>
        <h3 id={titleId} className={styles.sectionTitle}>
          친구 초대
        </h3>
        <form className={styles.form} onSubmit={onSubmit}>
          <input
            className={styles.input}
            value={nickname}
            onChange={(event) => setNickname(event.target.value)}
            placeholder="친구 닉네임"
            aria-label="초대할 사람의 닉네임"
            maxLength={30}
          />
          <button
            type="submit"
            className={styles.primaryButton}
            disabled={send.isPending || nickname.trim() === ''}
          >
            초대 보내기
          </button>
        </form>
        {send.isError && <p className={styles.error}>{errorMessage(send.error)}</p>}
        {send.isSuccess && (
          <p className={styles.success}>{send.data.nickname}님에게 초대를 보냈어요.</p>
        )}

        {pending.length > 0 && (
          <div>
            <p className={styles.label}>답을 기다리는 초대</p>
            <ul className={styles.list} aria-label="보낸 초대">
              {pending.map((invite) => (
                <li key={invite.inviteId} className={styles.row}>
                  <Avatar userId={invite.userId} nickname={invite.nickname} small />
                  <span className={styles.rowMain}>
                    <span className={styles.rowTitle}>{invite.nickname}</span>
                    <span className={styles.rowSub}>{formatDate(invite.expiresAt)}까지</span>
                  </span>
                  <button
                    type="button"
                    className={styles.quietButton}
                    disabled={cancel.isPending}
                    onClick={() => cancel.mutate({ islandId, inviteId: invite.inviteId })}
                  >
                    취소
                  </button>
                </li>
              ))}
            </ul>
          </div>
        )}
        {cancel.isError && <p className={styles.error}>{errorMessage(cancel.error)}</p>}
      </section>

      <InviteLinkSection islandId={islandId} hasLink={sent.data?.inviteLink ?? null} />
    </>
  )
}

function InviteLinkSection({
  islandId,
  hasLink,
}: {
  islandId: number
  hasLink: { expiresAt: string } | null
}) {
  const titleId = useId()
  const create = useCreateInviteLink()
  const revoke = useRevokeInviteLink()
  // 토큰 원문은 만든 응답에서만 볼 수 있어서, 이 모달이 열려 있는 동안만 들고 있는다.
  const [created, setCreated] = useState<CreatedInviteLink | null>(null)
  const linkInputRef = useRef<HTMLInputElement>(null)
  const [copyResult, setCopyResult] = useState<'copied' | 'failed' | null>(null)
  // 확인을 묻고 있는 일. 처음 만들 때는 사라지는 것이 없어 묻지 않는다.
  const [confirming, setConfirming] = useState<'recreate' | 'revoke' | null>(null)

  const onCreate = () => {
    setConfirming(null)
    create.mutate(islandId, {
      onSuccess: (link) => {
        setCreated(link)
        setCopyResult(null)
      },
    })
  }
  const onRevoke = () => {
    setConfirming(null)
    revoke.mutate(islandId, { onSuccess: () => setCreated(null) })
  }
  const onCopy = async () => {
    if (!created) return
    try {
      await navigator.clipboard.writeText(inviteLinkUrl(created.token))
      setCopyResult('copied')
    } catch {
      // 브라우저가 클립보드 권한을 막았으면 입력칸을 선택해 옛 방식으로 복사한다.
      // 그것도 안 되면 선택된 채로 두고 Ctrl+C를 안내한다.
      linkInputRef.current?.focus()
      linkInputRef.current?.select()
      setCopyResult(document.execCommand('copy') ? 'copied' : 'failed')
    }
  }
  const visible = created && hasLink ? created : null

  return (
    <section className={styles.section} aria-labelledby={titleId}>
      <h3 id={titleId} className={styles.sectionTitle}>
        초대 링크
      </h3>
      <div className={styles.linkBox}>
        {visible ? (
          <div className={styles.form}>
            <input
              ref={linkInputRef}
              className={styles.linkInput}
              readOnly
              value={inviteLinkUrl(visible.token)}
              aria-label="초대 링크"
              onFocus={(event) => event.target.select()}
            />
            <button type="button" className={styles.primaryButton} onClick={() => void onCopy()}>
              {copyResult === 'copied' ? '복사했어요' : '복사'}
            </button>
          </div>
        ) : hasLink ? (
          <>
            <p className={styles.linkStatus}>
              <span className={styles.dot} aria-hidden="true" />
              {formatDate(hasLink.expiresAt)}까지 쓸 수 있는 링크가 있어요
            </p>
            <p className={styles.muted}>
              주소는 만들 때만 보여요. 다시 보내려면 새로 만들어 주세요.
            </p>
          </>
        ) : (
          <p className={styles.muted}>
            메신저로 보내면 받은 사람이 로그인한 뒤 수락해서 들어와요. 7일 동안 쓸 수 있어요.
          </p>
        )}
        {visible && copyResult === 'failed' && (
          <p className={styles.error} role="alert">
            복사하지 못했어요. 주소를 선택해 두었으니 Ctrl+C로 복사해 주세요.
          </p>
        )}
        {confirming === 'recreate' ? (
          <ConfirmBar
            message="새 링크를 만들면 지금 링크는 바로 쓸 수 없어요. 만들까요?"
            confirmLabel="새로 만들기"
            onConfirm={onCreate}
            onCancel={() => setConfirming(null)}
          />
        ) : confirming === 'revoke' ? (
          <ConfirmBar
            message="링크를 없앨까요? 이미 보낸 링크로는 들어올 수 없게 돼요."
            confirmLabel="없애기"
            onConfirm={onRevoke}
            onCancel={() => setConfirming(null)}
          />
        ) : (
          <div className={styles.buttonRow}>
            <button
              type="button"
              className={hasLink ? styles.secondaryButton : styles.primaryButton}
              disabled={create.isPending}
              onClick={hasLink ? () => setConfirming('recreate') : onCreate}
            >
              {hasLink ? '새 링크 만들기' : '링크 만들기'}
            </button>
            {hasLink && (
              <button
                type="button"
                className={styles.quietButton}
                disabled={revoke.isPending}
                onClick={() => setConfirming('revoke')}
              >
                링크 없애기
              </button>
            )}
          </div>
        )}
      </div>
      {create.isError && <p className={styles.error}>{errorMessage(create.error)}</p>}
      {revoke.isError && <p className={styles.error}>{errorMessage(revoke.error)}</p>}
    </section>
  )
}

// ---------------------------------------------------------------- 받은 초대

/**
 * 받은 초대가 있을 때만 본문 맨 위에 띠로 보여 준다.
 *
 * [차단]은 확인 줄로 한 번 더 묻고, 거절과 함께 그 섬의 초대를 하루 동안 받지 않는다 (specs/island.md 초대 차단).
 */
function ReceivedInvites() {
  const received = useReceivedInvites()
  const accept = useAcceptInvite()
  const decline = useDeclineInvite()
  const block = useBlockInvite()
  const myIslands = useMyIslands()
  // [차단]을 눌러 확인을 묻는 초대
  const [blocking, setBlocking] = useState<ReceivedInvite | null>(null)
  // 차단을 마친 섬 이름. 목록에서 사라진 뒤에도 무엇을 했는지 알려 준다.
  const [blockedName, setBlockedName] = useState<string | null>(null)
  const invites = received.data ?? []
  const busy = accept.isPending || decline.isPending || block.isPending

  const onBlock = (invite: ReceivedInvite) => {
    setBlocking(null)
    block.mutate(invite.inviteId, { onSuccess: () => setBlockedName(invite.islandName) })
  }
  // 수락한 섬에서 그 뒤 나가거나 내보내지면 "들어갔어요"를 지운다.
  const joined =
    accept.isSuccess &&
    (myIslands.data ?? []).some((island) => island.islandId === accept.data.islandId)
      ? accept.data
      : null

  if (
    invites.length === 0 &&
    !joined &&
    !blockedName &&
    !accept.isError &&
    !decline.isError &&
    !block.isError
  ) {
    return null
  }

  return (
    <section className={styles.received} aria-label="받은 초대">
      {invites.length > 0 && (
        <>
          <p className={styles.label}>받은 초대 {invites.length}건</p>
          <ul className={styles.list}>
            {invites.map((invite) => (
              <li key={invite.inviteId} className={styles.row}>
                <span className={styles.rowMain}>
                  <span className={styles.rowTitle}>{invite.islandName}</span>
                  <span className={styles.rowSub}>
                    {invite.inviterNickname}님의 초대 · {invite.memberCount}/{MAX_MEMBERS}명 ·{' '}
                    {formatDate(invite.expiresAt)}까지
                  </span>
                </span>
                <span className={styles.rowActions}>
                  <button
                    type="button"
                    className={styles.quietButton}
                    disabled={busy}
                    aria-label={`${invite.islandName} 초대 차단`}
                    onClick={() => setBlocking(invite)}
                  >
                    차단
                  </button>
                  <button
                    type="button"
                    className={styles.secondaryButton}
                    disabled={busy}
                    onClick={() => decline.mutate(invite.inviteId)}
                  >
                    거절
                  </button>
                  <button
                    type="button"
                    className={styles.primaryButton}
                    disabled={busy}
                    onClick={() => accept.mutate(invite.inviteId)}
                  >
                    수락
                  </button>
                </span>
              </li>
            ))}
          </ul>
          {blocking && (
            <ConfirmBar
              key={blocking.inviteId}
              message={`${blocking.islandName} 초대를 거절하고, 하루 동안 이 섬의 초대를 받지 않을까요?`}
              confirmLabel="차단"
              onConfirm={() => onBlock(blocking)}
              onCancel={() => setBlocking(null)}
            />
          )}
        </>
      )}
      {joined && <p className={styles.success}>{joined.name}에 들어갔어요.</p>}
      {blockedName && <p className={styles.success}>{blockedName} 초대는 하루 동안 받지 않아요.</p>}
      {accept.isError && <p className={styles.error}>{errorMessage(accept.error)}</p>}
      {decline.isError && <p className={styles.error}>{errorMessage(decline.error)}</p>}
      {block.isError && <p className={styles.error}>{errorMessage(block.error)}</p>}
    </section>
  )
}
