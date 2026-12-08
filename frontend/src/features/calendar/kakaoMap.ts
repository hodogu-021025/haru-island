import { useEffect, useState } from 'react'

/**
 * 카카오맵 JavaScript SDK 불러오기 (specs/trip.md "카카오맵 연동").
 *
 * - 여행 화면을 처음 열 때만 불러온다 (`autoload=false` → `kakao.maps.load()`). 3D 첫 화면 로딩을 늘리지 않기 위해서다.
 * - 앱 전체에서 한 번만 불러온다. 불러오는 중이면 같은 Promise를 돌려준다 (StrictMode에서 두 번 그려져도 스크립트는 하나).
 * - 실패하면 기억해 둔 Promise를 지워서, 여행 화면을 다시 열 때 한 번 더 시도한다.
 */

/** 우리가 쓰는 만큼만 적은 카카오맵 SDK 타입. */
export type KakaoLatLng = { getLat(): number; getLng(): number }

export type KakaoLatLngBounds = { extend(latLng: KakaoLatLng): void }

/** 지도 안의 화면 좌표 (px, 지도 왼쪽 위 기준) */
export type KakaoPoint = { x: number; y: number }

export type KakaoMap = {
  relayout(): void
  getProjection(): { containerPointFromCoords(latLng: KakaoLatLng): KakaoPoint }
  setCenter(latLng: KakaoLatLng): void
  /** 그 자리가 가운데 오도록 부드럽게 옮긴다 (확대 정도는 그대로). */
  panTo(latLng: KakaoLatLng): void
  getLevel(): number
  setLevel(level: number): void
  setBounds(
    bounds: KakaoLatLngBounds,
    paddingTop?: number,
    paddingRight?: number,
    paddingBottom?: number,
    paddingLeft?: number,
  ): void
}

export type KakaoOverlay = { setMap(map: KakaoMap | null): void }
/** 핀: 마우스를 올린 핀을 다른 핀 위로 올릴 때 setZIndex를 쓴다. */
export type KakaoCustomOverlay = KakaoOverlay & { setZIndex(zIndex: number): void }
export type KakaoPolyline = KakaoOverlay & {
  setPath(path: KakaoLatLng[]): void
  setOptions(options: { strokeOpacity?: number }): void
}

/** 키워드 검색 결과 한 건 (카카오 로컬 API 응답 그대로). x는 경도, y는 위도이고 문자열이다. */
export type KakaoPlaceResult = {
  id: string
  place_name: string
  category_name: string
  address_name: string
  road_address_name: string
  x: string
  y: string
}

export type KakaoSearchStatus = 'OK' | 'ZERO_RESULT' | 'ERROR'

export type KakaoMaps = {
  load(callback: () => void): void
  LatLng: new (latitude: number, longitude: number) => KakaoLatLng
  LatLngBounds: new () => KakaoLatLngBounds
  Map: new (container: HTMLElement, options: { center: KakaoLatLng; level: number }) => KakaoMap
  CustomOverlay: new (options: {
    position: KakaoLatLng
    content: HTMLElement
    xAnchor?: number
    yAnchor?: number
    zIndex?: number
    map?: KakaoMap
  }) => KakaoCustomOverlay
  event: {
    /** 'idle': 확대·이동이 끝났을 때. 'tilesloaded': 보이는 범위의 지도 그림을 다 받았을 때 */
    addListener(target: KakaoMap, type: 'idle' | 'tilesloaded', handler: () => void): void
    removeListener(target: KakaoMap, type: 'idle' | 'tilesloaded', handler: () => void): void
  }
  Polyline: new (options: {
    path: KakaoLatLng[]
    strokeWeight: number
    strokeColor: string
    strokeOpacity: number
    strokeStyle: string
    map?: KakaoMap
  }) => KakaoPolyline
  services: {
    Places: new () => {
      keywordSearch(
        keyword: string,
        callback: (results: KakaoPlaceResult[], status: KakaoSearchStatus) => void,
        options?: { size?: number },
      ): void
    }
    Status: Record<KakaoSearchStatus, KakaoSearchStatus>
  }
}

