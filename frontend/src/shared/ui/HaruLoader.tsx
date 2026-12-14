import styles from './HaruLoader.module.css'

type Props = {
  /** 화면 낭독기가 읽을 문구 (예: "저장하는 중"). 화면에는 HARU만 보인다. */
  label: string
  /** page: 화면 전체를 받을 때. block: 창·목록 안. inline: 버튼·글줄 안 (둘레 글자 크기를 따른다) */
  size?: 'page' | 'block' | 'inline'
  /** onColor: 색이 칠해진 버튼 안. 기본은 흰 바탕용 */
  tone?: 'default' | 'onColor'
}

/**
 * 앱의 로딩 표시 하나. "HARU" 글자가 왼쪽부터 초록으로 차오르기를 되풀이한다. 움직임 줄이기를 켜면 초록 글자로 멈춰 있다.
 *
 * 무엇을 기다리는지는 label로 화면 낭독기에 알린다. 버튼 안(inline)에서는 버튼 이름이 label이 되므로 따로 알리지 않고,
 * 그 밖에는 role="status"로 알린다.
 */
export function HaruLoader({ label, size = 'block', tone = 'default' }: Props) {
  return (
    <span
      className={`${styles.loader} ${styles[size]} ${styles[tone]}`}
      role={size === 'inline' ? undefined : 'status'}
    >
      <span className={styles.word} aria-hidden="true">
        HARU
        <svg className={styles.art}>
          <text className={styles.base} x="0" y="50%" dominantBaseline="central">
            HARU
          </text>
          <text className={styles.fill} x="0" y="50%" dominantBaseline="central">
            HARU
          </text>
        </svg>
      </span>
      <span className={styles.srOnly}>{label}</span>
    </span>
  )
}
