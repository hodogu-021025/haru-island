import type { ReactNode } from 'react'

/**
 * 섬 화면 오른쪽 위 버튼 줄(RailItem)과 [메뉴](IslandMenu)의 동그라미 버튼 안 아이콘. 아이콘 라이브러리가 없어 선 아이콘을 직접 그린다 (auth/icons.tsx와 같은 방식).
 * 모두 꾸밈용이라 화면 낭독기는 읽지 않는다. 이름은 버튼의 aria-label이 알린다.
 */

const stroke = {
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 1.8,
  strokeLinecap: 'round',
  strokeLinejoin: 'round',
} as const

function Icon({ children }: { children: ReactNode }) {
  return (
    <svg viewBox="0 0 24 24" width={22} height={22} aria-hidden="true" focusable="false">
      {children}
    </svg>
  )
}

/** 메뉴: 가로줄 셋 */
export function MenuIcon() {
  return (
    <Icon>
      <path d="M4.5 7h15M4.5 12h15M4.5 17h15" {...stroke} />
    </Icon>
  )
}

/** 캐릭터: 사람 */
export function CharacterIcon() {
  return (
    <Icon>
      <circle cx="12" cy="8" r="4" {...stroke} />
      <path d="M4.5 20c.6-3.9 3.6-6 7.5-6s6.9 2.1 7.5 6" {...stroke} />
    </Icon>
  )
}

/** 섬 관리: 야자수가 있는 작은 섬 */
export function IslandIcon() {
  return (
    <Icon>
      <path d="M3 19.5c2.5-2.6 15.5-2.6 18 0" {...stroke} />
      <path d="M12 17.5c0-4 .6-7.5 2-10" {...stroke} />
      <path
        d="M14 7.5c-1.6-1.8-4.4-2-6.5-.6M14 7.5c.6-2.3 2.8-3.6 5-3.2M14 7.5c2.2-.4 4.3.8 5 3"
        {...stroke}
      />
    </Icon>
  )
}

/** 섬 이동: 서로 엇갈린 두 화살표 */
export function SwitchIcon() {
  return (
    <Icon>
      <path d="M4 8h14m-3.5-3.5L18 8l-3.5 3.5" {...stroke} />
      <path d="M20 16H6m3.5-3.5L6 16l3.5 3.5" {...stroke} />
    </Icon>
  )
}

export function ShopIcon() {
  return (
    <Icon>
      <path d="M5 8h14l1 12H4L5 8Z" {...stroke} />
      <path d="M9 10V6a3 3 0 0 1 6 0v4" {...stroke} />
    </Icon>
  )
}

/** 섬 채팅: 말풍선 */
export function ChatIcon() {
  return (
    <Icon>
      <path
        d="M5.5 5h13A2.5 2.5 0 0 1 21 7.5v7a2.5 2.5 0 0 1-2.5 2.5H11l-4.5 3.5V17h-1A2.5 2.5 0 0 1 3 14.5v-7A2.5 2.5 0 0 1 5.5 5Z"
        {...stroke}
      />
      <path d="M7.5 10h9M7.5 13h6" {...stroke} />
    </Icon>
  )
}

/** 공지사항: 확성기 */
export function NoticeIcon() {
  return (
    <Icon>
      <path d="M4 10v4h3.5L17 18.5v-13L7.5 10H4Z" {...stroke} />
      <path d="M8 14.2 9.5 20h2.2l-1.2-4.6M20 10.2c.7 1.1.7 2.5 0 3.6" {...stroke} />
    </Icon>
  )
}

/** 내 문의: 동그라미 안의 물음표 */
export function InquiryIcon() {
  return (
    <Icon>
      <circle cx="12" cy="12" r="8.5" {...stroke} />
      <path d="M9.6 9.7a2.5 2.5 0 1 1 3.7 2.2c-.8.5-1.3 1-1.3 1.9" {...stroke} />
      <circle cx="12" cy="16.6" r="1" fill="currentColor" />
    </Icon>
  )
}

/** 받은 경고: 세모 안의 느낌표 */
export function WarningIcon() {
  return (
    <Icon>
      <path d="M12 4.5 3.5 19.5h17L12 4.5Z" {...stroke} />
      <path d="M12 10v4.2" {...stroke} />
      <circle cx="12" cy="16.9" r="1" fill="currentColor" />
    </Icon>
  )
}

/** 관리자 화면: 방패 */
export function AdminIcon() {
  return (
    <Icon>
      <path d="M12 3.5 5 6v5.5c0 4.2 2.9 7.3 7 9 4.1-1.7 7-4.8 7-9V6l-7-2.5Z" {...stroke} />
      <path d="m9 12 2.2 2.2L15 10.5" {...stroke} />
    </Icon>
  )
}

/** 내 정보: 사진이 붙은 이름표 */
export function MyInfoIcon() {
  return (
    <Icon>
      <rect x="3.5" y="5.5" width="17" height="13" rx="2.5" {...stroke} />
      <circle cx="8.8" cy="10.6" r="1.9" {...stroke} />
      <path d="M5.9 15.6c.4-1.5 1.5-2.2 2.9-2.2s2.5.7 2.9 2.2M14.5 10h3M14.5 13.5h3" {...stroke} />
    </Icon>
  )
}
