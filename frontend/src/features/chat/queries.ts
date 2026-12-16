import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { confirmWarning, createReport, fetchChatMessages, fetchUnconfirmedWarnings } from './api'

/**
 * 채팅 쿼리 키. 실시간(STOMP)으로 받은 새 메시지도 이 캐시에 넣는다
 * (CONVENTIONS "WebSocket으로 받은 서버 데이터는 Query 캐시에").
 */
export const chatKeys = {
  all: ['chat'] as const,
  messages: (islandId: number) => ['chat', 'messages', islandId] as const,
  warnings: ['chat', 'warnings'] as const,
}

/** 섬의 채팅 기록 (최근 50개, 오래된 것이 앞). 섬이 정해지기 전에는 부르지 않는다. */
export function useChatMessages(islandId: number | null) {
  return useQuery({
    queryKey: chatKeys.messages(islandId ?? 0),
    queryFn: () => fetchChatMessages(islandId ?? 0),
    enabled: islandId !== null,
  })
}

/** 신고 넣기. 신고한 것을 다시 보는 화면이 없어(관리자만 본다) 새로 불러올 캐시가 없다. */
export function useCreateReport() {
  return useMutation({ mutationFn: createReport })
}

/** 아직 확인하지 않은 내 경고 (최근 것부터). 로그인한 화면에서만 부른다. */
export function useUnconfirmedWarnings() {
  return useQuery({ queryKey: chatKeys.warnings, queryFn: fetchUnconfirmedWarnings })
}

/** 경고 확인. 끝나면 목록을 다시 불러와, 확인한 경고가 배너에서 빠진다. */
export function useConfirmWarning() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: confirmWarning,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: chatKeys.warnings }),
  })
}
