import { Html } from '@react-three/drei'
import styles from './SpeechBubble.module.css'

/**
 * 이름표 위로 말풍선 아래 끝까지의 높이 (m). 이름표 알약(글자 0.3 + 위아래 여백 0.1)이 머리 위 0.15에서 시작하므로, 그 위에 조금 띄운다.
 */
const ABOVE_HEAD = 0.75

/**
 * 장면과 같은 층(z-index 0)에 둔다. drei Html의 기본 z-index는 아주 커서, 그대로 두면 채팅창·세로 줄 버튼은 물론 창(캘린더·AI
 * 섬지기는 z-index 100, 상점·공지·문의는 브라우저의 top layer) 위로도 올라온다. 0이면 겹치는 순서가 DOM 순서를 따라서, 장면 바로
 * 뒤에 오는 화면 버튼·안내·채팅창 아래에 그려진다 (WorldPage.module.css 자리표의 "겹치는 순서").
 */
const Z_INDEX_RANGE: [number, number] = [0, 0]

/**
 * 아바타 머리 위의 근접 말풍선 (specs/chat.md "말풍선·이름표 렌더링 성능").
 *
 * - 말이 있을 때만 drei Html을 붙인다. 없으면 아무것도 그리지 않아서, 매 프레임 DOM을 옮기는 비용이 말하는 동안(약 4초)만 든다.
 * - 아바타 group 안에 두면 아바타를 따라간다. Html은 늘 화면을 보고 있으므로 Billboard가 필요 없다.
 * - 내용은 글자로만 넣는다 (HTML로 그리지 않음).
 * - 누르기를 막지 않는다: 말풍선 밑의 장면을 끌어 움직일 수 있게 한다.
 *
 * @param text 띄울 말 (chat의 useBubble). null이면 그리지 않는다
 * @param headTop 아바타 기준점(발)에서 머리 꼭대기까지 (m). 이름표와 같은 값
 */
export function SpeechBubble({ text, headTop }: { text: string | null; headTop: number }) {
  if (text === null) return null
  return (
    <Html
      position={[0, headTop + ABOVE_HEAD, 0]}
      zIndexRange={Z_INDEX_RANGE}
      pointerEvents="none"
      // 같은 사람이 다른 말을 하면 다시 붙여 나타나는 움직임을 다시 튼다.
      key={text}
    >
      <p className={styles.bubble}>{text}</p>
    </Html>
  )
}
