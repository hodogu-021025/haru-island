/**
 * 캘린더 모달과 여행 계획 탭 (카카오맵 지도·장소 검색).
 *
 * 다른 기능은 이 파일이 내보낸 것만 쓴다 (import ... from '@/features/calendar').
 * 이 폴더 안의 다른 파일을 밖에서 직접 가져오면 ESLint가 막는다.
 */
export { CalendarModal, type CalendarModalProps } from './CalendarModal'
/** 다른 화면(회의 구도) 안에 끼워 넣는 캘린더. 바탕·닫기 버튼이 없고 부모가 준 자리를 채운다. */
export { CalendarEmbed, type CalendarEmbedProps } from './CalendarModal'
export { DevPage } from './DevPage'
/** AI 창의 [등록]: AI 초안 확인 화면의 값(ScheduleInput과 같은 모양)을 그대로 보낸다. */
export { useCreateSchedule, scheduleKeys } from './queries'
export type { Schedule, ScheduleInput } from './api'
