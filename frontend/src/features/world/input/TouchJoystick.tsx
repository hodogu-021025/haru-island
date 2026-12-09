import { useEffect, useRef, type PointerEvent } from 'react'
import { isWindowOpen, STOPPED, useInputStore } from './inputStore'
import { joystickInput, knobOffset } from './joystick'
import styles from './TouchJoystick.module.css'

/** 지금 따르는 손가락. 화면을 다시 그리지 않게 ref에 둔다. */
interface Gesture {
  /** 따르는 손가락. 없으면 null */
  pointer: number | null
  /** 누른 자리 (화면 좌표) */
  origin: { x: number; y: number }
  /** 끄는 중에 창이 떠서, 이 손가락은 뗄 때까지 무시하는 중인지 */
  paused: boolean
}

/** 끄는 중에 창이 떴다: 멈추고 조이스틱을 숨긴다. 손가락은 계속 붙잡아서 뗄 때까지 무시한다. */
function pause(gesture: Gesture, base: HTMLDivElement | null) {
  gesture.paused = true
  useInputStore.getState().setMoveInput(STOPPED)
  if (base) base.hidden = true
}

/** 손을 뗐다(또는 끊겼다): 멈추고 조이스틱을 숨긴다. */
function finish(gesture: Gesture, base: HTMLDivElement | null) {
  if (gesture.pointer === null) return
  gesture.pointer = null
  gesture.paused = false
  useInputStore.getState().setMoveInput(STOPPED)
  if (base) base.hidden = true
}

/**
 * 휴대폰·태블릿용 조이스틱. 3D 장면의 빈 곳을 손가락으로 누르면 그 자리에 조이스틱이 생기고, 끄는 방향과 거리만큼 걷는다.
 * 손을 떼면 멈추고 사라진다.
 *
 * - 자리를 고정하지 않는다: 왼쪽 아래는 캐릭터·펫 고르기, 오른쪽 아래는 AI 버튼이라 비어 있는 자리가 없고, 어느 손 엄지로도 쓸 수 있다.
 * - 장면 위에 투명한 층을 깔고 그 위에서 시작한 터치만 받는다. 버튼은 이 층보다 위에 있어서 버튼을 누르면 버튼이 눌린다.
 *   이 층이 장면을 덮으므로 3D 물체를 누르는 기능(R3F의 onClick)은 닿지 않는다. 그런 기능을 붙이면 이 층 대신 캔버스에서 터치를 받도록 바꾼다.
 * - 터치와 펜만 받는다. 마우스로 끌면 아무 일도 없다 (키보드로 움직임).
 * - 처음 누른 손가락 하나만 따른다. 장면 위의 두 번째 손가락은 무시하고, 다른 손으로 버튼을 누르는 것은 된다.
 * - 끄는 손가락을 붙잡아서(pointer capture), 버튼 위를 지나가거나 그 위에서 떼도 버튼이 눌리지 않는다.
 * - 이동 입력(moveInput)은 키보드와 같은 값에 쓴다. 손잡이 그림은 React로 다시 그리지 않고 요소를 직접 옮긴다.
 * - 창이 떠 있으면(isWindowOpen) 걷지 않는다. 끄는 중에 창이 뜨면 바로 멈추고, 그 손가락은 뗄 때까지 무시한다
 *   (예: 여행 탭의 지도를 끌어도 아바타가 움직이지 않음, specs/trip.md).
 *
 * @param onStart 조이스틱을 쓰기 시작할 때마다 부른다 (처음 쓰면 "화면을 끌어서 움직여요" 안내를 지움)
 */
export function TouchJoystick({ onStart }: { onStart?: () => void }) {
  const baseRef = useRef<HTMLDivElement>(null)
  const knobRef = useRef<HTMLDivElement>(null)
  const gestureRef = useRef<Gesture>({ pointer: null, origin: { x: 0, y: 0 }, paused: false })

  // 창이 뜨면 바로 멈춘다 (키보드처럼). 다른 탭으로 가면 손가락 신호가 끊기므로 멈춘다.
  useEffect(() => {
    const gesture = gestureRef.current
    const base = baseRef.current
    const unsubscribe = useInputStore.subscribe((state, previous) => {
      if (state.blocked && !previous.blocked && gesture.pointer !== null) pause(gesture, base)
    })
    const onVisibilityChange = () => {
      if (document.hidden) finish(gesture, base)
    }
    document.addEventListener('visibilitychange', onVisibilityChange)
    return () => {
      unsubscribe()
      document.removeEventListener('visibilitychange', onVisibilityChange)
      finish(gesture, base)
    }
  }, [])

  const onPointerDown = (event: PointerEvent<HTMLDivElement>) => {
    const gesture = gestureRef.current
    if (event.pointerType === 'mouse' || gesture.pointer !== null || isWindowOpen()) return
    event.preventDefault()
    event.currentTarget.setPointerCapture(event.pointerId)
    gesture.pointer = event.pointerId
    gesture.origin = { x: event.clientX, y: event.clientY }
    const base = baseRef.current
    if (base) {
      base.style.transform = `translate(${event.clientX}px, ${event.clientY}px)`
      base.hidden = false
    }
    if (knobRef.current) knobRef.current.style.transform = ''
    onStart?.()
  }

  const onPointerMove = (event: PointerEvent<HTMLDivElement>) => {
    const gesture = gestureRef.current
    if (event.pointerId !== gesture.pointer || gesture.paused) return
    if (isWindowOpen()) {
      pause(gesture, baseRef.current)
      return
    }
    const dx = event.clientX - gesture.origin.x
    const dy = event.clientY - gesture.origin.y
    const knob = knobOffset(dx, dy)
    if (knobRef.current) knobRef.current.style.transform = `translate(${knob.x}px, ${knob.y}px)`
    useInputStore.getState().setMoveInput(joystickInput(dx, dy))
  }

  const onPointerEnd = (event: PointerEvent<HTMLDivElement>) => {
    if (event.pointerId === gestureRef.current.pointer) finish(gestureRef.current, baseRef.current)
  }

  return (
    <div
      className={styles.area}
      onPointerDown={onPointerDown}
      onPointerMove={onPointerMove}
      onPointerUp={onPointerEnd}
      onPointerCancel={onPointerEnd}
      onLostPointerCapture={onPointerEnd}
    >
      <div className={styles.base} ref={baseRef} hidden>
        <div className={styles.knob} ref={knobRef} />
      </div>
    </div>
  )
}
