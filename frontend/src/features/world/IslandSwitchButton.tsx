import { useEffect, useRef, useState } from 'react'
import { SwitchIcon } from './railIcons'
import styles from './WorldPage.module.css'

/**
 * 누른 뒤 이만큼 다시 누르지 못한다 (ms). 섬을 옮길 때마다 서버가 두 섬에 퇴장·입장을 알려서, 연달아 누르면 다른 사람 화면에서
 * 내 아바타가 깜빡인다. 입장 메시지에는 횟수 제한이 없다.
 */
const COOLDOWN_MS = 1000

/**
 * 오른쪽 세로 줄의 [섬 이동] 동그라미 버튼. 섬이 둘(내 섬, 초대받은 섬)일 때만 섬 화면이 붙인다.
 *
 * 잠깐 막을 때는 disabled 대신 aria-disabled를 쓴다: disabled가 되면 브라우저가 초점을 빼서, 키보드로 누른 사람이 자리를 잃고
 * 화면 낭독기도 바뀐 섬 이름을 버튼에서 듣지 못한다.
 *
 * @param destination 옮겨 갈 섬 이름. 화면 낭독기에 "섬 이동, 갈 섬 ‹이름›"으로 읽게 한다. 이름표에 보이는 "섬 이동"을 앞에 두어
 *   음성으로 "섬 이동 눌러"라고 말해도 찾게 하고, 이름 뒤에 조사를 붙이지 않아 이름이 바뀌어도 어색하지 않다
 * @param disabled 창이 떠 있을 때
 */
export function IslandSwitchButton({
  destination,
  disabled,
  onMove,
}: {
  destination: string
  disabled: boolean
  onMove: () => void
}) {
  const [cooling, setCooling] = useState(false)
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null)
  useEffect(
    () => () => {
      if (timerRef.current) clearTimeout(timerRef.current)
    },
    [],
  )

  const move = () => {
    if (cooling) return
    onMove()
    setCooling(true)
    timerRef.current = setTimeout(() => setCooling(false), COOLDOWN_MS)
  }

  return (
    <button
      type="button"
      className={styles.railButton}
      onClick={move}
      disabled={disabled}
      aria-disabled={cooling || undefined}
      aria-label={`섬 이동, 갈 섬 ${destination}`}
    >
      <SwitchIcon />
    </button>
  )
}
