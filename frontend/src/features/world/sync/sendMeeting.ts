import { publish } from '@/shared/ws'

/** 섬 회의에 대해 서버에 보내는 요청 (specs/world.md "회의 알림과 참석"). */
export type MeetingAction =
  | 'START'
  | 'JOIN'
  | 'LEAVE'
  | 'PROCEED'
  | 'END'
  /** 발언권 요청·취소 (참여자) */
  | 'REQUEST_FLOOR'
  | 'CANCEL_FLOOR'
  /** 요청한 사람에게 넘기기·거절 (지금 연설하는 사람). 대상의 회원 번호를 함께 보낸다 */
  | 'ACCEPT_FLOOR'
  | 'DECLINE_FLOOR'
  /** 연 사람에게 돌리기 (연설을 마친 사람, 또는 가져오는 연 사람) */
  | 'RETURN_FLOOR'

/**
 * 회의 요청을 보낸다. 서버가 받아들이면 바뀐 회의 상태가 그 섬 사람 모두(나 포함)에게 온다 (remoteStore의 meeting).
 * 화면은 그 상태를 받아서 바꾸고, 보낸 것만으로는 바꾸지 않는다: 받아들여지지 않은 요청(연 사람이 아님, 이미 끝난 회의)은
 * 답 없이 버려지므로, 미리 바꿔 두면 되돌릴 계기가 없다.
 *
 * @param userId 발언권을 넘기거나 거절할 사람 (ACCEPT_FLOOR·DECLINE_FLOOR에만)
 * @returns 보냈으면 true. 실시간 연결이 끊겨 있으면 false
 */
export function sendMeeting(islandId: number, action: MeetingAction, userId?: number): boolean {
  return publish(`/app/island/${islandId}/meeting`, { action, userId })
}
