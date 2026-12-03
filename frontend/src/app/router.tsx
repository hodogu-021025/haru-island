import { createBrowserRouter } from 'react-router'
import { HomePage } from './HomePage'
import { NotFoundPage } from './NotFoundPage'

/**
 * 화면 주소 목록. 기능 화면은 각 기능 폴더의 index.ts가 내보낸 컴포넌트를 여기에 붙인다.
 *
 * 배포에서는 CloudFront Function이 확장자 없는 주소를 index.html로 바꿔서, 이 주소들로 새로고침해도 404가 나지 않는다.
 */
export const router = createBrowserRouter([
  { path: '/', element: <HomePage /> },
  { path: '*', element: <NotFoundPage /> },
])
