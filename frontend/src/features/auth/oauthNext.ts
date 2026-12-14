import { safeNextPath } from './nextPath'

/*
 * 구글 로그인 뒤 돌아갈 주소. 구글을 거쳐 오는 동안 주소의 ?next=가 사라지므로, 떠나기 전에 sessionStorage(이 탭에만)에 적어 둔다.
 * 토큰이 아니라 이 앱 안의 경로라서 저장해도 된다. 꺼낼 때 다시 안전한 경로인지 확인한다.
 */

const KEY = 'haru.oauthNext'

export function saveOAuthNext(next: string): void {
  try {
    sessionStorage.setItem(KEY, next)
  } catch {
    // 저장소를 쓸 수 없는 브라우저(사생활 보호 모드 등): 로그인 뒤 섬으로 간다.
  }
}

/** 지우지 않고 본다. 구글 로그인이 실패해 로그인 화면으로 돌아왔을 때 다시 시도할 주소로 쓴다. 없으면 null. */
export function peekOAuthNext(): string | null {
  try {
    return sessionStorage.getItem(KEY)
  } catch {
    return null
  }
}

/** 꺼내면서 지운다. 없으면 섬("/"). */
export function takeOAuthNext(): string {
  try {
    const next = sessionStorage.getItem(KEY)
    sessionStorage.removeItem(KEY)
    return safeNextPath(next)
  } catch {
    return '/'
  }
}
