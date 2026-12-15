import { useEffect, type ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router'
import { getApiError, getHttpStatus } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import { useAdminMe } from './queries'
import { adminSections, findSection, type AdminSection } from './sections'
import styles from './AdminPage.module.css'

type Props = {
  /**
   * 개발 화면(/dev/admin)에서만 true. 프론트 로그인(토큰 붙이기)이 생기기 전에 화면 틀을 보려고 권한 확인을 건너뛴다.
   * 건너뛰어도 관리자 API는 서버가 ADMIN만 받는다.
   */
  skipAuthCheck?: boolean
  paymentsPreview?: ReactNode
}

/**
 * 관리자 화면 (/admin). 메뉴는 주소의 ?menu= 로 바꾼다: 새로고침·북마크해도 같은 화면이 열리고, 라우터에는 /admin 한 줄만 붙이면 된다.
 * ADMIN이 아니면 메뉴를 그리지 않는다. 메뉴를 숨기는 것은 편의이고 권한 판단은 서버가 한다 (specs/admin.md).
 */
export function AdminPage({ skipAuthCheck = false, paymentsPreview }: Props) {
  const me = useAdminMe(!skipAuthCheck)

  if (skipAuthCheck) {
    return <AdminLayout nickname="개발 화면 (권한 확인 생략)" paymentsPreview={paymentsPreview} />
  }
  if (me.isPending) {
    return (
      <main className={styles.notice}>
        <HaruLoader size="page" label="권한을 확인하는 중" />
      </main>
    )
  }
  if (me.isError) {
    const status = getHttpStatus(me.error)
    if (status === 401) {
      return (
        <Notice title="로그인이 필요해요" text="관리자 계정으로 로그인한 뒤 다시 열어 주세요." />
      )
    }
    // 정지된 계정은 새로고침해도 같으므로, 서버가 준 안내(정지 기한 포함)를 그대로 보여 준다 (specs/auth.md).
    const apiError = getApiError(me.error)
    if (apiError?.code === 'ACCOUNT_SUSPENDED') {
      return <Notice title="정지된 계정이에요" text={apiError.message} />
    }
    return <Notice title="내 정보를 불러오지 못했어요" text="잠시 뒤 새로고침해 주세요." />
  }
  if (me.data.role !== 'ADMIN') {
    return (
      <Notice
        title="관리자만 들어올 수 있어요"
        text="일반 회원 계정으로는 이 화면을 쓸 수 없어요."
      />
    )
  }
  return <AdminLayout nickname={me.data.nickname ?? '관리자'} />
}

const GROUP_ORDER: AdminSection['group'][] = ['운영', '신고·채팅', '문의·공지', '결제', 'AI']

function AdminLayout({
  nickname,
  paymentsPreview,
}: {
  nickname: string
  paymentsPreview?: ReactNode
}) {
  const [searchParams] = useSearchParams()
  const current = findSection(searchParams.get('menu'))

  useEffect(() => {
    const before = document.title
    document.title = `${current.label} · 하루섬 관리자`
    // 관리자 화면을 떠나면(뒤로 가기로 섬에 감) 탭 제목을 되돌린다.
    return () => {
      document.title = before
    }
  }, [current.label])

  return (
    <div className={styles.shell}>
      <header className={styles.topbar}>
        <span className={styles.brand}>하루섬 관리자</span>
        <span className={styles.me}>
          {nickname}
          <Link to="/" className={styles.homeLink}>
            섬으로
          </Link>
        </span>
      </header>

      <nav className={styles.nav} aria-label="관리자 메뉴">
        {GROUP_ORDER.map((group) => {
          const items = adminSections.filter((section) => section.group === group)
          if (items.length === 0) return null
          return (
            <div key={group} className={styles.navGroup}>
              <span className={styles.navGroupLabel}>{group}</span>
              <ul className={styles.navList}>
                {items.map((section) => (
                  <li key={section.key}>
                    <Link
                      to={`?menu=${section.key}`}
                      className={
                        section.key === current.key ? styles.navLinkActive : styles.navLink
                      }
                      aria-current={section.key === current.key ? 'page' : undefined}
                    >
                      {section.label}
                      {section.priority > 1 && (
                        <span className={styles.navBadge}>{section.priority}순위</span>
                      )}
                    </Link>
                  </li>
                ))}
              </ul>
            </div>
          )
        })}
      </nav>

      <main className={styles.main}>
        {current.key === 'payments' && paymentsPreview ? paymentsPreview : current.element}
      </main>
    </div>
  )
}

function Notice({ title, text }: { title: string; text?: string }) {
  return (
    <main className={styles.notice}>
      <h1 className={styles.noticeTitle}>{title}</h1>
      {text && <p className={styles.noticeText}>{text}</p>}
      <Link to="/" className={styles.noticeLink}>
        첫 화면으로
      </Link>
    </main>
  )
}
