/**
 * 여행 동선 계산 (화면 표시용). 거리는 도로가 아니라 두 장소 사이의 직선거리라서
 * 화면에는 "약 ○km"로만 보인다.
 */

type Point = { latitude: number; longitude: number }

const EARTH_RADIUS_KM = 6371

/** 두 장소 사이의 직선거리 (km, 대원거리) */
export function distanceKm(a: Point, b: Point): number {
  const rad = Math.PI / 180
  const dLat = (b.latitude - a.latitude) * rad
  const dLng = (b.longitude - a.longitude) * rad
  const h =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(a.latitude * rad) * Math.cos(b.latitude * rad) * Math.sin(dLng / 2) ** 2
  return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1, Math.sqrt(h)))
}

/** 순서대로 지날 때의 거리 합 (km) */
export function routeKm(points: Point[]): number {
  let total = 0
  for (let i = 1; i < points.length; i++) total += distanceKm(points[i - 1]!, points[i]!)
  return total
}

/** 한 날에 담을 장소보다 넉넉히. 이보다 많으면 계산을 건너뛴다 (2-opt는 n²씩 돈다). */
const MAX_PLACES_TO_TIDY = 40

/**
 * 더 짧은 순서를 찾는다. 첫 장소는 출발지(숙소·공항 등)일 때가 많아 그대로 두고 나머지만 바꾼다.
 * 가장 짧은 순서를 보장하는 계산이 아니라, 구간을 뒤집어 짧아지면 받아들이는 2-opt 근사다.
 * 돌려주는 값은 points의 index 순서이고, 더 짧은 순서가 없으면 null.
 */
export function shorterOrder(points: Point[]): number[] | null {
  if (points.length < 3 || points.length > MAX_PLACES_TO_TIDY) return null
  const dist = (i: number, j: number) => distanceKm(points[i]!, points[j]!)
  const order = points.map((_, index) => index)
  let improved = true
  let changed = false
  while (improved) {
    improved = false
    for (let i = 1; i < order.length - 1; i++) {
      for (let j = i + 1; j < order.length; j++) {
        // i..j 구간을 뒤집으면 바뀌는 건 양 끝 두 구간뿐이다. 마지막 장소 뒤에는 구간이 없다.
        const before = order[i - 1]!
        const after = order[j + 1]
        const oldKm = dist(before, order[i]!) + (after === undefined ? 0 : dist(order[j]!, after))
        const newKm = dist(before, order[j]!) + (after === undefined ? 0 : dist(order[i]!, after))
        if (newKm < oldKm - 1e-9) {
          order.splice(i, j - i + 1, ...order.slice(i, j + 1).reverse())
          improved = true
          changed = true
        }
      }
    }
  }
  return changed ? order : null
}

/** 정리를 권할 만큼 줄어드는지: 5km 이상이면서 지금 거리의 15% 이상 */
export function worthTidying(currentKm: number, tidiedKm: number): boolean {
  const saved = currentKm - tidiedKm
  return saved >= 5 && saved >= currentKm * 0.15
}

/** "약 38km", 1km 아래는 "약 400m", 50m 아래는 "100m 이내" */
export function formatKm(km: number): string {
  // 한 번 반올림한 값으로 단위를 고른다. 950m는 "약 1000m"가 아니라 "약 1.0km", 9.96km는 "약 10.0km"가 아니라 "약 10km".
  // (toFixed는 0.95를 "0.9"로 내리기도 해서 쓰지 않고 10배 해 반올림한다)
  const tenths = Math.round(km * 10)
  // 50m 아래(같은 건물 등)는 0으로 반올림되므로 "약 0m"나 실제보다 큰 "약 100m" 대신 이렇게 쓴다.
  if (tenths === 0) return '100m 이내'
  if (tenths < 10) return `약 ${tenths * 100}m`
  if (tenths < 100) return `약 ${(tenths / 10).toFixed(1)}km`
  return `약 ${Math.round(km)}km`
}

/** formatKm이 보여 주는 값 (km). 10km 아래는 0.1km 단위, 그 위는 1km 단위로 반올림한다. */
export function displayedKm(km: number): number {
  const tenths = Math.round(km * 10)
  return tenths < 100 ? tenths / 10 : Math.round(km)
}

/**
 * 구간마다 화면에 보이는 값을 더한 동선 거리 (km). 날짜 머리의 합계를 장소 옆 구간 거리("↓ 약 27km")를 더한 값과 맞춘다.
 * 실제 거리를 더한 뒤 반올림하면 27km·10km 구간의 합이 38km로 보일 수 있다.
 * 구간이 모두 "100m 이내"(0으로 반올림)면 더해도 0이라, 40m 구간 세 개(120m)도 "100m 이내"가 된다. 그때는 실제 거리를 쓴다.
 */
export function displayedRouteKm(points: Point[]): number {
  let total = 0
  for (let i = 1; i < points.length; i++) {
    total += displayedKm(distanceKm(points[i - 1]!, points[i]!))
  }
  return total === 0 ? routeKm(points) : total
}

/**
 * 날마다 한 가지 색. 한 날 안에서는 장소가 몇 곳이든 같은 색이라 지저분하지 않고,
 * 핀·동선·목록 번호·날 고르기가 같은 색을 써서 지금 어느 날을 보는지 색으로 알 수 있다.
 * 따뜻한 종이색 바탕에 어울리게 채도를 눌렀다. 첫째 날은 앱의 호박색(--isle-amber).
 */
const DAY_COLORS = ['#c47a26', '#3f7fa6', '#8b5c9e', '#3d8a74', '#c2573f', '#6f7d2f', '#a5527a']

export function dayColor(dayNumber: number): string {
  return DAY_COLORS[(dayNumber - 1) % DAY_COLORS.length]!
}
