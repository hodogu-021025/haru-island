import { GoogleLogo } from './icons'
import styles from './AuthPage.module.css'

/**
 * 구글 로그인 버튼 자리. 구글 로그인(서버의 /oauth2/authorization/google)은 다음 PR에서 만들어서, 지금은 "준비 중"으로 눌리지 않는다.
 * 모양은 구글 로그인 버튼 지침(흰 바탕, 회색 테두리, 네 가지 색 G)을 따른다.
 */
export function GoogleButton({ label }: { label: string }) {
  return (
    <button type="button" className={styles.google} disabled>
      <GoogleLogo />
      <span>{label}</span>
      <span className={styles.soon}>준비 중</span>
    </button>
  )
}
