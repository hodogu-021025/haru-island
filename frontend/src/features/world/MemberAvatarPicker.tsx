import type { ComponentProps } from 'react'
import { useDrawnModels } from '@/features/shop'
import { AvatarPicker } from './AvatarPicker'

/**
 * 로그인한 회원의 캐릭터·펫 고르기 창. 뽑지 않은 것을 잠근다. 가진 것은 창을 열 때 받는다 (받지 못했으면 다시 열 때 다시 받는다).
 */
export function MemberAvatarPicker({
  userId,
  ...picker
}: { userId: number } & Omit<ComponentProps<typeof AvatarPicker>, 'drawn' | 'loading' | 'status'>) {
  const { models, failed } = useDrawnModels(userId)
  return (
    <AvatarPicker
      {...picker}
      drawn={models}
      loading={models === null && !failed}
      status={
        failed
          ? { text: '가진 것을 확인하지 못했어요. 창을 닫았다가 다시 열어 주세요.', error: true }
          : null
      }
    />
  )
}
