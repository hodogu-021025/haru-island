import { useEffect } from 'react'
import { clampInput, type MoveInput } from '../movement'
import { STOPPED, useInputStore } from './inputStore'

/**
 * 키 위치(event.code)로 본다. event.key는 한글 입력 상태에서 'ㅈ'처럼 바뀌지만 code는 자판 언어와 상관없이 'KeyW'다.
 */
const DIRECTION_BY_CODE: Record<string, MoveInput> = {
  KeyW: { x: 0, y: 1 },
  ArrowUp: { x: 0, y: 1 },
  KeyS: { x: 0, y: -1 },
  ArrowDown: { x: 0, y: -1 },
  KeyA: { x: -1, y: 0 },
  ArrowLeft: { x: -1, y: 0 },
  KeyD: { x: 1, y: 0 },
  ArrowRight: { x: 1, y: 0 },
}

/** 입력칸에 글을 쓰는 중이면 이동하지 않는다 (나중의 채팅 입력과 부딪히지 않게). */
export function isTyping(target: EventTarget | null) {
  return (
    target instanceof HTMLElement &&
    (target.isContentEditable ||
      target.tagName === 'INPUT' ||
      target.tagName === 'TEXTAREA' ||
      target.tagName === 'SELECT')
  )
}

/** WASD·방향키를 이동 입력(moveInput)으로 바꾼다. 키를 누르고 뗄 때만 값을 쓴다 (매 프레임 쓰지 않음). */
export function useKeyboardInput() {
  useEffect(() => {
    const pressed = new Set<string>()
    const { setMoveInput } = useInputStore.getState()

    const update = () => {
      let x = 0
      let y = 0
      for (const code of pressed) {
        const direction = DIRECTION_BY_CODE[code]
        if (direction) {
          x += direction.x
          y += direction.y
        }
      }
      setMoveInput(clampInput(x, y))
    }

    const onKeyDown = (event: KeyboardEvent) => {
      if (!(event.code in DIRECTION_BY_CODE) || isTyping(event.target)) return
      // 창이 떠 있는 동안은 방향키를 창(달력 이동 등)에 맡긴다.
      if (useInputStore.getState().blocked) return
      // Ctrl·Cmd·Alt 조합(Ctrl+S, Cmd+A 등)은 브라우저 단축키로 둔다. macOS는 Cmd를 누른 채 뗀 키의 keyup을 보내지 않아서,
      // 이동으로 받으면 아바타가 창을 벗어날 때까지 혼자 걷는다.
      if (event.ctrlKey || event.metaKey || event.altKey) return
      // 방향키로 화면이 스크롤되지 않게 한다.
      event.preventDefault()
      pressed.add(event.code)
      update()
    }

    const onKeyUp = (event: KeyboardEvent) => {
      // macOS는 Cmd를 누르고 있는 동안 뗀 키의 keyup을 보내지 않는다. W를 누른 채 Cmd를 눌렀다 떼면 W가 눌린 채로 남으므로 모두 멈춘다.
      if (event.key === 'Meta') {
        stop()
        return
      }
      if (pressed.delete(event.code)) update()
    }

    // 다른 창으로 가면 keyup이 오지 않는다. 그대로 두면 돌아왔을 때 아바타가 혼자 계속 걷는다.
    const stop = () => {
      pressed.clear()
      setMoveInput(STOPPED)
    }
    const onVisibilityChange = () => {
      if (document.hidden) stop()
    }

    // 창이 열리면 누르고 있던 키도 잊는다. 그대로 두면 창을 닫았을 때, 그사이 뗀 키 때문에 아바타가 혼자 걷는다.
    const unsubscribe = useInputStore.subscribe((state, previous) => {
      if (state.blocked && !previous.blocked) stop()
    })

    window.addEventListener('keydown', onKeyDown)
    window.addEventListener('keyup', onKeyUp)
    window.addEventListener('blur', stop)
    document.addEventListener('visibilitychange', onVisibilityChange)
    return () => {
      window.removeEventListener('keydown', onKeyDown)
      window.removeEventListener('keyup', onKeyUp)
      window.removeEventListener('blur', stop)
      document.removeEventListener('visibilitychange', onVisibilityChange)
      unsubscribe()
      stop()
    }
  }, [])
}
