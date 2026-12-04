import { apiClient, getApiError, getHttpStatus } from '@/shared/api'

/** 입력 길이 제한. 서버도 같은 값으로 검사한다 (specs/ai.md "비용과 개인정보"). */
export const MAX_INPUT_LENGTH = 200

/**
 * AI가 만든 일정 초안 (저장되지 않음). 종일이면 startDate·endDate, 아니면 startAt·endAt만 채워진다.
 * - startAt·endAt: ISO 시각 (UTC, 예: 2026-12-12T10:00:00Z)
 * - startDate·endDate: 'YYYY-MM-DD'. endDate는 일정에 포함되지 않는 다음 날 (schedules 테이블과 같음)
 */
export type ScheduleDraft = {
  title: string
  allDay: boolean
  startAt: string | null
  endAt: string | null
  startDate: string | null
  endDate: string | null
}

/*
 * 백엔드 초안 API가 머지되기 전까지는 정해진 모양의 가짜 초안을 돌려준다 (CONVENTIONS.md 3장 프론트).
 * 백엔드가 생기면 USE_FAKE를 false로 바꾸고 가짜 코드를 지운다.
 */
const USE_FAKE = true

/** 개발 화면에서 실패 흐름을 확인하려고 고르는 가짜 결과. */
export type FakeScenario = 'success' | 422 | 429 | 503

let fakeScenario: FakeScenario = 'success'

export function setFakeScenario(scenario: FakeScenario) {
  fakeScenario = scenario
}

const FAKE_ERRORS: Record<422 | 429 | 503, { code: string; message: string }> = {
  422: { code: 'AI_PARSE_FAILED', message: '일정의 날짜나 시간을 알아듣지 못했어요.' },
  429: { code: 'TOO_MANY_REQUESTS', message: '요청이 너무 많아요. 잠시 후 다시 시도해 주세요.' },
  503: { code: 'AI_UNAVAILABLE', message: 'AI 섬지기가 지금 쉬고 있어요.' },
}

class FakeApiError extends Error {
  readonly status: number
  readonly userMessage: string

  constructor(status: number, code: string, userMessage: string) {
    super(code)
    this.status = status
    this.userMessage = userMessage
  }
}

async function fakeCreateScheduleDraft(text: string): Promise<ScheduleDraft> {
  await new Promise((resolve) => setTimeout(resolve, 700))
  if (fakeScenario !== 'success') {
    const { code, message } = FAKE_ERRORS[fakeScenario]
    throw new FakeApiError(fakeScenario, code, message)
  }
  // 내일 저녁 7시부터 2시간짜리 일정이라고 가정한다.
  const start = new Date()
  start.setDate(start.getDate() + 1)
  start.setHours(19, 0, 0, 0)
  const end = new Date(start.getTime() + 2 * 60 * 60 * 1000)
  return {
    title: text.trim().slice(0, 50),
    allDay: false,
    startAt: start.toISOString(),
    endAt: end.toISOString(),
    startDate: null,
    endDate: null,
  }
}

export async function createScheduleDraft(islandId: number, text: string): Promise<ScheduleDraft> {
  if (USE_FAKE) return fakeCreateScheduleDraft(text)
  // Gemini 호출이 오래 걸릴 수 있어서 기본 10초보다 길게 기다린다.
  const { data } = await apiClient.post<ScheduleDraft>(
    `/islands/${islandId}/ai/schedule-draft`,
    { text },
    { timeout: 30_000 },
  )
  return data
}

/**
 * 초안 요청 실패를 화면 흐름으로 나눈다.
 * - fallback: 422·429·503. AI 없이 일반 일정 추가 화면으로 넘어간다 (인식한 글자를 제목에 넣어 둠)
 * - error: 그 밖의 실패 (로그인 만료, 섬 멤버 아님, 네트워크 등). 안내만 보여 준다
 */
export type DraftFailure = { kind: 'fallback' | 'error'; message: string }

const FALLBACK_STATUSES = new Set([422, 429, 503])

export function toDraftFailure(error: unknown): DraftFailure {
  if (error instanceof FakeApiError) {
    return {
      kind: FALLBACK_STATUSES.has(error.status) ? 'fallback' : 'error',
      message: error.userMessage,
    }
  }
  const status = getHttpStatus(error)
  const message = getApiError(error)?.message
  if (status !== undefined && FALLBACK_STATUSES.has(status)) {
    return { kind: 'fallback', message: message ?? 'AI 섬지기가 지금 도와드리기 어려워요.' }
  }
  if (status === undefined) {
    return { kind: 'error', message: '서버에 연결하지 못했어요. 인터넷 연결을 확인해 주세요.' }
  }
  return { kind: 'error', message: message ?? '요청을 처리하지 못했어요.' }
}
