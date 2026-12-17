import { apiClient, getApiError, getHttpStatus } from '@/shared/api'
import { toDateString } from '@/shared/lib'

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
 * 실제 초안 API(POST /api/islands/{islandId}/ai/schedule-draft)를 부른다.
 * 개발 화면(/dev/ai)에서만 가짜 응답으로 바꿀 수 있다: 422·429·503은 실제로 일으키기 어려워서 실패 흐름을 보려고 남겨 둔다.
 */

/** 개발 화면에서 고르는 응답 (초안·조회 공통). 'real'이면 실제 API를 부른다. */
export type DraftSource = 'real' | 'success' | 422 | 429 | 503

let draftSource: DraftSource = 'real'

/** 개발 화면 전용. 배포 화면은 이 함수를 부르지 않으므로 항상 실제 API를 쓴다. */
export function setDraftSource(source: DraftSource) {
  draftSource = source
}

const FAKE_ERRORS: Record<422 | 429 | 503, { code: string; message: string }> = {
  422: { code: 'AI_PARSE_FAILED', message: '일정의 날짜나 시간을 알아듣지 못했어요.' },
  429: {
    code: 'TOO_MANY_REQUESTS',
    message: '오늘 AI 섬지기를 10번 모두 썼어요. 내일 다시 이용해 주세요.',
  },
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

async function fakeCreateScheduleDraft(
  source: Exclude<DraftSource, 'real'>,
  text: string,
): Promise<ScheduleDraft> {
  await new Promise((resolve) => setTimeout(resolve, 700))
  if (source !== 'success') {
    const { code, message } = FAKE_ERRORS[source]
    throw new FakeApiError(source, code, message)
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
  if (draftSource !== 'real') return fakeCreateScheduleDraft(draftSource, text)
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
 *
 * rateLimited는 429(사용자별 1분·하루 횟수 제한)다. 다시 해도 같은 결과라서, 말없이 캘린더로 넘기지 않고
 * 서버 문구("오늘 … 모두 썼어요" 등)를 먼저 보여 준다.
 */
export type DraftFailure = { kind: 'fallback' | 'error'; message: string; rateLimited: boolean }

const FALLBACK_STATUSES = new Set([422, 429, 503])

export function toDraftFailure(error: unknown): DraftFailure {
  if (error instanceof FakeApiError) {
    return {
      kind: FALLBACK_STATUSES.has(error.status) ? 'fallback' : 'error',
      message: error.userMessage,
      rateLimited: error.status === 429,
    }
  }
  const status = getHttpStatus(error)
  const message = getApiError(error)?.message
  if (status !== undefined && FALLBACK_STATUSES.has(status)) {
    return {
      kind: 'fallback',
      message: message ?? 'AI 섬지기가 지금 도와드리기 어려워요.',
      rateLimited: status === 429,
    }
  }
  if (status === undefined) {
    return {
      kind: 'error',
      message: '서버에 연결하지 못했어요. 인터넷 연결을 확인해 주세요.',
      rateLimited: false,
    }
  }
  return { kind: 'error', message: message ?? '요청을 처리하지 못했어요.', rateLimited: false }
}

/** 등록 실패 안내 문구. 입력값 오류(400)는 첫 번째 칸 오류를 그대로 보여 준다. */
export function toRegisterErrorMessage(error: unknown): string {
  const status = getHttpStatus(error)
  if (status === undefined) return '서버에 연결하지 못했어요. 인터넷 연결을 확인해 주세요.'
  const apiError = getApiError(error)
  return apiError?.fieldErrors?.[0]?.message ?? apiError?.message ?? '일정을 등록하지 못했어요.'
}

/** 일정 조회 답에 담긴 일정 하나. 서버가 실제로 조회한 그대로다 (종일 일정의 endDate는 포함하지 않는 다음 날). */
export type QueriedSchedule = {
  id: number
  title: string
  allDay: boolean
  startAt: string | null
  endAt: string | null
  startDate: string | null
  endDate: string | null
}

/**
 * 일정 조회 답 (specs/ai.md "일정 조회").
 * - answer: AI가 쓴 글이라 틀릴 수 있다. 일반 텍스트로만 보여 준다 (HTML·마크다운으로 그리지 않음)
 * - from·to: 조회한 기간 ('YYYY-MM-DD', to는 포함하지 않음)
 * - schedules: 서버가 조회한 일정 최대 50개, total: 기간 안의 전체 개수
 */
export type ScheduleQueryResult = {
  answer: string
  from: string
  to: string
  schedules: QueriedSchedule[]
  total: number
}

async function fakeAskSchedules(
  source: Exclude<DraftSource, 'real'>,
): Promise<ScheduleQueryResult> {
  await new Promise((resolve) => setTimeout(resolve, 700))
  if (source !== 'success') {
    const { code, message } = FAKE_ERRORS[source]
    throw new FakeApiError(source, code, message)
  }
  const start = new Date()
  start.setDate(start.getDate() + 1)
  start.setHours(19, 0, 0, 0)
  const end = new Date(start.getTime() + 2 * 60 * 60 * 1000)
  const today = new Date()
  const weekLater = new Date(today.getTime() + 7 * 24 * 60 * 60 * 1000)
  return {
    answer: '앞으로 일주일 동안 일정이 1개 있어요. 내일 저녁 7시에 민수랑 저녁 약속이 있어요.',
    from: toDateString(today),
    to: toDateString(weekLater),
    schedules: [
      {
        id: 0,
        title: '민수랑 저녁 약속',
        allDay: false,
        startAt: start.toISOString(),
        endAt: end.toISOString(),
        startDate: null,
        endDate: null,
      },
    ],
    total: 1,
  }
}

/** 섬 일정에 대해 묻는다. 읽기만 하고 아무것도 저장하지 않는다. */
export async function askSchedules(islandId: number, text: string): Promise<ScheduleQueryResult> {
  if (draftSource !== 'real') return fakeAskSchedules(draftSource)
  // Gemini 요청이 두 번 가서 초안보다 오래 걸릴 수 있다.
  const { data } = await apiClient.post<ScheduleQueryResult>(
    `/islands/${islandId}/ai/schedule-query`,
    { text },
    { timeout: 45_000 },
  )
  return data
}
