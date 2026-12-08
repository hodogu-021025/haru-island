import { useEffect, useRef, useState, type ReactNode } from 'react'
import type { KakaoLatLng, KakaoMap, KakaoMapState, KakaoMaps, KakaoOverlay } from './kakaoMap'
import type { TripPlace } from './tripApi'
import styles from './TripTab.module.css'

/** 장소가 없을 때 보여 줄 범위: 대한민국 전체 */
const KOREA_CENTER = { latitude: 36.4, longitude: 127.8 }
const KOREA_LEVEL = 13
/** 장소 하나를 볼 때의 확대 정도 (축척 약 250m) */
const SINGLE_PLACE_LEVEL = 5
/** 핀이 지도 가장자리에 붙지 않게 둘 여백 (px). 위쪽은 날 고르기 막대가 덮으므로 더 둔다. */
const PADDING = { top: 72, side: 48 }
/** 이동 순서 선. 장소 목록의 동선 점선과 같은 호박색 (--isle-amber) */
const ROUTE_COLOR = '#c47a26'
/** 화면에서 이보다 짧은 구간은 방향 화살표를 숨긴다 (px). 핀(지름 26px)에 가려지거나 핀을 덮지 않게. */
const ARROW_MIN_SEGMENT_PX = 56

/**
 * 고른 날의 장소에 순서 번호 핀을 찍고 순서대로 직선으로 잇는다 (specs/trip.md "화면").
 * 구간마다 가운데에 방향 화살표를 둬서, 동선이 오갈 때도 어느 쪽으로 가는지 보이게 한다.
 * 실제 길찾기 경로는 범위 밖이다.
 *
 * 목록과 이어진다: 목록에서 고른 장소(activePlaceId)는 핀이 초록으로 바뀌고 지도가 그쪽으로 옮겨 가며,
 * 핀을 누르면 onSelectPlace로 목록에 알린다.
 */
