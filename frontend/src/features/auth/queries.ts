import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchMe, fetchWithdrawalPreview, updateMyAvatar, type Me, type MyAvatar } from './api'

export const meKeys = {
  me: ['me'] as const,
  // ['me']로 시작하지 않게 둔다. 내 정보를 다시 받게 할 때(invalidate) 함께 걸리지 않는다.
  withdrawalPreview: ['withdrawal-preview'] as const,
}

const updateAvatarKey = ['me', 'avatar', 'update'] as const

/** 내 정보. enabled가 false면 불러오지 않는다 (로그인 전). */
export function useMe(enabled = true) {
  return useQuery({ queryKey: meKeys.me, queryFn: fetchMe, enabled })
}

/** 탈퇴하면 사라지는 것. 지금 값을 보여 줘야 해서 탈퇴 화면을 열 때마다 새로 받는다. */
export function useWithdrawalPreview() {
  return useQuery({
    queryKey: meKeys.withdrawalPreview,
    queryFn: fetchWithdrawalPreview,
    staleTime: 0,
    gcTime: 0,
    // 비밀번호를 쓰는 중에 창을 오갔다고 다시 받아 입력칸이 사라지지 않게 한다.
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  })
}

/**
 * 아바타 캐릭터·펫 바꾸기. 화면은 내 정보 캐시의 avatar를 보고 그린다.
 *
 * - 빠르게 여러 번 골라도 요청을 한 줄로 보내서(scope), 늦게 끝난 앞 요청이 나중에 고른 값을 덮어쓰지 않는다.
 * - 보내기 전에 캐시를 고른 값으로 바꾸고(바로 보이게), 끝나면 서버가 돌려준 값으로 맞춘다.
 *   뒤에 줄 선 요청이 있으면 맞추지 않는다: 나중에 고른 값이 앞 요청의 답으로 잠깐 되돌아가지 않게 한다.
 * - 이미 받은 내 정보가 있으면 받는 중이던 다시 읽기를 취소한다. 옛 값이 늦게 도착해 고른 값을 되돌리지 않게 한다.
 *   처음 읽는 중(아직 값이 없음)이면 취소하지 않는다: 취소하면 값 없이 멈춰 "불러오는 중"이 계속 남는다.
 * - 줄 선 요청이 모두 끝나면 한 번 다시 읽어 서버와 맞춘다 (실패했으면 서버에 있는 값으로 돌아간다).
 */
export function useUpdateMyAvatar() {
  const queryClient = useQueryClient()
  // 지금 끝나는 요청이 마지막인지 (남은 것이 자기 하나).
  const isLast = () => queryClient.isMutating({ mutationKey: updateAvatarKey }) <= 1
  return useMutation({
    mutationKey: updateAvatarKey,
    scope: { id: 'update-my-avatar' },
    mutationFn: (avatar: MyAvatar) => updateMyAvatar(avatar),
    onMutate: async (avatar) => {
      if (queryClient.getQueryData<Me>(meKeys.me)) {
        await queryClient.cancelQueries({ queryKey: meKeys.me })
      }
      queryClient.setQueryData<Me>(meKeys.me, (me) => (me ? { ...me, avatar } : me))
    },
    onSuccess: (avatar) => {
      if (isLast()) {
        queryClient.setQueryData<Me>(meKeys.me, (me) => (me ? { ...me, avatar } : me))
      }
    },
    onSettled: () => {
      if (isLast()) return queryClient.invalidateQueries({ queryKey: meKeys.me })
    },
  })
}
