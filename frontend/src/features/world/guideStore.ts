import { useEffect, useState } from 'react'
import { create } from 'zustand'
import { useSession } from '@/features/auth'
import { useInputStore } from './input/inputStore'

/**
 * 접속할 때마다 한 번씩 보여 주는 조작 안내 (specs/world.md "조작 안내"): 아바타 둘레의 이동 안내와 [섬 채팅] 버튼의 채팅 안내.
 *
 * 해 본 회원의 번호를 기억한다. 섬 화면을 떠났다 돌아와도(관리자·결제 화면) 다시 띄우지 않고, 다른 회원으로 들어오면 띄운다.
 * 브라우저에 저장하지 않으므로 새로고침하거나 다시 로그인하면 또 한 번 보인다.
 */
interface GuideState {
  /** 이번 접속에서 걸어 본 회원 */
  walkedBy: number | null
  /** 이번 접속에서 Enter로 채팅창을 여닫거나 채팅을 보내 본 회원 */
  chattedBy: number | null
}

const useGuideStore = create<GuideState>(() => ({ walkedBy: null, chattedBy: null }))

// 로그인이 풀리면 지운다. 같은 회원이 다시 로그인해도 새 접속으로 보고 안내한다. [로그아웃]뿐 아니라 다른 기기 로그인이나 만료로 끝난
// 때와, 섬 화면이 아닌 곳(관리자 화면)에서 끝난 때도 있어서 화면이 아니라 여기서 듣는다.
useSession.subscribe(({ status }) => {
  if (status === 'anonymous') useGuideStore.setState({ walkedBy: null, chattedBy: null })
})

/** 키보드가 없는 터치 기기(휴대폰·태블릿). 키 안내는 띄우지 않는다. WorldPage.module.css의 터치 기기 규칙과 같은 조건이다. */
const TOUCH_ONLY = '(hover: none) and (pointer: coarse)'

function useHasKeyboard(): boolean {
  const [hasKeyboard] = useState(() => !window.matchMedia(TOUCH_ONLY).matches)
  return hasKeyboard
}

/** 이동 안내를 띄울지. 처음 한 걸음을 떼면(이동 입력이 들어오면) 끝난다. userId가 null이면(내 정보를 받는 중) 띄우지 않는다. */
export function useMoveGuide(userId: number | null): boolean {
  const hasKeyboard = useHasKeyboard()
  const walked = useGuideStore((state) => state.walkedBy === userId)
  const shown = hasKeyboard && userId !== null && !walked

  useEffect(() => {
    if (!shown) return
    const endIfWalking = () => {
      const { moveInput } = useInputStore.getState()
      if (moveInput.x !== 0 || moveInput.y !== 0) useGuideStore.setState({ walkedBy: userId })
    }
    // 내 정보를 받기 전부터 키를 누르고 있었으면 입력이 바뀌지 않아 알림이 오지 않는다.
    endIfWalking()
    return useInputStore.subscribe(endIfWalking)
  }, [shown, userId])

  return shown
}

/** 채팅 안내를 띄울지. Enter로 채팅창을 여닫거나 채팅을 보내면(markChatted) 끝난다. */
export function useChatGuide(userId: number | null): boolean {
  const hasKeyboard = useHasKeyboard()
  const chatted = useGuideStore((state) => state.chattedBy === userId)
  return hasKeyboard && userId !== null && !chatted
}

export function markChatted(userId: number | null): void {
  useGuideStore.setState({ chattedBy: userId })
}
