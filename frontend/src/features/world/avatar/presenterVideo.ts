import { useHasVideo } from '@/features/media'
import { useMeetingRole } from '../meetingStore'

/**
 * 발표자 영상의 화면 높이 (px, AvatarVideo.module.css의 너비 × 3/4 + 테두리 4: 넓은 화면 200, 좁은 화면 120). 발표자의 말풍선이
 * 머리 위 영상에 가리지 않게 그만큼 올리는 데 쓴다. 그릴 때의 화면 너비로 정한다.
 */
export function presenterVideoHeight(): number {
  return window.matchMedia('(width < 840px)').matches ? 94 : 154
}

/**
 * 그 아바타의 머리 위에 카메라 영상을 띄울지: 내 화면이 회의 구도이고, 그 사람이 발표자이고, 받고 있는 영상이 있을 때.
 *
 * 영상(AvatarVideo)과 말풍선 올리기가 같은 값을 쓰게 아바타가 한 번 불러 둘에 넘긴다.
 *
 * @param userId 그 사람의 회원 번호. null이면(로그인 전) 늘 false
 * @param mine 내 아바타인지. 내 영상은 미리 보기라 따로 본다
 */
export function useShowsPresenterVideo(userId: number | null, mine = false): boolean {
  const role = useMeetingRole(userId)
  const hasVideo = useHasVideo(mine || userId === null ? 'me' : userId)
  return role === 'presenter' && hasVideo
}