declare global {
  interface Window {
    kakao?: { maps?: KakaoMaps }
  }
  interface ImportMetaEnv {
    /** 카카오맵 JavaScript 키. 공개용 키라 빌드에 들어가도 된다 (등록한 사이트 주소에서만 동작). */
    readonly VITE_KAKAO_MAP_JS_KEY?: string
  }
}

export type KakaoMapState =
  { status: 'loading' } | { status: 'ready'; maps: KakaoMaps } | { status: 'error' }

/** 카카오맵을 불러오고 상태를 돌려준다. 실패하면 지도·검색만 안내 문구로 바꾸고 나머지는 그대로 쓴다. */
export function useKakaoMap(): KakaoMapState {
  const [state, setState] = useState<KakaoMapState>(() => {
    const maps = window.kakao?.maps
    return loaded && maps ? { status: 'ready', maps } : { status: 'loading' }
  })
  useEffect(() => {
    if (state.status !== 'loading') return
    let active = true
    loadKakaoMap().then(
      (maps) => {
        if (active) setState({ status: 'ready', maps })
      },
      (error: unknown) => {
        // 키가 없거나 등록하지 않은 주소에서 열면 여기로 온다. 화면은 안내 문구로 바뀌고, 원인은 개발 중에만 콘솔에 남긴다.
        if (import.meta.env.DEV) console.warn('카카오맵을 불러오지 못했습니다', error)
        if (active) setState({ status: 'error' })
      },
    )
    return () => {
      active = false
    }
  }, [state.status])
  return state
}

/** 스크립트가 받아지고도 지도가 준비되지 않으면 실패로 본다 (등록하지 않은 주소, 카카오 장애). */
const LOAD_TIMEOUT_MS = 10_000

let loading: Promise<KakaoMaps> | null = null
/** 한 번 준비됐으면 다음에 여는 화면은 "불러오는 중" 없이 바로 그린다. */
let loaded = false

export function loadKakaoMap(): Promise<KakaoMaps> {
  loading ??= load().then(
    (maps) => {
      loaded = true
      return maps
    },
    (error: unknown) => {
      loading = null
      throw error
    },
  )
  return loading
}

function load(): Promise<KakaoMaps> {
  const appKey: string | undefined = import.meta.env.VITE_KAKAO_MAP_JS_KEY
  if (!appKey) {
    return Promise.reject(
      new Error(
        'VITE_KAKAO_MAP_JS_KEY가 없습니다. frontend/.env.local에 카카오맵 JavaScript 키를 넣어 주세요.',
      ),
    )
  }

  return new Promise<KakaoMaps>((resolve, reject) => {
    const timer = window.setTimeout(
      () => reject(new Error('카카오맵이 제때 준비되지 않았습니다')),
      LOAD_TIMEOUT_MS,
    )
    const ready = () => {
      const maps = window.kakao?.maps
      if (!maps) {
        window.clearTimeout(timer)
        reject(
          new Error('카카오맵 SDK를 받았지만 kakao.maps가 없습니다 (키·사이트 주소 등록 확인)'),
        )
        return
      }
      maps.load(() => {
        window.clearTimeout(timer)
        resolve(maps)
      })
    }

    // 이전 시도에서 스크립트가 이미 들어와 있으면 다시 넣지 않는다.
    if (window.kakao?.maps) {
      ready()
      return
    }

    const script = document.createElement('script')
    script.src = `https://dapi.kakao.com/v2/maps/sdk.js?appkey=${encodeURIComponent(appKey)}&autoload=false&libraries=services`
    script.async = true
    script.onload = ready
    script.onerror = () => {
      window.clearTimeout(timer)
      script.remove()
      reject(new Error('카카오맵 SDK를 받지 못했습니다'))
    }
    document.head.appendChild(script)
  })
}
