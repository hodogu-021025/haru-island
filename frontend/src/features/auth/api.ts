import { apiClient } from '@/shared/api'

/*
 * 내 정보 API (specs/auth.md "내 정보", "아바타 캐릭터·펫").
 * 아바타 이름은 서버가 정해진 목록으로 검사한다. 어떤 이름이 있는지는 3D 모델 목록(features/world)이 알고, 여기서는 글자로만 다룬다.
 */

/** 3D 섬의 내 아바타 캐릭터와 따라다니는 펫(없으면 null). */
export type MyAvatar = {
  character: string
  pet: string | null
}

export type Me = {
  id: number
  /** 구글로만 가입한 회원은 null */
  email: string | null
  nickname: string
  role: 'USER' | 'ADMIN'
  hasPassword: boolean
  avatar: MyAvatar
}

export async function fetchMe(): Promise<Me> {
  const { data } = await apiClient.get<Me>('/me')
  return data
}

/** 캐릭터와 펫을 함께 덮어쓴다. 목록에 없는 이름이면 400 INVALID_INPUT (fieldErrors의 field는 character·pet). */
export async function updateMyAvatar(avatar: MyAvatar): Promise<MyAvatar> {
  const { data } = await apiClient.put<MyAvatar>('/me/avatar', avatar)
  return data
}
