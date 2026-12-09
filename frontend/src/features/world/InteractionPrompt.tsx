import { useEffect } from 'react'
import { isWindowOpen } from './input/inputStore'
import { isTyping } from './input/useKeyboardInput'
import { useInteractionStore, type InteractionId } from './interaction/interactionStore'
import styles from './WorldPage.module.css'

/** 센서 하나에서 할 수 있는 것. */
export interface InteractionAction {
  /** 안내에 띄울 말. 예: '캘린더 열기' → `[F] 캘린더 열기` */
  label: string
  /** 지금 열 수 있는지. 예: 섬 번호를 받기 전에는 캘린더를 열 수 없다 */
  available: boolean
  onActivate: () => void
}

/**
 * 센서 앞에서 띄우는 상호작용 안내 `[F] …`. 게시판, 섬지기, 텐트가 함께 쓴다.
 *
 * - 아바타가 센서에 들어가면(interactionStore의 nearby) 화면 아래 가운데에 그 센서의 안내를 띄운다. F키나 그 버튼(모바일은 터치)으로 연다.
 * - 센서를 늘리면 InteractionId에 이름을 더하고, 부르는 쪽(WorldPage)의 actions에 한 줄을 더한다. 빠뜨리면 타입 검사가 잡는다.
 * - 창이 떠 있으면(canOpen이 false이거나 다른 기능의 aria-modal 창) F를 쉬고 안내를 잠근다. 숨기지 않는 이유는 창을 닫을 때
 *   이 버튼으로 초점을 돌려주기 위해서다 (WorldPage).
 *
 * @param actions 센서마다 할 수 있는 것
 * @param canOpen WorldPage가 띄운 창(캘린더, AI 섬지기)이 없는지
 */
export function InteractionPrompt({
  actions,
  canOpen,
}: {
  actions: Record<InteractionId, InteractionAction>
  canOpen: boolean
}) {
  const nearby = useInteractionStore((state) => state.nearby)
  const action = nearby ? actions[nearby] : null
  const ready = canOpen && action !== null && action.available

  useEffect(() => {
    if (!ready || !action) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.code !== 'KeyF' || event.repeat || isTyping(event.target)) return
      if (event.ctrlKey || event.metaKey || event.altKey) return
      // 센서에서 막 나왔거나 다른 센서로 옮겼는데 안내가 아직 바뀌기 전이면 열지 않는다.
      if (isWindowOpen() || useInteractionStore.getState().nearby !== nearby) return
      event.preventDefault()
      action.onActivate()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [ready, action, nearby])

  if (!action) return null
  return (
    <button type="button" className={styles.prompt} onClick={action.onActivate} disabled={!ready}>
      <kbd className={styles.promptKey}>F</kbd>
      {action.label}
    </button>
  )
}
