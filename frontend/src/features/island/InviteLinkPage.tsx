import { Link, useNavigate, useParams } from 'react-router'
import { getHttpStatus } from '@/shared/api'
import { MAX_MEMBERS } from './api'
import { errorMessage, formatDate } from './format'
import { useAcceptInviteLink, useInviteLink } from './queries'
import styles from './IslandModal.module.css'

/** 로그인·가입을 거치는 동안 토큰을 잃지 않게 잠깐 보관하는 자리 (specs/island.md "초대 링크 주의점"). */
export const PENDING_INVITE_TOKEN_KEY = 'haru.pendingInviteToken'

/**
 * 초대 링크 화면 (`/invite/:token`). 섬 이름·섬장·인원을 보여 주고, 로그인한 사람이 [수락]을 눌러야 들어간다.
 * 주소는 app/router.tsx에 붙인다.
 */
export function InviteLinkPage() {
  const { token = '' } = useParams()
  return <InviteLinkView token={token} />
}

/** 토큰을 받아 그리는 본체. 개발 화면에서도 쓴다. */
export function InviteLinkView({ token }: { token: string }) {
  const navigate = useNavigate()
  const info = useInviteLink(token)
  const accept = useAcceptInviteLink()
  const status = getHttpStatus(info.error)

  if (status === 401) {
    rememberToken(token)
    return (
      <main className={styles.page}>
        <h1 className={styles.title}>섬 초대</h1>
        <p>초대를 받으려면 먼저 로그인해 주세요. 로그인하면 이 화면으로 다시 돌아와요.</p>
        <Link to="/">로그인하러 가기</Link>
      </main>
    )
  }

  const onAccept = () => {
    accept.mutate(token, {
      onSuccess: () => {
        forgetToken()
        void navigate('/')
      },
    })
  }

  return (
    <main className={styles.page}>
      <h1 className={styles.title}>섬 초대</h1>
      {info.isPending && <p className={styles.muted}>불러오는 중…</p>}
      {info.isError && (
        <>
          <p className={styles.error}>
            {status === 410 ? '유효하지 않은 초대 링크입니다.' : errorMessage(info.error)}
          </p>
          <Link to="/">처음 화면으로</Link>
        </>
      )}
      {info.data && (
        <>
          <p>
            <strong>{info.data.ownerNickname}</strong>님이 <strong>{info.data.islandName}</strong>에
            초대했어요.
          </p>
          <p className={styles.muted}>
            지금 {info.data.memberCount}/{MAX_MEMBERS}명 · {formatDate(info.data.expiresAt)}까지
          </p>
          <div className={styles.rowActions}>
            <button type="button" disabled={accept.isPending} onClick={onAccept}>
              수락하고 들어가기
            </button>
            <Link to="/">다음에 할게요</Link>
          </div>
          {accept.isError && <p className={styles.error}>{errorMessage(accept.error)}</p>}
        </>
      )}
    </main>
  )
}

function rememberToken(token: string) {
  try {
    sessionStorage.setItem(PENDING_INVITE_TOKEN_KEY, token)
  } catch {
    // 저장소를 못 쓰면 로그인 뒤 링크를 다시 열어야 한다.
  }
}

function forgetToken() {
  try {
    sessionStorage.removeItem(PENDING_INVITE_TOKEN_KEY)
  } catch {
    // 지우지 못해도 다음 수락 때 410으로 끝난다.
  }
}
