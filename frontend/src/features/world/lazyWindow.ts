import { createElement, lazy, type ComponentType } from 'react'
import { WindowLoadFailed } from './WindowLoading'

/*
 * 3D 화면 위에 띄우는 다른 기능의 창(캘린더, AI 섬지기)을 처음 열 때 받는다. 섬 화면의 첫 로딩에 싣지 않는다.
 * 받는 동안은 WindowLoading으로 감싸 안내를 띄운다.
 *
 * 받지 못하면(배포로 파일 이름이 바뀜, 네트워크) 화면 가운데에 안내와 [닫기]를 띄운다. lazy는 실패도 기억하므로 새로고침해야 다시 받는다.
 */

/**
 * @param load 창 컴포넌트를 받는 함수 (예: `() => import('@/features/calendar').then((m) => m.CalendarModal)`)
 * @param failedMessage 받지 못했을 때 보여 줄 문장
 */
export function lazyWindow<P extends { onClose: () => void }>(
  load: () => Promise<ComponentType<P>>,
  failedMessage: string,
) {
  const LoadFailed: ComponentType<P> = ({ onClose }) =>
    createElement(WindowLoadFailed, { message: failedMessage, onClose })
  return lazy<ComponentType<P>>(() =>
    load().then(
      (component) => ({ default: component }),
      () => ({ default: LoadFailed }),
    ),
  )
}
