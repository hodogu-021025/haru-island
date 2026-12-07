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
  return (
    <div className={styles.pageWrap}>
      <InviteLinkView token={token} />
    </div>
  )
}

/** 토큰을 받아 그리는 카드. 개발 화면에서도 쓴다. */
export function InviteLinkView({ token }: { token: string }) {
  const navigate = useNavigate()
  const info = useInviteLink(token)
  const accept = useAcceptInviteLink()
  const status = getHttpStatus(info.error)

  if (status === 401) {
    rememberToken(token)
    return (
      <main className={styles.page}>
        <div className={styles.pageMarkQuiet} aria-hidden="true">
          🔑
        </div>
        <h1 className={styles.pageTitle}>로그인이 필요해요</h1>
        <p className={styles.pageText}>
          초대를 받으려면 먼저 로그인해 주세요.
          <br />
          로그인하면 이 화면으로 다시 돌아와요.
        </p>
        <div className={styles.pageActions}>
          <Link to="/" className={`${styles.primaryButton} ${styles.wide}`}>
            로그인하러 가기
          </Link>
        </div>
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
      {info.isPending && <p className={styles.muted}>초대를 확인하는 중…</p>}
      {info.isError && (
        <>
          <div className={styles.pageMarkQuiet} aria-hidden="true">
            🌫️
          </div>
          <h1 className={styles.pageTitle}>초대를 열 수 없어요</h1>
          <p className={styles.pageText}>
            {status === 410
              ? '만료됐거나 섬장이 없앤 링크예요. 섬장에게 새 링크를 받아 주세요.'
              : errorMessage(info.error)}
          </p>
          <div className={styles.pageActions}>
            <Link to="/" className={`${styles.secondaryButton} ${styles.wide}`}>
              처음 화면으로
            </Link>
          </div>
        </>
      )}
      {info.data && (
        <>
          <div className={styles.pageMark} aria-hidden="true">
            🏝️
          </div>
          <p className={styles.pageLabel}>섬 초대장</p>
          <h1 className={styles.pageTitle}>{info.data.islandName}</h1>
          <p className={styles.pageText}>{info.data.ownerNickname}님이 함께 지내자고 초대했어요.</p>
          <dl className={styles.pageFacts}>
            <div className={styles.fact}>
              <dt className={styles.factLabel}>지금 인원</dt>
              <dd className={styles.factValue}>
                {info.data.memberCount} / {MAX_MEMBERS}명
              </dd>
            </div>
            <div className={styles.fact}>
              <dt className={styles.factLabel}>초대 기한</dt>
              <dd className={styles.factValue}>{formatDate(info.data.expiresAt)}까지</dd>
            </div>
          </dl>
          <div className={styles.pageActions}>
            <button
              type="button"
              className={`${styles.primaryButton} ${styles.wide}`}
              disabled={accept.isPending}
              onClick={onAccept}
            >
              수락하고 들어가기
            </button>
            <Link to="/" className={styles.textLink}>
              다음에 할게요
            </Link>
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
