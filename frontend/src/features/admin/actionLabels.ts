import type { AdminActionType, AdminTargetType, Role, UserStatus } from './api'

/** 조치 종류의 화면 이름. 선택 목록도 이 순서로 보여 준다. */
export const ACTION_LABELS: Record<AdminActionType, string> = {
  SUSPEND: '정지',
  UNSUSPEND: '정지 해제',
  WARN: '경고',
  REPORT_DISMISS: '신고 기각',
  MESSAGE_BLIND: '메시지 가리기',
  BANNED_WORD_ADD: '금칙어 등록',
  BANNED_WORD_DELETE: '금칙어 삭제',
  NOTICE_CREATE: '공지 작성',
  NOTICE_UPDATE: '공지 수정',
  NOTICE_DELETE: '공지 삭제',
  INQUIRY_ANSWER: '문의 답변',
  INQUIRY_STATUS_CHANGE: '문의 상태 변경',
  REFUND: '환불',
  CURRENCY_GRANT: '재화 지급',
  CURRENCY_REVOKE: '재화 회수',
  ROLE_CHANGE: '권한 변경',
  FORCE_DISCONNECT: '강제 접속 종료',
}

export const TARGET_LABELS: Record<AdminTargetType, string> = {
  USER: '회원',
  REPORT: '신고',
  CHAT_MESSAGE: '채팅 메시지',
  BANNED_WORD: '금칙어',
  NOTICE: '공지',
  INQUIRY: '문의',
  PAYMENT: '결제',
}

/** 회원 상태의 화면 이름. 선택 목록도 이 순서로 보여 준다. */
export const STATUS_LABELS: Record<UserStatus, string> = {
  ACTIVE: '정상',
  SUSPENDED: '정지',
  WITHDRAWN: '탈퇴',
}

export const ROLE_LABELS: Record<Role, string> = {
  USER: '일반',
  ADMIN: '관리자',
}
