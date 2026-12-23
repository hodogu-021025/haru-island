import { useCallback } from 'react'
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
  const merge = (current: NonNullable<typeof saved>, next: LookChange) => ({
    character: next.character ?? current.character,
    pet: next.pet !== undefined ? next.pet : current.pet,
  })
  const change = (next: LookChange, onSaved: (look: AvatarLook) => void) => {
    if (!saved) return
    update.mutate(merge(saved, next), { onSuccess: (avatar) => onSaved(toAvatarLook(avatar)) })
  }
  /** change와 같고, 저장된 모습을 돌려준다. 실패하면 서버 오류를 그대로 던진다 (상점의 [바로 사용하기]). */
  const changeAndWait = async (next: LookChange): Promise<AvatarLook> => {
    if (!saved) throw new Error('내 정보를 아직 받지 못함')
    return toAvatarLook(await update.mutateAsync(merge(saved, next)))
  }

  const { isError: saveFailed, reset: resetSave } = update
  /** 저장 실패 문구를 지운다 (고르기 창을 닫을 때). 저장하는 중이면 그대로 둔다. */
  const clearSaveError = useCallback(() => {
    if (saveFailed) resetSave()
  }, [saveFailed, resetSave])

  const look: AvatarLook | null = saved ? toAvatarLook(saved) : null

  // 다시 받는 중에는 앞의 오류를 보이지 않는다.
  const meFailed = enabled && me.isError && !me.isFetching
  const loadError = meFailed
    ? (getApiError(me.error)?.message ?? '내 정보를 불러오지 못했어요.')
    : null
  const saveError =
    enabled && update.isError ? (getApiError(update.error)?.message ?? '저장하지 못했어요.') : null

  // 내 정보를 받지 못했을 때만 준다. 받지 못하면 섬에 들어가지 않아(useIslandSync) 혼자 있는 섬이 보이는데, 새로고침 말고는 방법이 없었다.
  const retry = meFailed ? () => void me.refetch() : null

  return {
    look,
    change,
    changeAndWait,
    clearSaveError,
    saving: update.isPending,
    loading: enabled && me.isPending,
    /** 캐릭터·펫을 저장하지 못했다. 서버와 끊기면 loadError와 함께 생기므로 따로 준다 */
    saveError,
    /** 내 정보를 받지 못했다 */
    loadError,
    /** loadError가 서버에 닿지 못해서인지. 서버가 이유를 준 오류(정지 등)면 false */
    unreachable: meFailed && getApiError(me.error) === undefined,
    retry,
  }
}
