import { getApiError } from '@/shared/api'
import { useMe, useUpdateMyAvatar } from '@/features/auth'
import { toAvatarLook, type AvatarLook, type LookChange } from './lookStore'

/**
 * 로그인했을 때 캐릭터·펫을 서버(내 정보)에서 읽고 바꾼다 (specs/auth.md "아바타 캐릭터·펫").
 *
 * 서버 값은 TanStack Query 캐시에만 두고 Zustand에 복사하지 않는다 (CONVENTIONS 13). 로그인하지 않았으면(enabled가 false)
 * look이 null이고, 화면은 이 브라우저에 기억한 값(lookStore)을 쓴다.
 */
export function useServerLook(enabled: boolean) {
  const me = useMe(enabled)
  const update = useUpdateMyAvatar()
  const saved = enabled ? me.data?.avatar : undefined

  /**
   * 바꾼 쪽만 받아 서버에 보낸다. 바꾸지 않은 쪽은 서버에 있던 글자 그대로 보낸다: 이 화면이 아직 모르는 모델이라도(프론트가 더 오래된
   * 배포) 지우지 않게 한다.
   */
  const change = (next: LookChange) => {
    if (!saved) return
    update.mutate({
      character: next.character ?? saved.character,
      pet: next.pet !== undefined ? next.pet : saved.pet,
    })
  }

  const look: AvatarLook | null = saved ? toAvatarLook(saved) : null

  const error = !enabled
    ? null
    : me.isError
      ? (getApiError(me.error)?.message ?? '내 정보를 불러오지 못했어요.')
      : update.isError
        ? (getApiError(update.error)?.message ?? '저장하지 못했어요.')
        : null

  return { look, change, saving: update.isPending, loading: enabled && me.isPending, error }
}
