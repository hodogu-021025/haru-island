import { useHasVideo } from '@/features/media'
import { useMeetingRole, type MeetingRole } from '../meetingStore'

/**
 * 발표자 영상의 화면 높이 (px, AvatarVideo.module.css의 너비 200 × 3/4 + 테두리 4). 발표자의 말풍선이 머리 위 영상에 가리지 않게
 * 그만큼 올리는 데 쓴다. 참여자의 영상은 몸 자리에 있어 말풍선을 올리지 않는다.
 */
export const PRESENTER_VIDEO_HEIGHT = 154

/**
 * 회의 구도에서 그 아바타에 영상을 띄울 때의 역할. 띄우지 않으면 null: 내 화면이 회의 구도가 아니거나, 그 사람이 참여자가 아니거나,
 * 받고 있는 영상이 없다(카메라를 켜지 않음).
 *
 * 영상(AvatarVideo)과 말풍선 올리기가 같은 값을 쓰게 아바타가 한 번 불러 둘에 넘긴다.
 *
 * @param userId 그 사람의 회원 번호. null이면(로그인 전) 늘 null
 * @param mine 내 아바타인지. 내 영상은 미리 보기라 따로 본다
 */
export function useMeetingVideoRole(userId: number | null, mine = false): MeetingRole | null {
  const role = useMeetingRole(userId)
  const hasVideo = useHasVideo(mine || userId === null ? 'me' : userId)
  return hasVideo ? role : null
}
