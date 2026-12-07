import { useEffect, useId, useState, type FormEvent } from 'react'
import { MAX_MEMBERS, inviteLinkUrl, type CreatedInviteLink, type MyIsland } from './api'
import { avatarColor, errorMessage, formatDate, initial } from './format'
import {
  useAcceptInvite,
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
 * 섬 관리 모달 (specs/island.md): 내 섬 목록, 멤버와 나가기·내보내기, 닉네임 초대, 초대 링크, 받은 초대.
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

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  return (
    <div className={styles.backdrop} onClick={onClose}>
      <div
        className={styles.panel}
        role="dialog"
        aria-modal="true"
        aria-labelledby={headingId}
        onClick={(event) => event.stopPropagation()}
      >
        <div className={styles.header}>
          <div className={styles.headerTop}>
            <h2 id={headingId} className={styles.title}>
              🏝️ 섬 관리
            </h2>
            <button
              type="button"
              className={styles.closeButton}
              onClick={onClose}
              aria-label="닫기"
            >
              ✕
            </button>
          </div>
          {islands.length > 1 && (
            <div className={styles.tabs} role="tablist" aria-label="내가 속한 섬">
              {islands.map((island) => (
                <button
                  key={island.islandId}
                  type="button"
                  role="tab"
                  aria-selected={island.islandId === selected?.islandId}
                  className={island.islandId === selected?.islandId ? styles.tabActive : styles.tab}
                  onClick={() => setSelectedId(island.islandId)}
                >
                  {island.role === 'OWNER' ? '내 섬' : island.name}
                </button>
              ))}
            </div>
          )}
        </div>

        <div className={styles.body}>
          {myIslands.isPending && <p className={styles.empty}>불러오는 중…</p>}
          {myIslands.isError && <p className={styles.error}>{errorMessage(myIslands.error)}</p>}
          {selected && <MembersCard key={selected.islandId} island={selected} />}
          {selected?.role === 'OWNER' &&
            (inOtherIsland ? (
              <p className={styles.empty}>
                다른 섬에 들어가 있는 동안에는 내 섬으로 초대할 수 없어요.
              </p>
            ) : (
              <InviteCard islandId={selected.islandId} />
            ))}
          <ReceivedCard />
        </div>
      </div>
    </div>
  )
}

function MembersCard({ island }: { island: MyIsland }) {
  const detail = useIsland(island.islandId)
  const leave = useLeaveIsland()
  const kick = useKickMember()
  const isOwner = island.role === 'OWNER'
  const members = detail.data?.members ?? []

  const onLeave = () => {
    if (window.confirm(`${island.name}에서 나갈까요? 다시 들어가려면 초대를 받아야 해요.`)) {
      leave.mutate(island.islandId)
    }
  }
  const onKick = (userId: number, nickname: string) => {
    if (window.confirm(`${nickname}님을 섬에서 내보낼까요?`)) {
      kick.mutate({ islandId: island.islandId, userId })
    }
  }

  return (
    <section className={styles.card}>
      <div className={styles.cardHeader}>
        <h3 className={styles.cardTitle}>{detail.data?.name ?? island.name}</h3>
        <span className={styles.count}>
          {members.length} / {MAX_MEMBERS}명
        </span>
      </div>
      <div className={styles.meter} aria-hidden="true">
        <div
          className={styles.meterFill}
          style={{ width: `${(members.length / MAX_MEMBERS) * 100}%` }}
        />
      </div>
      {detail.isError && <p className={styles.error}>{errorMessage(detail.error)}</p>}
      <ul className={styles.list} aria-label="섬 멤버">
        {members.map((member) => (
          <li key={member.userId} className={styles.row}>
            <span
              className={styles.avatar}
              style={{ background: avatarColor(member.userId) }}
              aria-hidden="true"
            >
              {initial(member.nickname)}
            </span>
            <span className={styles.rowMain}>
              <span className={styles.rowTitle}>
                {member.nickname}
                {member.role === 'OWNER' && <span className={styles.ownerBadge}>👑 섬장</span>}
              </span>
            </span>
            {isOwner && member.role === 'MEMBER' && (
              <button
                type="button"
                className={styles.ghostButton}
                disabled={kick.isPending}
                onClick={() => onKick(member.userId, member.nickname)}
              >
                내보내기
              </button>
            )}
          </li>
        ))}
      </ul>
      {kick.isError && <p className={styles.error}>{errorMessage(kick.error)}</p>}
      {!isOwner && (
        <>
          <button
            type="button"
            className={`${styles.dangerButton} ${styles.wide}`}
            disabled={leave.isPending}
            onClick={onLeave}
          >
            이 섬에서 나가기
          </button>
          {leave.isError && <p className={styles.error}>{errorMessage(leave.error)}</p>}
        </>
      )}
    </section>
  )
}

