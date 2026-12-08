import { useEffect, useRef, useState } from 'react'
import type { KakaoMap, KakaoMapState, KakaoMaps } from './kakaoMap'
import type { TripPlace } from './tripApi'
import styles from './TripTab.module.css'

/** 장소가 없을 때 보여 줄 범위: 대한민국 전체 */
const KOREA_CENTER = { latitude: 36.4, longitude: 127.8 }
const KOREA_LEVEL = 13
/** 장소가 하나면 범위를 맞출 수 없어 이 정도로 가까이 본다 */
const SINGLE_PLACE_LEVEL = 5
/** 핀이 지도 가장자리에 붙지 않게 둘 여백 (px) */
const BOUNDS_PADDING = 48
/** 이동 순서 선. 장소 목록의 동선 점선과 같은 호박색 (--isle-amber) */
const ROUTE_COLOR = '#c47a26'

/**
 * 고른 날의 장소에 순서 번호 핀을 찍고 순서대로 직선으로 잇는다 (specs/trip.md "화면").
 * 실제 길찾기 경로는 범위 밖이다.
 */
export function TripMap({
  kakao,
  places,
  dayNumber,
}: {
  kakao: KakaoMapState
  /** 고른 날의 장소, 순서대로 */
  places: TripPlace[]
  dayNumber: number
}) {
  const containerRef = useRef<HTMLDivElement>(null)
  // 지도를 만든 뒤 핀을 그리도록 state로 둔다 (ref는 바뀌어도 다시 그리지 않음).
  const [map, setMap] = useState<KakaoMap | null>(null)
  const maps = kakao.status === 'ready' ? kakao.maps : null

  // 지도는 한 번 만든다. 크기가 바뀌면(모바일 회전, 모달 크기) relayout으로 회색 빈 지도를 막는다.
  useEffect(() => {
    const container = containerRef.current
    if (!maps || !container) return
    const created = new maps.Map(container, {
      center: new maps.LatLng(KOREA_CENTER.latitude, KOREA_CENTER.longitude),
      level: KOREA_LEVEL,
    })
    setMap(created)
    const observer = new ResizeObserver(() => created.relayout())
    observer.observe(container)
    return () => {
      observer.disconnect()
      setMap(null)
      // SDK에 지도를 없애는 함수가 없어 그린 것을 비운다 (StrictMode에서 두 번 만들 때 겹치지 않게).
      container.replaceChildren()
    }
  }, [maps])

  // 핀과 선은 장소가 바뀔 때마다 새로 그린다.
  useEffect(() => {
    if (!maps || !map) return
    return drawRoute(maps, map, places)
  }, [maps, map, places])

  if (kakao.status === 'error') {
    return (
      <div className={styles.map} role="note">
        지금은 지도를 불러올 수 없어요. 장소 목록과 편집은 그대로 쓸 수 있어요.
      </div>
    )
  }

  return (
    <div className={styles.mapFrame}>
      <div
        ref={containerRef}
        className={styles.mapCanvas}
        role="region"
        aria-label={`${dayNumber}일째 지도`}
      />
      {kakao.status === 'loading' && <p className={styles.mapNote}>지도를 불러오는 중…</p>}
      {kakao.status === 'ready' && places.length === 0 && (
        <p className={styles.mapNote}>{dayNumber}일째에 담은 장소가 없어요.</p>
      )}
    </div>
  )
}

/** 핀·선을 그리고 범위를 맞춘다. 돌려준 함수로 지운다. */
function drawRoute(maps: KakaoMaps, map: KakaoMap, places: TripPlace[]): () => void {
  const path = places.map((place) => new maps.LatLng(place.latitude, place.longitude))
  const pins = places.map((place, index) => {
    // 장소 이름은 사용자 입력처럼 다룬다: innerHTML이 아니라 글자로만 넣는다.
    const pin = document.createElement('div')
    pin.className = styles.pin ?? ''
    pin.textContent = String(index + 1)
    pin.title = place.name
    return new maps.CustomOverlay({
      position: new maps.LatLng(place.latitude, place.longitude),
      content: pin,
      yAnchor: 0.5,
      zIndex: 1,
      map,
    })
  })
  const line =
    path.length > 1
      ? new maps.Polyline({
          path,
          strokeWeight: 3,
          strokeColor: ROUTE_COLOR,
          strokeOpacity: 0.85,
          strokeStyle: 'shortdash',
          map,
        })
      : null

  map.relayout()
  const [first] = path
  if (path.length === 1 && first) {
    map.setLevel(SINGLE_PLACE_LEVEL)
    map.setCenter(first)
  } else if (path.length > 1) {
    const bounds = new maps.LatLngBounds()
    path.forEach((point) => bounds.extend(point))
    map.setBounds(bounds, BOUNDS_PADDING, BOUNDS_PADDING, BOUNDS_PADDING, BOUNDS_PADDING)
  }

  return () => {
    pins.forEach((pin) => pin.setMap(null))
    line?.setMap(null)
  }
}
