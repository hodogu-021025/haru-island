import { AdminPage } from './AdminPage'

/**
 * 개발용 화면 (http://localhost:5173/dev/admin). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 프론트 로그인(토큰 붙이기)이 아직 없어서 권한 확인을 건너뛴다. 실제 /admin은 AdminPage를 그대로 붙인다.
 */
export function DevPage() {
  return <AdminPage skipAuthCheck />
}
