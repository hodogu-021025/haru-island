import { useEffect, useId, useState, type FormEvent } from 'react'
import { errorMessage, formatDate } from './format'
import { MAX_MEMBERS, inviteLinkUrl, type CreatedInviteLink, type MyIsland } from './api'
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
  // 고른 섬에서 나갔거나 내보내졌으면 내 섬(목록의 첫 번째)을 보여 준다.
  const selected =
    islands.find((island) => island.islandId === selectedId) ??
    islands.find((island) => island.role === 'OWNER') ??
    null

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
          <h2 id={headingId} className={styles.title}>
            섬 관리
          </h2>
          <button type="button" onClick={onClose}>
            닫기
          </button>
        </div>

        {myIslands.isPending && <p className={styles.muted}>불러오는 중…</p>}
        {myIslands.isError && <p className={styles.error}>{errorMessage(myIslands.error)}</p>}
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
                {island.name}
                {island.role === 'OWNER' ? ' (내 섬)' : ''}
              </button>
            ))}
          </div>
        )}

        {selected && <MembersSection island={selected} />}
        {selected?.role === 'OWNER' && <InviteSection islandId={selected.islandId} />}
        <ReceivedSection />
      </div>
    </div>
  )
}

function MembersSection({ island }: { island: MyIsland }) {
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
    <section className={styles.section}>
      <h3 className={styles.sectionTitle}>
        {island.name} 멤버 ({members.length}/{MAX_MEMBERS})
      </h3>
      {detail.isError && <p className={styles.error}>{errorMessage(detail.error)}</p>}
      <ul className={styles.list}>
        {members.map((member) => (
          <li key={member.userId} className={styles.row}>
            <span>
              {member.nickname}{' '}
              {member.role === 'OWNER' && <span className={styles.badge}>섬장</span>}
            </span>
            {isOwner && member.role === 'MEMBER' && (
              <button
                type="button"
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
        <div>
          <button type="button" disabled={leave.isPending} onClick={onLeave}>
            이 섬에서 나가기
          </button>
          {leave.isError && <p className={styles.error}>{errorMessage(leave.error)}</p>}
        </div>
      )}
    </section>
  )
}

function InviteSection({ islandId }: { islandId: number }) {
  const sent = useSentInvites(islandId, true)
  const send = useSendInvite()
  const cancel = useCancelInvite()
  const [nickname, setNickname] = useState('')

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const value = nickname.trim()
    if (!value) return
    send.mutate({ islandId, nickname: value }, { onSuccess: () => setNickname('') })
  }

  return (
    <section className={styles.section}>
      <h3 className={styles.sectionTitle}>초대하기</h3>
      <form className={styles.form} onSubmit={onSubmit}>
        <input
          value={nickname}
          onChange={(event) => setNickname(event.target.value)}
          placeholder="초대할 사람의 닉네임"
          aria-label="초대할 사람의 닉네임"
          maxLength={30}
        />
        <button type="submit" disabled={send.isPending || nickname.trim() === ''}>
          초대
        </button>
      </form>
      {send.isError && <p className={styles.error}>{errorMessage(send.error)}</p>}
      {send.isSuccess && (
        <p className={styles.muted}>{send.data.nickname}님에게 초대를 보냈어요.</p>
      )}

      {(sent.data?.items.length ?? 0) > 0 && (
        <ul className={styles.list} aria-label="보낸 초대">
          {sent.data?.items.map((invite) => (
            <li key={invite.inviteId} className={styles.row}>
              <span>
                {invite.nickname}{' '}
                <span className={styles.muted}>~{formatDate(invite.expiresAt)}까지</span>
              </span>
              <button
                type="button"
                disabled={cancel.isPending}
                onClick={() => cancel.mutate({ islandId, inviteId: invite.inviteId })}
              >
                취소
              </button>
            </li>
          ))}
        </ul>
      )}
      {cancel.isError && <p className={styles.error}>{errorMessage(cancel.error)}</p>}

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
    <div className={styles.section}>
      <h4 className={styles.sectionTitle}>초대 링크</h4>
      <p className={styles.muted}>
        링크를 받은 사람이 로그인한 뒤 수락하면 들어와요. 7일 동안 쓸 수 있어요.
      </p>
      {visible && (
        <div className={styles.linkBox}>
          <input readOnly value={inviteLinkUrl(visible.token)} aria-label="초대 링크" />
          <button type="button" onClick={() => void onCopy()}>
            {copied ? '복사됨' : '복사'}
          </button>
        </div>
      )}
      {hasLink && !visible && (
        <p className={styles.muted}>
          {formatDate(hasLink.expiresAt)}까지 쓸 수 있는 링크가 있어요. 링크 주소는 만들 때만 볼 수
          있어서, 다시 보내려면 새로 만들어 주세요.
        </p>
      )}
      <div className={styles.rowActions}>
        <button type="button" disabled={create.isPending} onClick={onCreate}>
          {hasLink ? '새 링크 만들기' : '링크 만들기'}
        </button>
        {hasLink && (
          <button type="button" disabled={revoke.isPending} onClick={onRevoke}>
            링크 없애기
          </button>
        )}
      </div>
      {create.isError && <p className={styles.error}>{errorMessage(create.error)}</p>}
      {revoke.isError && <p className={styles.error}>{errorMessage(revoke.error)}</p>}
    </div>
  )
}

function ReceivedSection() {
  const received = useReceivedInvites()
  const accept = useAcceptInvite()
  const decline = useDeclineInvite()
  const invites = received.data ?? []
  const busy = accept.isPending || decline.isPending

  return (
    <section className={styles.section}>
      <h3 className={styles.sectionTitle}>받은 초대</h3>
      {invites.length === 0 && <p className={styles.muted}>받은 초대가 없어요.</p>}
      <ul className={styles.list}>
        {invites.map((invite) => (
          <li key={invite.inviteId} className={styles.row}>
            <span>
              {invite.inviterNickname}님의 {invite.islandName}{' '}
              <span className={styles.muted}>
                ({invite.memberCount}/{MAX_MEMBERS}명, ~{formatDate(invite.expiresAt)})
              </span>
            </span>
            <span className={styles.rowActions}>
              <button type="button" disabled={busy} onClick={() => accept.mutate(invite.inviteId)}>
                수락
              </button>
              <button type="button" disabled={busy} onClick={() => decline.mutate(invite.inviteId)}>
                거절
              </button>
            </span>
          </li>
        ))}
      </ul>
      {accept.isSuccess && <p className={styles.muted}>{accept.data.name}에 들어갔어요.</p>}
      {accept.isError && <p className={styles.error}>{errorMessage(accept.error)}</p>}
      {decline.isError && <p className={styles.error}>{errorMessage(decline.error)}</p>}
    </section>
  )
}
