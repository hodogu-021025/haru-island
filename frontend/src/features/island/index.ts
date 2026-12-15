/**
 * 섬 관리, 멤버, 초대 화면.
 *
 * 다른 기능은 이 파일이 내보낸 것만 쓴다 (import ... from '@/features/island').
 * 이 폴더 안의 다른 파일을 밖에서 직접 가져오면 ESLint가 막는다.
 */
export { DevPage } from './DevPage'
/** 섬 관리 모달: 3D의 섬 관리 오브젝트나 화면 구석의 버튼이 연다. */
export { IslandModal, type IslandModalProps } from './IslandModal'
/** 받은 초대 개수 점: 섬 관리 창을 여는 버튼 글자 옆에 붙인다. 0건이면 그리지 않는다. */
export { InviteCountBadge } from './InviteCountBadge'
/** 초대 링크 화면: app/router.tsx에 `/invite/:token`으로 붙인다. 로그인 뒤 이 토큰으로 돌아온다. */
export { InviteLinkPage } from './InviteLinkPage'
/** 섬 목록(섬 입장 전에 섬 번호를 알 때)과 섬 정보·멤버(3D가 다른 사람 아바타의 이름표에 멤버 닉네임을 씀) */
export { useMyIslands, useIsland, islandKeys } from './queries'
/** 섬 테마 적용 (섬장만). 상점의 보유 아이템에서 산 테마를 내 섬에 적용할 때 섬 화면이 상점에 넘겨 준다. */
export { useApplyIslandTheme } from './queries'
export type { MyIsland, IslandRole } from './api'