function InviteCard({ islandId }: { islandId: number }) {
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
    <section className={styles.card}>
      <h3 className={styles.cardTitle}>친구 초대</h3>
      <form className={styles.form} onSubmit={onSubmit}>
        <input
          className={styles.input}
          value={nickname}
          onChange={(event) => setNickname(event.target.value)}
          placeholder="닉네임으로 초대"
          aria-label="초대할 사람의 닉네임"
          maxLength={30}
        />
        <button
          type="submit"
          className={styles.primaryButton}
          disabled={send.isPending || nickname.trim() === ''}
        >
          초대
        </button>
      </form>
      {send.isError && <p className={styles.error}>{errorMessage(send.error)}</p>}
      {send.isSuccess && (
        <p className={styles.success}>{send.data.nickname}님에게 초대를 보냈어요.</p>
      )}

      {pending.length > 0 && (
        <>
          <h4 className={styles.subTitle}>수락을 기다리는 초대</h4>
          <ul className={styles.list} aria-label="보낸 초대">
            {pending.map((invite) => (
              <li key={invite.inviteId} className={styles.row}>
                <span
                  className={styles.avatar}
                  style={{ background: avatarColor(invite.userId) }}
                  aria-hidden="true"
                >
                  {initial(invite.nickname)}
                </span>
                <span className={styles.rowMain}>
                  <span className={styles.rowTitle}>{invite.nickname}</span>
                  <span className={styles.rowSub}>{formatDate(invite.expiresAt)}까지</span>
                </span>
                <button
                  type="button"
                  className={styles.ghostButton}
                  disabled={cancel.isPending}
                  onClick={() => cancel.mutate({ islandId, inviteId: invite.inviteId })}
                >
                  취소
                </button>
              </li>
            ))}
          </ul>
        </>
      )}
      {cancel.isError && <p className={styles.error}>{errorMessage(cancel.error)}</p>}

      <div className={styles.divider} />
      <InviteLinkBox islandId={islandId} hasLink={sent.data?.inviteLink ?? null} />
    </section>
  )
}

function InviteLinkBox({
  islandId,
  hasLink,
}: {
  islandId: number
  hasLink: { expiresAt: string } | null
}) {
  const create = useCreateInviteLink()
  const revoke = useRevokeInviteLink()
  // 토큰 원문은 만든 응답에서만 볼 수 있어서, 이 모달이 열려 있는 동안만 들고 있는다.
  const [created, setCreated] = useState<CreatedInviteLink | null>(null)
  const [copied, setCopied] = useState(false)

  const onCreate = () => {
    if (hasLink && !window.confirm('새 링크를 만들면 지금 링크는 바로 쓸 수 없어요. 만들까요?')) {
      return
    }
    create.mutate(islandId, {
      onSuccess: (link) => {
        setCreated(link)
        setCopied(false)
      },
    })
  }
  const onRevoke = () => {
    if (!window.confirm('링크를 없앨까요? 이미 보낸 링크로는 들어올 수 없게 돼요.')) return
    revoke.mutate(islandId, { onSuccess: () => setCreated(null) })
  }
  const onCopy = async () => {
    if (!created) return
    try {
      await navigator.clipboard.writeText(inviteLinkUrl(created.token))
      setCopied(true)
    } catch {
      // 클립보드를 못 쓰는 환경이면 입력칸에서 직접 복사한다.
    }
  }
  const visible = created && hasLink ? created : null

  return (
    <>
      <div>
        <h4 className={styles.subTitle}>초대 링크</h4>
        <p className={styles.muted}>
          메신저로 보내면 받은 사람이 로그인한 뒤 수락해서 들어와요. 7일 동안 쓸 수 있어요.
        </p>
      </div>
      {visible && (
        <div className={styles.form}>
          <input
            className={styles.linkInput}
            readOnly
            value={inviteLinkUrl(visible.token)}
            aria-label="초대 링크"
            onFocus={(event) => event.target.select()}
          />
          <button type="button" className={styles.primaryButton} onClick={() => void onCopy()}>
            {copied ? '복사됨 ✓' : '복사'}
          </button>
        </div>
      )}
      {hasLink && !visible && (
        <p className={styles.empty}>
          {formatDate(hasLink.expiresAt)}까지 쓸 수 있는 링크가 있어요.
          <br />
          주소는 만들 때만 볼 수 있어서, 다시 보내려면 새로 만들어 주세요.
        </p>
      )}
      <div className={styles.buttonRow}>
        <button
          type="button"
          className={hasLink ? styles.secondaryButton : styles.primaryButton}
          disabled={create.isPending}
          onClick={onCreate}
        >
          {hasLink ? '새 링크 만들기' : '🔗 링크 만들기'}
        </button>
        {hasLink && (
          <button
            type="button"
            className={styles.dangerButton}
            disabled={revoke.isPending}
            onClick={onRevoke}
          >
            링크 없애기
          </button>
        )}
      </div>
      {create.isError && <p className={styles.error}>{errorMessage(create.error)}</p>}
      {revoke.isError && <p className={styles.error}>{errorMessage(revoke.error)}</p>}
    </>
  )
}

function ReceivedCard() {
  const received = useReceivedInvites()
  const accept = useAcceptInvite()
  const decline = useDeclineInvite()
  const invites = received.data ?? []
  const busy = accept.isPending || decline.isPending

  return (
    <section className={styles.card}>
      <div className={styles.cardHeader}>
        <h3 className={styles.cardTitle}>받은 초대</h3>
        {invites.length > 0 && <span className={styles.count}>{invites.length}건</span>}
      </div>
      {invites.length === 0 && <p className={styles.empty}>받은 초대가 없어요.</p>}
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
      {accept.isSuccess && <p className={styles.success}>{accept.data.name}에 들어갔어요.</p>}
      {accept.isError && <p className={styles.error}>{errorMessage(accept.error)}</p>}
      {decline.isError && <p className={styles.error}>{errorMessage(decline.error)}</p>}
    </section>
  )
}
