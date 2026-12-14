/**
 * 로그인 뒤 돌아갈 주소(?next=). 다른 사이트로 보내는 데 쓰이지 않게 이 앱 안의 경로만 받는다 ("/"로 시작하고 "//"·"/\"는 아님).
 */
export function safeNextPath(next: string | null): string {
  if (!next || !next.startsWith('/') || next.startsWith('//') || next.startsWith('/\\')) return '/'
  return next
}

/** 지금 주소를 next로 담은 로그인 주소. */
export function loginPathFor(pathname: string, search: string): string {
  const here = pathname + search
  return here === '/' ? '/login' : `/login?next=${encodeURIComponent(here)}`
}
