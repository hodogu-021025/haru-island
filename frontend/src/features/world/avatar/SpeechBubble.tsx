import { Html } from '@react-three/drei'
import styles from './SpeechBubble.module.css'
import { useFadeOut } from './useFadeOut'

/**
 * 이름표 위로 말풍선 아래 끝까지의 높이 (m). 이름표 알약(글자 0.3 + 위아래 여백 0.1)이 머리 위 0.15에서 시작하므로, 그 위에 조금 띄운다.
 */
const ABOVE_HEAD = 0.75

/**
 * 장면과 같은 층(z-index 0)에 둔다. drei Html의 기본 z-index는 아주 커서, 그대로 두면 채팅창·오른쪽 위 버튼은 물론 창(캘린더·AI
 * 섬지기는 z-index 100, 상점·공지·문의는 브라우저의 top layer) 위로도 올라온다. 0이면 겹치는 순서가 DOM 순서를 따라서, 장면 바로
 * 뒤에 오는 화면 버튼·안내·채팅창 아래에 그려진다 (WorldPage.module.css 자리표의 "겹치는 순서").
 */
const Z_INDEX_RANGE: [number, number] = [0, 0]

/** 말이나 점이 사라질 때 흐려지는 시간 (ms). SpeechBubble.module.css의 .leaving 애니메이션 길이와 같다. */
const FADE_OUT_MS = 200

/** 말풍선 내용을 나타내는 글자 (Html의 key). 쓰는 중이면 TYPING, 말이면 TEXT_PREFIX 뒤에 말. 앞을 나눠 서로 겹치지 않는다. */
const TYPING = 'typing'
const TEXT_PREFIX = 'text:'

/**
 * 아바타 머리 위의 근접 말풍선 (specs/chat.md "말풍선·이름표 렌더링 성능").
 *
 * - 말이 있을 때만 drei Html을 붙인다. 없으면 아무것도 그리지 않아서, 매 프레임 DOM을 옮기는 비용이 말하는 동안(약 4초)만 든다.
 * - 말이 없고 채팅을 쓰는 중이면 "• • •" 말풍선을 띄운다. 점이 하나씩 차례로 올라갔다 내려온다 (움직임 줄이기 설정이면 멈춤).
 *   말이 있으면 말이 먼저다. 말이 사라진 뒤에도 계속 쓰고 있으면 다시 점이 뜬다.
 * - 나타날 때 살짝 떠오르고, 사라질 때는(말, 점 모두) FADE_OUT_MS 동안 흐려지며 내려간 뒤 떼어 낸다 (useFadeOut).
 * - 아바타 group 안에 두면 아바타를 따라간다. Html은 늘 화면을 보고 있으므로 Billboard가 필요 없다.
 * - 내용은 글자로만 넣는다 (HTML로 그리지 않음).
 * - 누르기를 막지 않는다: 말풍선 밑의 장면을 끌어 움직일 수 있게 한다.
 *
 * @param text 띄울 말 (chat의 useBubble). null이면 쓰는 중 표시만 본다
 * @param typing 채팅 입력칸에 쓰는 중인지 (chat의 useTyping). 말이 없을 때만 "• • •"로 보인다
 * @param headTop 아바타 기준점(발)에서 머리 꼭대기까지 (m). 이름표와 같은 값
 * @param lift 말풍선을 화면에서 더 올릴 높이 (px). 회의 구도에서 머리 위 영상에 가리지 않게 그 높이만큼 올린다 (기본 0)
 */
export function SpeechBubble({
  text,
  typing = false,
  headTop,
  lift = 0,
}: {
  text: string | null
  typing?: boolean
  headTop: number
  lift?: number
}) {
  const content = text !== null ? TEXT_PREFIX + text : typing ? TYPING : null
  const { shown, leaving } = useFadeOut(content, FADE_OUT_MS)
  if (shown === null) return null
  const bubble = leaving ? `${styles.bubble} ${styles.leaving}` : styles.bubble
  return (
    <Html
      position={[0, headTop + ABOVE_HEAD, 0]}
      zIndexRange={Z_INDEX_RANGE}
      pointerEvents="none"
      // 내용이 바뀌면(다른 말, 말 ↔ 점) 다시 붙여 나타나는 움직임을 다시 튼다.
      // 사라지는 동안에는 같은 key라 떼었다 붙이지 않고, 클래스만 바꿔 사라지는 움직임을 튼다.
      key={shown}
    >
      {/* 올릴 높이는 감싸개에 건다. 말풍선 자신의 transform은 나타나고 사라지는 움직임이 쓴다. */}
      <div style={lift > 0 ? { transform: `translateY(-${lift}px)` } : undefined}>
        {shown === TYPING ? (
          <p className={`${bubble} ${styles.typing}`} role="img" aria-label="채팅 입력 중">
            <span className={styles.dot} />
            <span className={styles.dot} />
            <span className={styles.dot} />
          </p>
        ) : (
          <p className={bubble}>{shown.slice(TEXT_PREFIX.length)}</p>
        )}
      </div>
    </Html>
  )
}
