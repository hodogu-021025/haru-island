import { publish } from '@/shared/ws'

/** 섬 회의에 대해 서버에 보내는 요청 (specs/world.md "회의 알림과 참석"). */
export type MeetingAction = 'START' | 'JOIN' | 'LEAVE' | 'PROCEED' | 'END'

/**
 * 회의 요청을 보낸다. 서버가 받아들이면 바뀐 회의 상태가 그 섬 사람 모두(나 포함)에게 온다 (remoteStore의 meeting).
 * 화면은 그 상태를 받아서 바꾸고, 보낸 것만으로는 바꾸지 않는다: 받아들여지지 않은 요청(연 사람이 아님, 이미 끝난 회의)은
 * 답 없이 버려지므로, 미리 바꿔 두면 되돌릴 계기가 없다.
 *
 * @returns 보냈으면 true. 실시간 연결이 끊겨 있으면 false
 */
export function sendMeeting(islandId: number, action: MeetingAction): boolean {
  return publish(`/app/island/${islandId}/meeting`, { action })
}
