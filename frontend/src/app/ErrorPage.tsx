import { useRouteError } from 'react-router'
import styles from './CenteredPage.module.css'

/**
 * 화면을 그리다 오류가 났을 때 보여 준다 (라우터의 errorElement).
 *
 * 없으면 React Router의 기본 화면("Unexpected Application Error!"와 영어 스택)이 화면 전체를 덮는다. 3D 모델을 받지 못했거나
 * WebGL을 쓸 수 없는 기기, 배포 직후 옛 화면이 없어진 조각 파일을 찾을 때 여기로 온다. 대부분 새로고침하면 풀린다.
 * 오류 내용은 화면에 보이지 않고 개발자 도구 콘솔에만 남긴다.
 */
export function ErrorPage() {
  const error = useRouteError()
  console.error(error)
  return (
    <main className={styles.page}>
      <h1 className={styles.title}>화면을 불러오지 못했어요</h1>
      <p className={styles.text}>
        잠시 후 새로고침해 주세요. 계속되면 다른 브라우저로 열어 보세요.
      </p>
      <div className={styles.actions}>
        <button type="button" className={styles.button} onClick={() => window.location.reload()}>
          새로고침
        </button>
        {/* 라우터가 멈춘 상태일 수 있어 Link가 아니라 주소 이동으로 처음 화면을 다시 받는다. */}
        <a href="/" className={styles.subButton}>
          처음으로
        </a>
      </div>
    </main>
  )
}
