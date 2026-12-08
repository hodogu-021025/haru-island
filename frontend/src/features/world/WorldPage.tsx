import { AvatarPicker } from './AvatarPicker'
import { useLookStore } from './avatar/lookStore'
import { IslandScene } from './IslandScene'
import styles from './WorldPage.module.css'

/**
 * 첫 화면(/): 3D 섬. 화면 전체를 섬이 채우고, 아래에 캐릭터·펫 고르기가 있다.
 *
 * 로그인 화면이 생기기 전이라 캐릭터·펫은 이 브라우저(localStorage)에 기억한 값으로 그린다. 로그인과 실시간 동기화(다른 사람 아바타)가 붙으면
 * 이 화면에서 서버 값과 접속자를 받아 그린다. 토큰을 넣어 서버 저장까지 시험하려면 개발 화면(/dev/world)을 쓴다.
 */
export function WorldPage() {
  const character = useLookStore((state) => state.character)
  const pet = useLookStore((state) => state.pet)
  const change = useLookStore((state) => state.change)
  const look = { character, pet }

  return (
    <main className={styles.page}>
      <IslandScene look={look} />
      <AvatarPicker look={look} onChange={change} />
      <p className={styles.hint}>WASD 또는 방향키로 이동</p>
    </main>
  )
}
