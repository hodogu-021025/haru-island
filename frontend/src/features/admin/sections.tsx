import type { ReactElement } from 'react'
import { AdminChatManagement, AdminReports } from '@/features/chat'
import { AdminActions } from './AdminActions'
import { AdminAiUsage } from './AdminAiUsage'
import { AdminDashboard } from './AdminDashboard'
import { AdminInquiries } from './AdminInquiries'
import { AdminMembers } from './AdminMembers'
import { AdminNotices } from './AdminNotices'
import { AdminPayments } from './AdminPayments'
import { AdminSessions } from './AdminSessions'

/**
 * 관리자 메뉴 목록 (specs/admin.md의 기능과 우선순위).
 *
 * 새 메뉴는 화면 컴포넌트를 만든 뒤 아래 목록에 element로 붙인다. 다른 기능의 화면은 그 기능의 index.ts에서 가져온다.
 * key는 주소의 ?menu= 값이라 한 번 정하면 바꾸지 않는다 (북마크가 깨짐).
 */
export type AdminSection = {
  key: string
  label: string
  /** 메뉴 묶음. 같은 묶음끼리 모아서 보여 준다. */
  group: '운영' | '신고·채팅' | '문의·공지' | '결제' | 'AI'
  /** 담당 GitHub 아이디. 누가 고치는지 알려 주는 표시이고, 화면에는 보여 주지 않는다. */
  owner: string
  priority: 1 | 2 | 3
  element: ReactElement
}

export const adminSections: AdminSection[] = [
  {
    key: 'dashboard',
    label: '대시보드',
    group: '운영',
    owner: 'DOHYEON0330',
    priority: 1,
    element: <AdminDashboard />,
  },
  {
    key: 'members',
    label: '회원',
    group: '운영',
    owner: 'DOHYEON0330',
    priority: 1,
    element: <AdminMembers />,
  },
  {
    key: 'actions',
    label: '조치 이력',
    group: '운영',
    owner: 'DOHYEON0330',
    priority: 1,
    element: <AdminActions />,
  },
  {
    key: 'sessions',
    label: '접속 세션',
    group: '운영',
    owner: 'kpj9218',
    priority: 3,
    element: <AdminSessions />,
  },
  {
    key: 'reports',
    label: '신고',
    group: '신고·채팅',
    owner: 'weenybeeny03',
    priority: 1,
    element: <AdminReports />,
  },
  {
    key: 'chat',
    label: '채팅 관리',
    group: '신고·채팅',
    owner: 'weenybeeny03',
    priority: 2,
    element: <AdminChatManagement />,
  },
  {
    key: 'inquiries',
    label: '문의',
    group: '문의·공지',
    owner: 'Leedong77',
    priority: 1,
    element: <AdminInquiries />,
  },
  {
    key: 'notices',
    label: '공지사항',
    group: '문의·공지',
    owner: 'Leedong77',
    priority: 1,
    element: <AdminNotices />,
  },
  {
    key: 'payments',
    label: '결제·재화',
    group: '결제',
    owner: 'Leedong77',
    priority: 2,
    element: <AdminPayments />,
  },
  {
    key: 'ai-usage',
    label: 'AI 사용량',
    group: 'AI',
    owner: 'DOHYEON0330',
    priority: 2,
    element: <AdminAiUsage />,
  },
]

export function findSection(key: string | null): AdminSection {
  const found = adminSections.find((section) => section.key === key)
  // 목록 맨 앞은 항상 대시보드다.
  return found ?? (adminSections[0] as AdminSection)
}
