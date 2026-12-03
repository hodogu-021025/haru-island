import { isAxiosError } from 'axios'

/** 백엔드의 공통 에러 응답 형식. 프론트는 code로만 분기하고 message는 화면에 보여 주기만 한다. */
export type ApiErrorResponse = {
  code: string
  message: string
  timestamp: string
  fieldErrors?: { field: string; message: string }[]
}

function isApiErrorResponse(data: unknown): data is ApiErrorResponse {
  return (
    typeof data === 'object' &&
    data !== null &&
    typeof (data as { code?: unknown }).code === 'string' &&
    typeof (data as { message?: unknown }).message === 'string'
  )
}

/** 요청 실패에서 백엔드 에러 응답을 꺼낸다. 네트워크 오류처럼 응답이 없으면 undefined. */
export function getApiError(error: unknown): ApiErrorResponse | undefined {
  if (isAxiosError(error) && isApiErrorResponse(error.response?.data)) {
    return error.response.data
  }
  return undefined
}

/** 요청 실패의 HTTP 상태. 응답이 없으면 undefined. */
export function getHttpStatus(error: unknown): number | undefined {
  return isAxiosError(error) ? error.response?.status : undefined
}
