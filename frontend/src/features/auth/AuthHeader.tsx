import '@fontsource/fredoka/latin-600.css'
import styles from './AuthPage.module.css'

/** 파도 아랫선(맨 앞 파도). 하늘을 이 선까지만 칠해서, 그 아래는 카드 바탕이 그대로 보여 입력 부분과 이어진다. */
const SKY =
  'M-20 0 L380 0 L380 200 Q360 208 340 200 Q320 192 300 200 Q280 208 260 200 Q240 192 220 200 Q200 208 180 200 ' +
  'Q160 192 140 200 Q120 208 100 200 Q80 192 60 200 Q40 208 20 200 Q0 192 -20 200 Z'

/**
 * 로그인·가입 카드 맨 위 그림: 파스텔 하늘에 HARU 글자, 각진 섬, 그 아랫부분을 덮는 파도.
 *
 * 파도 두 겹은 반대 방향(위 겹은 왼쪽, 아래 겹은 오른쪽)으로 천천히 흐른다. 각 겹은 화면보다 넓게 그려 두고 파장 하나만큼 움직인 뒤
 * 처음으로 돌아가서 이음매가 보이지 않는다. 움직임 줄이기를 켠 사용자에게는 멈춰 있다 (AuthPage.module.css).
 * 글자는 꾸밈이라 화면 낭독기는 읽지 않는다. 화면 제목은 카드의 h1이 맡는다.
 */
export function AuthHeader() {
  return (
    <div className={styles.header} aria-hidden="true">
      <svg viewBox="0 0 360 224" width="360" height="224" focusable="false">
        <defs>
          <clipPath id="auth-header-sky">
            <path d={SKY} />
          </clipPath>
        </defs>
        <g clipPath="url(#auth-header-sky)">
          <rect x="-20" y="0" width="400" height="224" fill="#cfe6f6" opacity="0.85" />
          <text x="180" y="78" textAnchor="middle" className={styles.logo}>
            HARU
          </text>
          <polygon points="92,178 178,100 158,178" fill="#9fe0c2" />
          <polygon points="158,178 178,100 208,178" fill="#bdeed6" />
          <polygon points="208,178 178,100 230,130 270,178" fill="#8ad6b3" />
          <polygon points="216,178 238,124 270,178" fill="#aee8cc" />
          <polygon points="178,100 192,118 170,138" fill="#e2f8ec" />
          <polygon points="238,124 246,138 230,144" fill="#d6f5e6" />
          <g className={styles.waveLeft}>
            <path
              d="M-180 162 Q-157.5 153 -135 162 T-90 162 T-45 162 T0 162 T45 162 T90 162 T135 162 T180 162 T225 162 T270 162 T315 162 T360 162 T405 162 T450 162 T495 162 T540 162 L540 224 L-180 224 Z"
              fill="#b9dcf4"
              opacity="0.8"
            />
          </g>
          <g className={styles.waveRight}>
            <path
              d="M-144 180 Q-126 172 -108 180 T-72 180 T-36 180 T0 180 T36 180 T72 180 T108 180 T144 180 T180 180 T216 180 T252 180 T288 180 T324 180 T360 180 T396 180 T432 180 T468 180 T504 180 T540 180 L540 224 L-144 224 Z"
              fill="#dcedfa"
              opacity="0.92"
            />
          </g>
        </g>
      </svg>
    </div>
  )
}
