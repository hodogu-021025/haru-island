import { useEffect, useRef, useState, type ReactNode } from 'react'
import type {
  KakaoCustomOverlay,
  KakaoLatLng,
  KakaoMap,
  KakaoMapState,
  KakaoMaps,
  KakaoPolyline,
} from './kakaoMap'
import type { TripPlace } from './tripApi'
import styles from './TripTab.module.css'
import { HaruLoader } from '@/shared/ui'

/** 장소가 없을 때 보여 줄 범위: 대한민국 전체 */
const KOREA_CENTER = { latitude: 36.4, longitude: 127.8 }
const KOREA_LEVEL = 13
/** 장소 하나를 볼 때의 확대 정도 (축척 약 250m) */
const SINGLE_PLACE_LEVEL = 5
/** 핀이 지도 가장자리에 붙지 않게 둘 여백 (px). 위쪽은 날 고르기 막대가 덮으므로 더 둔다. */
const PADDING = { top: 72, side: 48 }
/** 동선은 그날의 색 한 가지 (dayColor). 장소가 열 곳이 넘어도 한 날 안에서는 색이 늘지 않는다. */
const ROUTE_OPACITY = 0.8
/** 목록에서 장소에 마우스를 올렸을 때: 그 장소로 들어오고 나가는 구간만 굵게, 나머지는 흐리게 */
const DIMMED_ROUTE_OPACITY = 0.22
/** 날을 열 때 동선이 첫 장소부터 그려지는 시간 (ms). 장소가 많으면 조금 길게, 너무 길지는 않게 */
const INTRO_MS = { base: 600, perStop: 110, max: 1600 }
/** 지도 그림을 기다리는 가장 긴 시간 (ms). 이미 받아 둔 범위면 tilesloaded가 오지 않을 수 있다. */
const INTRO_WAIT_MAX_MS = 450
/** 이 시간(ms) 안에 처음 본 장소를 "방금 담은 장소"로 본다 */
const FRESH_MS = 1500

/**
 * 고른 날의 장소에 순서 번호 핀을 찍고 순서대로 직선으로 잇는다 (specs/trip.md "화면").
 * 실제 길찾기 경로는 범위 밖이다.
 *
 * - 날을 바꾸면 동선이 첫 장소부터 그려지고, 선이 닿는 순서대로 핀이 꽂힌다. 방향 표시 없이도 순서가 보인다.
 *   기기에서 "동작 줄이기"를 켰으면 바로 다 그린다.
 * - 목록과 이어진다: 고른 장소(activePlaceId)는 동전이 뒤집히고(흰 바탕에 그날 색) 지도가 그쪽으로 옮겨 가며,
 *   마우스를 올린 장소(focusPlaceId)는 앞뒤 구간만 진하게 보여 준다. 핀을 누르면 onSelectPlace로 목록에 알린다.
 * - 핀 옆에는 이름표가 붙는다: 마우스를 올린 핀, 목록에서 가리킨 장소, 고른 장소. 핀에 마우스를 올리면
 *   onHoverPlace로 목록에도 알려 그 줄이 함께 밝아진다.
 */
