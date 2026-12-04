import type { ReactElement } from 'react'
import { AdminDashboard } from './AdminDashboard'
import { SectionPlaceholder } from './SectionPlaceholder'

/**
 * 관리자 메뉴 목록 (specs/admin.md의 기능과 우선순위).
 *
 * 각 담당은 자기 화면 컴포넌트를 이 폴더에 만들고, 아래 목록의 element만 그 컴포넌트로 바꾼다.
 * key는 주소의 ?menu= 값이라 한 번 정하면 바꾸지 않는다 (북마크가 깨짐).
 */
export type AdminSection = {
  key: string
  label: string
  /** 메뉴 묶음. 같은 묶음끼리 모아서 보여 준다. */
  group: '운영' | '신고·채팅' | '문의·공지' | '결제' | 'AI'
  /** 담당 GitHub 아이디. 아직 화면이 없을 때 안내에 보여 준다. */
  owner: string
  priority: 1 | 2 | 3
  element: ReactElement
}

function placeholder(label: string, owner: string, description: string) {
  return <SectionPlaceholder title={label} owner={owner} description={description} />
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
    element: placeholder('회원', 'DOHYEON0330', '회원 검색·목록·상세, 정지·해제'),
  },
  {
    key: 'actions',
    label: '조치 이력',
    group: '운영',
    owner: 'DOHYEON0330',
    priority: 1,
    element: placeholder(
      '조치 이력',
      'DOHYEON0330',
      '관리자·종류·기간으로 거르는 조치 이력 (수정·삭제 없음)',
    ),
  },
  {
    key: 'reports',
    label: '신고',
    group: '신고·채팅',
    owner: 'weenybeeny03',
    priority: 1,
    element: placeholder(
      '신고',
      'weenybeeny03',
      '신고 목록(미처리 먼저), 기각·경고·정지 처리, 복사된 원문 확인',
    ),
  },
  {
    key: 'chat',
    label: '채팅 관리',
    group: '신고·채팅',
    owner: 'weenybeeny03',
    priority: 2,
    element: placeholder('채팅 관리', 'weenybeeny03', '메시지 가리기, 금칙어 등록·삭제'),
  },
  {
    key: 'inquiries',
    label: '문의',
    group: '문의·공지',
    owner: 'Leedong77',
    priority: 1,
    element: placeholder('문의', 'Leedong77', '문의 목록, 답변, 처리 상태'),
  },
  {
    key: 'notices',
    label: '공지사항',
    group: '문의·공지',
    owner: 'Leedong77',
    priority: 1,
    element: placeholder('공지사항', 'Leedong77', '공지 작성·수정·삭제, 상단 고정'),
  },
  {
    key: 'payments',
    label: '결제·재화',
    group: '결제',
    owner: 'Leedong77',
    priority: 2,
    element: placeholder(
      '결제·재화',
      'Leedong77',
      '결제 내역, 환불, 재화 지급·회수, 사용자별 재화 내역',
    ),
  },
  {
    key: 'ai-usage',
    label: 'AI 사용량',
    group: 'AI',
    owner: 'DOHYEON0330',
    priority: 2,
    element: placeholder(
      'AI 사용량',
      'DOHYEON0330',
      '오늘·최근 7일 호출 수, 결과별 건수, 무료 한도 대비 사용률, 실패 로그',
    ),
  },
]

export const DEFAULT_SECTION_KEY = 'dashboard'

export function findSection(key: string | null): AdminSection {
  const found = adminSections.find((section) => section.key === key)
  // 목록 맨 앞은 항상 대시보드다.
  return found ?? (adminSections[0] as AdminSection)
}
