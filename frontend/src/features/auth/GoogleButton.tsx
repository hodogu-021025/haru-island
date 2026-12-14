import { GoogleLogo } from './icons'
import { saveOAuthNext } from './oauthNext'
import styles from './AuthPage.module.css'

/** 서버의 구글 로그인 시작 경로. 로컬에서는 Vite proxy, 배포에서는 CloudFront가 백엔드로 넘긴다. */
const GOOGLE_LOGIN_PATH = '/oauth2/authorization/google'

/**
 * 구글로 로그인·가입 (specs/auth.md "구글 로그인"). 페이지를 통째로 구글로 이동한다 (API 호출이 아님).
 *
 * 돌아오면 서버가 처음 온 구글 계정은 /oauth/nickname, 가입된 계정은 /oauth/callback으로 보낸다. 로그인과 가입이 같은 흐름이라
 * 두 화면의 버튼은 글자만 다르다. 모양은 구글 로그인 버튼 지침(흰 바탕, 회색 테두리, 네 가지 색 G)을 따른다.
 *
 * @param next 로그인 뒤 돌아갈 주소
 */
export function GoogleButton({ label, next }: { label: string; next: string }) {
  const start = () => {
    saveOAuthNext(next)
    window.location.assign(GOOGLE_LOGIN_PATH)
  }

  return (
    <button type="button" className={styles.google} onClick={start}>
      <GoogleLogo />
      <span>{label}</span>
    </button>
  )
}