export function TripMap({
  kakao,
  places,
  dayNumber,
  activePlaceId,
  onSelectPlace,
  toolbar,
}: {
  kakao: KakaoMapState
  /** 고른 날의 장소, 순서대로 */
  places: TripPlace[]
  dayNumber: number
  activePlaceId: number | null
  onSelectPlace: (placeId: number) => void
  /** 지도 위 왼쪽 위에 얹을 것 (날 고르기) */
  toolbar?: ReactNode
}) {
  const containerRef = useRef<HTMLDivElement>(null)
  // 지도를 만든 뒤 핀을 그리도록 state로 둔다 (ref는 바뀌어도 다시 그리지 않음).
  const [map, setMap] = useState<KakaoMap | null>(null)
  const [route, setRoute] = useState<Route | null>(null)
  // 핀을 누를 때 부를 함수. 핀은 장소가 바뀔 때만 다시 만들므로 최신 함수를 ref로 넘긴다.
  const onSelectRef = useRef(onSelectPlace)
  useEffect(() => {
    onSelectRef.current = onSelectPlace
  }, [onSelectPlace])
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

  // 핀과 선은 장소가 바뀔 때마다 새로 그리고, 범위를 다시 맞춘다.
  useEffect(() => {
    if (!maps || !map) return
    const drawn = drawRoute(maps, map, places, (placeId) => onSelectRef.current(placeId))
    setRoute(drawn)
    return () => {
      drawn.dispose()
      setRoute(null)
    }
  }, [maps, map, places])

  // 고른 장소는 범위를 다시 맞추지 않고 핀 색과 지도 위치만 바꾼다.
  useEffect(() => {
    route?.setActive(activePlaceId)
  }, [route, activePlaceId])

  if (kakao.status === 'error') {
    return (
      <div className={styles.mapFrame}>
        {toolbar && <div className={styles.mapToolbar}>{toolbar}</div>}
        <div className={styles.mapUnavailable} role="note">
          지금은 지도를 불러올 수 없어요.
          <br />
          장소 목록과 편집은 그대로 쓸 수 있어요.
        </div>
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
      {toolbar && <div className={styles.mapToolbar}>{toolbar}</div>}
      {route && places.length > 0 && (
        <button type="button" className={styles.mapFit} onClick={() => route.showAll()}>
          전체 보기
        </button>
      )}
      {kakao.status === 'loading' && <p className={styles.mapNote}>지도를 불러오는 중…</p>}
      {kakao.status === 'ready' && places.length === 0 && (
        <p className={styles.mapNote}>{dayNumber}일째에 담은 장소가 없어요</p>
      )}
    </div>
  )
}

type Route = {
  /** 고른 장소의 핀을 강조하고, 화면 밖이면 그쪽으로 옮긴다. null이면 강조를 끈다. */
  setActive: (placeId: number | null) => void
  /** 그날 장소가 모두 보이게 범위를 다시 맞춘다 (핀을 눌러 확대한 뒤 돌아갈 때). */
  showAll: () => void
  dispose: () => void
}

/** 핀·선·방향 화살표를 그리고 범위를 맞춘다. */
function drawRoute(
  maps: KakaoMaps,
  map: KakaoMap,
  places: TripPlace[],
  onSelect: (placeId: number) => void,
): Route {
  const path = places.map((place) => new maps.LatLng(place.latitude, place.longitude))
  let pins: KakaoOverlay[] = []
  let pinElements: { element: HTMLElement; placeIds: number[] }[] = []
  let drawnKey = ''
  let activeId: number | null = null

  const paintActive = () => {
    pinElements.forEach(({ element, placeIds }) => {
      element.classList.toggle(
        styles.pinActive ?? '',
        activeId !== null && placeIds.includes(activeId),
      )
    })
  }

  // 선은 핀과 같은 자리를 잇는다. 묶인 핀은 첫 장소 자리에 그리므로, 선도 묶음끼리 이어야
  // 묶음 안의 다른 장소 쪽으로 선 끝이 핀 밖으로 삐져나오지 않는다. 묶음이 바뀔 때마다 다시 정한다.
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
  let arrows: {
    element: HTMLElement
    overlay: KakaoOverlay
    from: KakaoLatLng
    to: KakaoLatLng
  }[] = []

  // 구간마다 가운데에 화살표를 둔다. 각도와 숨김은 화면 좌표로 정하므로 idle마다 다시 맞춘다.
  const drawRouteLine = (groups: number[][]) => {
    const anchorOf = new Map<number, number>()
    groups.forEach((group) => group.forEach((index) => anchorOf.set(index, group[0]!)))
    // 순서대로 지나는 핀 자리. 같은 묶음 안에서 이어지는 장소는 한 자리로 본다.
    const stops: KakaoLatLng[] = []
    let previous = -1
    path.forEach((_, index) => {
      const anchor = anchorOf.get(index)!
      if (anchor !== previous) stops.push(path[anchor]!)
      previous = anchor
    })
    line?.setPath(stops)
    arrows.forEach(({ overlay }) => overlay.setMap(null))
    arrows = stops.slice(1).map((to, index) => {
      const from = stops[index]!
      const element = arrowElement()
      const overlay = new maps.CustomOverlay({
        position: new maps.LatLng(
          (from.getLat() + to.getLat()) / 2,
          (from.getLng() + to.getLng()) / 2,
        ),
        content: element,
        xAnchor: 0.5,
        yAnchor: 0.5,
        zIndex: 0,
        map,
      })
      return { element, overlay, from, to }
    })
  }

  // 지금 확대 정도에서 겹치는 핀을 묶어 다시 그린다. 묶음이 그대로면(지도를 옮기기만 함) 그리지 않는다.
  const drawPins = () => {
    const groups = groupOverlapping(map, path)
    const key = groups.map((group) => group.join(',')).join('|')
    if (key === drawnKey) return
    drawnKey = key
    pins.forEach((pin) => pin.setMap(null))
    pinElements = []
    pins = groups.map((group) => {
      const members = group.map((index) => ({ order: index + 1, place: places[index]! }))
      const element = pinElement(members, () => {
        zoomTo(
          maps,
          map,
          group.map((index) => path[index]!),
        )
        if (members.length === 1) onSelect(members[0]!.place.id)
      })
      pinElements.push({ element, placeIds: members.map((member) => member.place.id) })
      return new maps.CustomOverlay({
        position: path[group[0]!]!,
        content: element,
        yAnchor: 0.5,
        zIndex: 1,
        map,
      })
    })
    drawRouteLine(groups)
    paintActive()
  }

  const placeArrows = () => {
    const projection = map.getProjection()
    arrows.forEach(({ element, from, to }) => {
      const a = projection.containerPointFromCoords(from)
      const b = projection.containerPointFromCoords(to)
      const dx = b.x - a.x
      const dy = b.y - a.y
      element.hidden = Math.hypot(dx, dy) < ARROW_MIN_SEGMENT_PX
      element.style.transform = `rotate(${Math.atan2(dy, dx)}rad)`
    })
  }

  const onIdle = () => {
    drawPins()
    placeArrows()
  }

  const showAll = () => {
    const [first] = path
    if (path.length === 1 && first) {
      map.setLevel(SINGLE_PLACE_LEVEL)
      map.setCenter(first)
    } else if (path.length > 1) {
      fitBounds(maps, map, path)
    }
  }

  map.relayout()
  showAll()
  onIdle()
  maps.event.addListener(map, 'idle', onIdle)

  return {
    setActive: (placeId) => {
      activeId = placeId
      paintActive()
      const index = places.findIndex((place) => place.id === placeId)
      const point = path[index]
      if (point) map.panTo(point)
    },
    showAll,
    dispose: () => {
      maps.event.removeListener(map, 'idle', onIdle)
      pins.forEach((pin) => pin.setMap(null))
      arrows.forEach(({ overlay }) => overlay.setMap(null))
      line?.setMap(null)
    },
  }
}

function fitBounds(maps: KakaoMaps, map: KakaoMap, points: KakaoLatLng[]) {
  const bounds = new maps.LatLngBounds()
  points.forEach((point) => bounds.extend(point))
  map.setBounds(bounds, PADDING.top, PADDING.side, PADDING.side, PADDING.side)
}

/**
 * 화면에서 핀끼리 이만큼(px) 가까우면 겹친 것으로 본다. 핀 지름(26px)보다 조금 작게 잡아,
 * 살짝 닿는 정도는 따로 두고 번호가 가려질 만큼 겹칠 때만 묶는다.
 */
const OVERLAP_PX = 22

/**
 * 순서대로 보면서, 이미 만든 묶음의 첫 핀과 가까우면 그 묶음에 넣는다. 묶음은 장소 index 목록이고 첫 핀 자리에 그린다.
 * 화면 좌표로 계산하므로 확대·축소할 때마다 다시 부른다.
 */
function groupOverlapping(map: KakaoMap, path: KakaoLatLng[]): number[][] {
  const projection = map.getProjection()
  const points = path.map((latLng) => projection.containerPointFromCoords(latLng))
  const groups: number[][] = []
  points.forEach((point, index) => {
    const group = groups.find((members) => {
      const anchor = points[members[0]!]!
      return Math.hypot(anchor.x - point.x, anchor.y - point.y) < OVERLAP_PX
    })
    if (group) group.push(index)
    else groups.push([index])
  })
  return groups
}

/** 묶음 핀 글자: "1", "1·2", "1·2·3", 넷 이상은 "1·2 +2" */
function pinLabel(orders: number[]): string {
  if (orders.length <= 3) return orders.join('·')
  return `${orders[0]}·${orders[1]} +${orders.length - 2}`
}

function pinElement(
  members: { order: number; place: TripPlace }[],
  onClick: () => void,
): HTMLElement {
  // 장소 이름은 사용자 입력처럼 다룬다: innerHTML이 아니라 글자로만 넣는다.
  const pin = document.createElement('div')
  pin.textContent = pinLabel(members.map((member) => member.order))
  pin.title = members.map((member) => `${member.order}. ${member.place.name}`).join('\n')
  pin.className =
    members.length === 1 ? (styles.pin ?? '') : `${styles.pin ?? ''} ${styles.pinGroup ?? ''}`
  pin.addEventListener('click', onClick)
  return pin
}

/**
 * 방향 표시: 흰 동그라미 안에 오른쪽(→)을 향한 꺾쇠. 동그라미 가운데가 구간 가운데에 오고,
 * 구간 각도만큼 돌려서 꺾쇠가 선을 따라 가리키게 한다 (돌려도 동그라미 모양은 그대로).
 */
function arrowElement(): HTMLElement {
  const svgNs = 'http://www.w3.org/2000/svg'
  const element = document.createElement('div')
  element.className = styles.routeArrow ?? ''
  element.setAttribute('aria-hidden', 'true')
  const svg = document.createElementNS(svgNs, 'svg')
  svg.setAttribute('viewBox', '0 0 20 20')
  const chevron = document.createElementNS(svgNs, 'path')
  // 꺾쇠의 가로 폭(7.5~12.5)의 가운데가 동그라미 가운데(10)에 오게 그린다.
  chevron.setAttribute('d', 'M7.5 5.5 L12.5 10 L7.5 14.5')
  svg.append(chevron)
  element.append(svg)
  return element
}

/**
 * 핀을 누르면 확대한다. 장소 하나면 그 자리를 가운데 두고 동네가 보이는 정도로(이미 더 가까우면 그대로),
 * 묶음이면 그 장소들만 화면에 담는다. 같은 자리의 묶음은 더 확대해도 나뉘지 않는다.
 */
function zoomTo(maps: KakaoMaps, map: KakaoMap, points: KakaoLatLng[]) {
  const [only] = points
  if (points.length === 1 && only) {
    map.setLevel(Math.min(map.getLevel(), SINGLE_PLACE_LEVEL))
    map.setCenter(only)
    return
  }
  fitBounds(maps, map, points)
}
