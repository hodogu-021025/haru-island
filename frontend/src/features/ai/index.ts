/**
 * AI 창, 음성 인식.
 *
 * 다른 기능은 이 파일이 내보낸 것만 쓴다 (import ... from '@/features/ai').
 * 이 폴더 안의 다른 파일을 밖에서 직접 가져오면 ESLint가 막는다.
 *
 * 섬 화면에 붙이는 법 (AI 버튼·섬지기 센서가 같은 창을 연다, specs/ai.md):
 * ```tsx
 * const [aiOpen, setAiOpen] = useState(false)
 * // 캘린더 모달을 열 때 넘길 값. undefined면 처음 화면, 문자열이면 그 제목으로 일정 추가 화면.
 * const [calendar, setCalendar] = useState<{ title?: string } | null>(null)
 *
 * <AiWindow
 *   open={aiOpen}
 *   islandId={islandId}
 *   onClose={() => setAiOpen(false)}
 *   onFallbackToScheduleForm={(title) => setCalendar({ title })}
 *   onOpenCalendar={() => setCalendar({})}
 * />
 * <CalendarModal
 *   open={calendar !== null}
 *   islandId={islandId}
 *   onClose={() => setCalendar(null)}
 *   newScheduleTitle={calendar?.title}
 * />
 * ```
 * - 두 콜백을 넘기면 AI가 실패해도(422·429·503) 캘린더로 이어지고, 조회 답에 [캘린더에서 보기]가 생긴다. 부른 뒤 AI 창은 스스로 닫힌다.
 * - AI 창은 캘린더의 일정 등록 훅을 쓰므로, 섬 화면 첫 로딩을 가볍게 하려면 캘린더 모달처럼 처음 열 때 받는다(lazy).
 * - 창이 열려 있는 동안 아바타를 멈추는 일은 붙이는 쪽이 한다 (캘린더 창과 같이 이동 입력 막기).
 * - 개발 화면 `/dev/ai`의 "캘린더 모달 연결"을 켜면 이 연결을 그대로 볼 수 있다.
 */
export { AiWindow, type AiWindowProps } from './AiWindow'
export { DevPage } from './DevPage'
