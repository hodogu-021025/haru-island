import axios from 'axios'

/**
 * 모든 API 호출이 쓰는 Axios 인스턴스. 기능 코드에서 axios를 직접 가져오지 않는다 (ESLint가 막음).
 *
 * - baseURL은 상대 경로라서, 로컬(Vite proxy)과 배포(CloudFront)에서 코드를 바꾸지 않는다.
 * - withCredentials: Refresh 쿠키가 재발급·로그아웃 요청에 함께 가게 한다.
 * - Access Token을 붙이고 만료 시 재발급하는 처리는 로그인 기능에서 이 파일에 추가한다.
 * - timeout 10초는 기본값이다. AI 섬지기처럼 오래 걸리는 요청은 요청마다 늘린다 (apiClient.post(url, body, { timeout: 30_000 })).
 */
export const apiClient = axios.create({
  baseURL: '/api',
  withCredentials: true,
  timeout: 10_000,
})