export function TripMap({
  kakao,
  places,
  dayNumber,
  color,
  activePlaceId,
  focusPlaceId,
  onSelectPlace,
  onHoverPlace,
  toolbar,
}: {
  kakao: KakaoMapState
  /** 고른 날의 장소, 순서대로 */
  places: TripPlace[]
  dayNumber: number
  /** 그날의 색 (dayColor) */
  color: string
  activePlaceId: number | null
  /** 목록에서 마우스를 올리거나 키보드로 가리킨 장소 */
  focusPlaceId: number | null
  onSelectPlace: (placeId: number) => void
  /** 핀 하나(묶음 아님)에 마우스를 올리거나 내렸을 때 */
  onHoverPlace?: (placeId: number | null) => void
  /** 지도 위 왼쪽 위에 얹을 것 (날 고르기) */
  toolbar?: ReactNode
}) {
  const containerRef = useRef<HTMLDivElement>(null)
  // 지도를 만든 뒤 핀을 그리도록 state로 둔다 (ref는 바뀌어도 다시 그리지 않음).
  const [map, setMap] = useState<KakaoMap | null>(null)
  const [route, setRoute] = useState<Route | null>(null)
  // 핀을 누를 때 부를 함수. 핀은 장소가 바뀔 때만 다시 만들므로 최신 함수를 ref로 넘긴다.
  const onSelectRef = useRef(onSelectPlace)
  const onHoverRef = useRef(onHoverPlace)
  useEffect(() => {
    onSelectRef.current = onSelectPlace
    onHoverRef.current = onHoverPlace
  }, [onSelectPlace, onHoverPlace])
  // 그려지는 움직임은 날을 바꿨을 때만 보여 준다. 메모를 고치는 등으로 장소를 다시 받아 올 때는 그냥 그린다.
  const introDayRef = useRef<number | null>(null)
  // 장소를 처음 본 시각. 방금 담은 장소의 핀만 톡 튀어나오게 한다 (날을 열 때 이미 있던 장소는 0).
  // 시각으로 보는 것은 StrictMode가 효과를 두 번 실행해도 두 번째 그림에서 놓치지 않기 위해서다.
  const seenRef = useRef<{ day: number | null; at: Map<number, number> }>({
    day: null,
    at: new Map(),
  })
  // 범위를 마지막으로 맞춘 지도·날, 그리고 그때 장소가 있었는지. 같은 날의 장소가 바뀌었을 때(다른 섬원이 담거나 순서를 바꿈,
  // 메모 저장)는 보고 있던 시점을 그대로 둔다. 날을 바꾸거나 빈 날에 처음 장소가 생기면 다시 맞춘다.
  const viewRef = useRef<{ map: KakaoMap | null; day: number | null; empty: boolean }>({
    map: null,
    day: null,
    empty: true,
  })
  // 지도를 마지막으로 옮겨 준 고른 장소. 다시 그릴 때마다 그 장소로 끌려가지 않게, 고른 장소가 바뀔 때만 옮긴다.
  const pannedRef = useRef<number | null>(null)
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

  // 핀과 선은 장소가 바뀔 때마다 새로 그린다. 범위는 viewRef의 경우에만 다시 맞춘다.
  useEffect(() => {
    if (!maps || !map) return
    const intro = introDayRef.current !== dayNumber && !prefersReducedMotion()
    introDayRef.current = dayNumber
    const now = performance.now()
    const seen = seenRef.current
    if (seen.day !== dayNumber) seenRef.current = { day: dayNumber, at: new Map() }
    const firstVisit = seen.day !== dayNumber
    const at = seenRef.current.at
    places.forEach((place) => {
      if (!at.has(place.id)) at.set(place.id, firstVisit ? 0 : now)
    })
    const fresh = new Set(
      places.filter((place) => now - at.get(place.id)! < FRESH_MS).map((place) => place.id),
    )
    const view = viewRef.current
    const fit = view.map !== map || view.day !== dayNumber || view.empty
    viewRef.current = { map, day: dayNumber, empty: places.length === 0 }
    const drawn = drawRoute(
      maps,
      map,
      places,
      color,
      (placeId) => onSelectRef.current(placeId),
      (placeId) => onHoverRef.current?.(placeId),
      intro,
      fresh,
      fit,
    )
    setRoute(drawn)
    return () => {
      // 그리는 도중에 지웠으면(StrictMode의 두 번 실행 등) 다음에 다시 그려지게 한다.
      if (drawn.isIntroRunning()) introDayRef.current = null
      drawn.dispose()
      setRoute(null)
    }
  }, [maps, map, places, dayNumber, color])

  // 고른 장소는 범위를 다시 맞추지 않고 핀 색과 지도 위치만 바꾼다.
  useEffect(() => {
    if (!route) return
    const pan = activePlaceId !== null && pannedRef.current !== activePlaceId
    const shown = route.setActive(activePlaceId, pan)
    // 방금 담은 장소처럼 아직 지도에 없으면, 다시 그려 그 장소가 생겼을 때 옮긴다.
    pannedRef.current = activePlaceId === null || shown ? activePlaceId : pannedRef.current
  }, [route, activePlaceId])

  useEffect(() => {
    route?.setFocus(focusPlaceId)
  }, [route, focusPlaceId])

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
      {kakao.status === 'loading' && (
        <p className={styles.mapLoading}>
          <HaruLoader label="지도를 불러오는 중" />
        </p>
      )}
      {kakao.status === 'ready' && places.length === 0 && (
        <p className={styles.mapNote}>{dayNumber}일째에 담은 장소가 없어요</p>
      )}
    </div>
  )
}

function prefersReducedMotion(): boolean {
  return window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false
}

type Route = {
  /** 고른 장소의 핀을 강조하고, pan이면 그쪽으로 옮긴다. null이면 강조를 끈다. 그 장소가 지도에 있으면 true. */
  setActive: (placeId: number | null, pan: boolean) => boolean
  /** 그 장소의 앞뒤 구간만 진하게 보여 준다. null이면 원래대로. */
  setFocus: (placeId: number | null) => void
  /** 그날 장소가 모두 보이게 범위를 다시 맞춘다 (핀을 눌러 확대한 뒤 돌아갈 때). */
  showAll: () => void
  isIntroRunning: () => boolean
  dispose: () => void
}

/** 핀·선을 그리고, fit이면 범위를 맞춘다. intro면 선을 첫 장소부터 그려 나가며 핀을 차례로 꽂는다. */
function drawRoute(
  maps: KakaoMaps,
  map: KakaoMap,
  places: TripPlace[],
  color: string,
  onSelect: (placeId: number) => void,
  onHover: (placeId: number | null) => void,
  intro: boolean,
  freshIds: Set<number>,
  fit: boolean,
): Route {
  // 처음 그릴 때만 쓰고 비운다
  let fresh = freshIds
  const path = places.map((place) => new maps.LatLng(place.latitude, place.longitude))
  let pins: KakaoCustomOverlay[] = []
  let pinElements: {
    element: HTMLElement
    indexes: number[]
    coins: HTMLElement[]
    overlay: KakaoCustomOverlay
  }[] = []
  // 마우스가 올라간 핀 (지도에서). 목록에서 가리킨 장소(focusId)와 따로 둔다: 묶음 핀은 장소 하나를 가리키지 않는다.
  let hoveredPin: HTMLElement | null = null
  let drawnKey = ''
  let activeId: number | null = null
  let focusId: number | null = null
  // 장소 index → 그 장소가 들어간 묶음 핀의 자리(첫 장소 index). 선과 강조 구간이 핀과 같은 자리를 잇게 한다.
  let anchorOf: number[] = path.map((_, index) => index)
  let introFrame = 0
  let introRunning = false

  const line: KakaoPolyline | null =
    path.length > 1
      ? new maps.Polyline({
          path,
          strokeWeight: 3,
          strokeColor: color,
          strokeOpacity: ROUTE_OPACITY,
          strokeStyle: 'solid',
          map,
        })
      : null
  const focusLine: KakaoPolyline | null =
    path.length > 1
      ? new maps.Polyline({
          path: [],
          strokeWeight: 5,
          strokeColor: color,
          strokeOpacity: 1,
          strokeStyle: 'solid',
        })
      : null

  /** 핀 자리를 순서대로 잇되, 같은 묶음 안에서 이어지는 장소는 한 자리로 본다. */
  const stopsOf = (indexes: number[]): KakaoLatLng[] => {
    const stops: KakaoLatLng[] = []
    let previous = -1
    indexes.forEach((index) => {
      const anchor = anchorOf[index]!
      if (anchor !== previous) stops.push(path[anchor]!)
      previous = anchor
    })
    return stops
  }
  const allIndexes = path.map((_, index) => index)

  const paint = () => {
    const focusIndex = places.findIndex((place) => place.id === focusId)
    const near = focusIndex < 0 ? null : [focusIndex - 1, focusIndex, focusIndex + 1]
    const activeIndex = places.findIndex((place) => place.id === activeId)
    // 이름표: 마우스를 올린 핀 > 목록에서 가리킨 장소 > 고른 장소. 한 번에 하나만 붙여 지도가 어수선하지 않게.
    const labeled =
      hoveredPin ??
      pinElements.find(({ indexes }) =>
        indexes.includes(focusIndex >= 0 ? focusIndex : activeIndex),
      )?.element ??
      null
    pinElements.forEach(({ element, indexes, coins, overlay }) => {
      const isLabeled = element === labeled
      element.classList.toggle(styles.pinLabeled ?? '', isLabeled)
      if (isLabeled) flipLabelIfClipped(element)
      const isActive = indexes.includes(activeIndex)
      overlay.setZIndex(isLabeled ? 3 : isActive ? 2 : 1)
      // 묶음에서는 고른 장소의 동전만 강조한다 ("+2" 동전은 coins에 없다).
      coins.forEach((coin, position) => {
        const index = indexes[position]!
        coin.classList.toggle(styles.pinActive ?? '', places[index]!.id === activeId)
      })
      element.classList.toggle(
        styles.pinDimmed ?? '',
        near !== null && !indexes.some((index) => near.includes(index)),
      )
    })
    if (!line || !focusLine) return
    if (near === null) {
      focusLine.setMap(null)
      line.setOptions({ strokeOpacity: ROUTE_OPACITY })
      return
    }
    const stops = stopsOf(near.filter((index) => index >= 0 && index < path.length))
    if (stops.length < 2) {
      focusLine.setMap(null)
      line.setOptions({ strokeOpacity: ROUTE_OPACITY })
      return
    }
    focusLine.setPath(stops)
    focusLine.setMap(map)
    line.setOptions({ strokeOpacity: DIMMED_ROUTE_OPACITY })
  }

  // 지금 확대 정도에서 겹치는 핀을 묶어 다시 그린다. 묶음이 그대로면(지도를 옮기기만 함) 그리지 않는다.
  const drawPins = () => {
    const groups = groupOverlapping(map, path)
    const key = groups.map((group) => group.join(',')).join('|')
    if (key === drawnKey) return
    drawnKey = key
    // 그리는 도중에 확대·축소했으면 움직임은 그만두고 다 그린 모습으로 바꾼다.
    finishIntro()
    anchorOf = []
    groups.forEach((group) => group.forEach((index) => (anchorOf[index] = group[0]!)))
    pins.forEach((pin) => pin.setMap(null))
    pinElements = []
    pins = groups.map((group) => {
      const members = group.map((index) => ({ order: index + 1, place: places[index]! }))
      const single = members.length === 1 ? members[0]!.place.id : null
      const { element, coins } = pinElement(members, color, () => {
        zoomTo(
          maps,
          map,
          group.map((index) => path[index]!),
        )
        if (single !== null) onSelect(single)
      })
      // 마우스를 올리거나 키보드로 옮겨 왔을 때 같은 일을 한다: 이름표, 목록 줄 강조, 앞뒤 구간.
      const enter = () => {
        hoveredPin = element
        if (single !== null) onHover(single)
        else paint()
      }
      const leave = () => {
        if (hoveredPin !== element) return
        hoveredPin = null
        if (single !== null) onHover(null)
        else paint()
      }
      element.addEventListener('mouseenter', enter)
      element.addEventListener('mouseleave', leave)
      element.addEventListener('focus', enter)
      element.addEventListener('blur', leave)
      const overlay = new maps.CustomOverlay({
        position: path[group[0]!]!,
        content: element,
        yAnchor: 0.5,
        zIndex: 1,
        map,
      })
      pinElements.push({ element, indexes: group, coins, overlay })
      return overlay
    })
    // 다시 그리면 마우스 아래 핀이 새 요소로 바뀐다. 남은 표시는 지운다.
    if (hoveredPin) {
      hoveredPin = null
      onHover(null)
    }
    line?.setPath(stopsOf(allIndexes))
    // 방금 담은 장소: 처음 그릴 때 한 번만 튀어나오게 한다 (지도를 옮겨 다시 묶을 때는 그대로).
    if (fresh.size > 0) {
      pinElements.forEach(({ element, indexes }) => {
        if (indexes.some((index) => fresh.has(places[index]!.id))) {
          element.classList.add(styles.pinFresh ?? '')
        }
      })
      fresh = new Set()
    }
    paint()
  }

  const finishIntro = () => {
    if (!introRunning) return
    introRunning = false
    cancelAnimationFrame(introFrame)
    line?.setPath(stopsOf(allIndexes))
    pinElements.forEach(({ element }) => element.classList.remove(styles.pinHidden ?? ''))
  }

  /** 선을 첫 장소부터 같은 빠르기로 늘려 가고, 선이 닿은 핀을 톡 꽂는다. */
  const playIntro = () => {
    const stops = stopsOf(allIndexes)
    if (!line || stops.length < 2) return
    const projection = map.getProjection()
    const points = stops.map((stop) => projection.containerPointFromCoords(stop))
    const reach = [0]
    for (let i = 1; i < points.length; i++) {
      const a = points[i - 1]!
      const b = points[i]!
      reach.push(reach[i - 1]! + Math.hypot(b.x - a.x, b.y - a.y))
    }
    const total = reach[reach.length - 1]!
    if (total < 1) return
    // 핀(묶음 포함)마다 선이 처음 닿는 거리
    const pinReach = pinElements.map(({ indexes }) => {
      const stopIndex = stops.indexOf(path[anchorOf[indexes[0]!]!]!)
      return reach[Math.max(0, stopIndex)]!
    })
    pinElements.forEach(({ element }) => element.classList.add(styles.pinHidden ?? ''))
    const duration = Math.min(INTRO_MS.max, INTRO_MS.base + INTRO_MS.perStop * (stops.length - 1))
    const started = performance.now()
    introRunning = true
    const step = (now: number) => {
      if (!introRunning) return
      const progress = easeInOut(Math.min(1, (now - started) / duration))
      const travelled = total * progress
      let next = 1
      while (next < reach.length && reach[next]! <= travelled) next++
      const partial = stops.slice(0, next)
      const from = stops[next - 1]!
      const to = stops[next]
      if (to) {
        const t = (travelled - reach[next - 1]!) / (reach[next]! - reach[next - 1]! || 1)
        partial.push(
          new maps.LatLng(
            from.getLat() + (to.getLat() - from.getLat()) * t,
            from.getLng() + (to.getLng() - from.getLng()) * t,
          ),
        )
      }
      line.setPath(partial.length > 1 ? partial : [from, from])
      pinElements.forEach(({ element }, index) => {
        if (pinReach[index]! <= travelled + 0.5) element.classList.remove(styles.pinHidden ?? '')
      })
      if (progress < 1) introFrame = requestAnimationFrame(step)
      else finishIntro()
    }
    introFrame = requestAnimationFrame(step)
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
  if (fit) showAll()
  drawPins()
  // 날을 바꾸면 지도 범위가 바뀌어 그림을 새로 받는다. 빈 지도 위에서 그려지지 않게, 그림을 다 받거나
  // 잠시 기다린 뒤 시작한다. 그동안 핀은 숨겨 둔다.
  let introWait: ReturnType<typeof setTimeout> | undefined
  const startIntro = () => {
    clearTimeout(introWait)
    maps.event.removeListener(map, 'tilesloaded', startIntro)
    // 기다리는 사이에 확대·축소해서 다 그린 모습으로 바뀌었으면 시작하지 않는다.
    if (disposed || !introRunning) return
    playIntro()
  }
  let disposed = false
  if (intro && line) {
    pinElements.forEach(({ element }) => element.classList.add(styles.pinHidden ?? ''))
    line.setPath([path[0]!, path[0]!])
    introRunning = true
    maps.event.addListener(map, 'tilesloaded', startIntro)
    introWait = setTimeout(startIntro, INTRO_WAIT_MAX_MS)
  }
  maps.event.addListener(map, 'idle', drawPins)

  return {
    setActive: (placeId, pan) => {
      activeId = placeId
      paint()
      const index = places.findIndex((place) => place.id === placeId)
      const point = path[index]
      if (point && pan) map.panTo(point)
      return point !== undefined
    },
    setFocus: (placeId) => {
      focusId = placeId
      paint()
    },
    showAll,
    isIntroRunning: () => introRunning,
    dispose: () => {
      disposed = true
      clearTimeout(introWait)
      maps.event.removeListener(map, 'tilesloaded', startIntro)
      introRunning = false
      cancelAnimationFrame(introFrame)
      maps.event.removeListener(map, 'idle', drawPins)
      pins.forEach((pin) => pin.setMap(null))
      line?.setMap(null)
      focusLine?.setMap(null)
    },
  }
}

function easeInOut(t: number): number {
  return t < 0.5 ? 2 * t * t : 1 - (-2 * t + 2) ** 2 / 2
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

/** 묶음 핀에 동전으로 보여 줄 장소 수. 넘치면 앞의 둘과 "+n" 동전 */
const MAX_COINS = 3

/**
 * 핀: 번호가 적힌 동전. 겹친 장소는 동전을 살짝 겹쳐 쌓고(앞 번호가 위), 마우스를 올리면 펼쳐서 번호를 다 보여 준다.
 * 색은 그날의 색. 돌려주는 coins는 장소 번호 동전들 (묶음 순서대로, "+n" 제외).
 */
function pinElement(
  members: { order: number; place: TripPlace }[],
  color: string,
  onClick: () => void,
): { element: HTMLElement; coins: HTMLElement[] } {
  // 장소 이름은 사용자 입력처럼 다룬다: innerHTML이 아니라 글자로만 넣는다.
  const pin = document.createElement('div')
  pin.className =
    members.length === 1 ? (styles.pin ?? '') : `${styles.pin ?? ''} ${styles.pinGroup ?? ''}`
  pin.style.setProperty('--day-color', color)
  // 키보드로도 고를 수 있는 버튼으로 둔다 (Tab으로 옮겨 Enter·Space). 목록의 "지도에서 보기"와 같은 일을 한다.
  pin.setAttribute('role', 'button')
  pin.tabIndex = 0
  const names = members.map((member) => `${member.order}. ${member.place.name}`).join(', ')
  pin.setAttribute('aria-label', members.length === 1 ? names : `${names} (누르면 확대)`)
  const shown = members.length <= MAX_COINS ? members : members.slice(0, MAX_COINS - 1)
  const coins = shown.map((member, position) => {
    const coin = document.createElement('span')
    coin.className = styles.pinCoin ?? ''
    coin.textContent = String(member.order)
    coin.style.zIndex = String(members.length - position)
    coin.style.setProperty('--i', String(position))
    pin.append(coin)
    return coin
  })
  if (shown.length < members.length) {
    const more = document.createElement('span')
    more.className = `${styles.pinCoin ?? ''} ${styles.pinMore ?? ''}`
    more.textContent = `+${members.length - shown.length}`
    more.style.setProperty('--i', String(shown.length))
    pin.append(more)
  }
  pin.style.setProperty('--spread', String(pin.childElementCount - 1))
  pin.append(pinLabel(members))
  pin.addEventListener('click', onClick)
  pin.addEventListener('keydown', (event) => {
    if (event.key !== 'Enter' && event.key !== ' ') return
    // 지도가 화살표·Space를 따로 받지 않게 여기서 끝낸다.
    event.preventDefault()
    event.stopPropagation()
    onClick()
  })
  return { element: pin, coins }
}

/** 이름표가 지도 오른쪽 끝에서 잘리면 핀 왼쪽으로 붙인다. */
function flipLabelIfClipped(pin: HTMLElement) {
  const frame = pin.closest('[role="region"]')
  const label = pin.lastElementChild
  if (!frame || !label) return
  pin.classList.remove(styles.pinLabelFlip ?? '')
  const pinBox = pin.getBoundingClientRect()
  const roomRight = frame.getBoundingClientRect().right - pinBox.right
  // 묶음은 마우스를 올리면 동전이 펼쳐지므로 그만큼 더 자리가 있어야 한다.
  const spread = Number(pin.style.getPropertyValue('--spread')) * 29
  if (roomRight < label.getBoundingClientRect().width + spread + 16) {
    pin.classList.add(styles.pinLabelFlip ?? '')
  }
}

/** 이름표에 보일 장소 수. 넘치면 "외 n곳" */
const MAX_LABEL_LINES = 4

/** 핀 옆 이름표. 장소 하나면 이름만, 묶음이면 번호와 이름을 한 줄씩. */
function pinLabel(members: { order: number; place: TripPlace }[]): HTMLElement {
  const label = document.createElement('span')
  label.className = styles.pinLabel ?? ''
  label.setAttribute('aria-hidden', 'true')
  const shown = members.length <= MAX_LABEL_LINES ? members : members.slice(0, MAX_LABEL_LINES - 1)
  shown.forEach((member) => {
    const line = document.createElement('span')
    line.className = styles.pinLabelLine ?? ''
    if (members.length > 1) {
      const order = document.createElement('b')
      order.textContent = String(member.order)
      line.append(order)
    }
    line.append(member.place.name)
    label.append(line)
  })
  if (shown.length < members.length) {
    const rest = document.createElement('span')
    rest.className = `${styles.pinLabelLine ?? ''} ${styles.pinLabelRest ?? ''}`
    rest.textContent = `외 ${members.length - shown.length}곳`
    label.append(rest)
  }
  return label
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
