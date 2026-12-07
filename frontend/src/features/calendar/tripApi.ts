import { apiClient } from '@/shared/api'

/**
 * 여행 하나 (specs/trip.md "응답"). 장소는 담지 않는다.
 * - startDate·endDate: 'YYYY-MM-DD'. endDate는 포함하지 않는 다음 날 (12월 5일~6일은 12-05 ~ 12-07)
 */
export type Trip = {
  id: number
  title: string
  startDate: string
  endDate: string
  /** 여행 일수 (1박 2일이면 2) */
  dayCount: number
  authorId: number
  /** 만든 사람 닉네임. 섬을 나갔으면 "나간 섬원", 탈퇴했으면 "탈퇴한 사용자" */
  authorName: string
  /** 제목·기간을 고칠 수 있는지 (만든 사람 + 섬장). 장소 편집은 섬원 모두라 권한 값이 없다 */
  editable: boolean
  deletable: boolean
}

export type TripPlace = {
  id: number
  dayNumber: number
  /** 그 날 안의 순서 (0부터 빈틈없이) */
  position: number
  kakaoPlaceId: string
  name: string
  address: string | null
  latitude: number
  longitude: number
  memo: string | null
  addedById: number
  addedByName: string
}

export type TripDay = { dayNumber: number; date: string; places: TripPlace[] }

/** 여행과 날짜별 장소. days는 첫째 날부터 마지막 날까지 빠짐없이 있다. */
export type TripDetail = { trip: Trip; days: TripDay[] }

/** 여행 만들기·고치기. 고칠 때도 모든 값을 다시 보낸다. */
export type TripInput = { title: string; startDate: string; endDate: string }

/** 장소 추가. 카카오 장소 검색 결과에서 고른 값이다. */
export type TripPlaceInput = {
  dayNumber: number
  kakaoPlaceId: string
  name: string
  address: string | null
  latitude: number
  longitude: number
  memo: string | null
}

/** 장소 고치기. 보낸 값만 바뀐다 (dayNumber는 그 날의 맨 뒤로 옮기기, memo ''는 메모 지우기). */
export type TripPlaceUpdate = { dayNumber?: number; memo?: string }

const base = (islandId: number) => `/islands/${islandId}/trips`

/** 기간과 겹치는 여행. from·to는 'YYYY-MM-DD'이고 to는 포함하지 않는다 (최대 62일). */
export async function fetchTrips(islandId: number, from: string, to: string): Promise<Trip[]> {
  const { data } = await apiClient.get<{ items: Trip[] }>(base(islandId), { params: { from, to } })
  return data.items
}

export async function fetchTrip(islandId: number, tripId: number): Promise<TripDetail> {
  const { data } = await apiClient.get<TripDetail>(`${base(islandId)}/${tripId}`)
  return data
}

export async function createTrip(islandId: number, input: TripInput): Promise<Trip> {
  const { data } = await apiClient.post<Trip>(base(islandId), input)
  return data
}

export async function updateTrip(
  islandId: number,
  tripId: number,
  input: TripInput,
): Promise<Trip> {
  const { data } = await apiClient.patch<Trip>(`${base(islandId)}/${tripId}`, input)
  return data
}

export async function deleteTrip(islandId: number, tripId: number): Promise<void> {
  await apiClient.delete(`${base(islandId)}/${tripId}`)
}

export async function addTripPlace(
  islandId: number,
  tripId: number,
  input: TripPlaceInput,
): Promise<TripPlace> {
  const { data } = await apiClient.post<TripPlace>(`${base(islandId)}/${tripId}/places`, input)
  return data
}

export async function updateTripPlace(
  islandId: number,
  tripId: number,
  placeId: number,
  update: TripPlaceUpdate,
): Promise<TripPlace> {
  const { data } = await apiClient.patch<TripPlace>(
    `${base(islandId)}/${tripId}/places/${placeId}`,
    update,
  )
  return data
}

export async function deleteTripPlace(
  islandId: number,
  tripId: number,
  placeId: number,
): Promise<void> {
  await apiClient.delete(`${base(islandId)}/${tripId}/places/${placeId}`)
}

/** 그 날의 장소 id를 바꾼 순서대로 전부 보낸다. 그사이 다른 섬원이 바꿨으면 409 CONFLICT. */
export async function reorderTripDay(
  islandId: number,
  tripId: number,
  dayNumber: number,
  placeIds: number[],
): Promise<void> {
  await apiClient.put(`${base(islandId)}/${tripId}/days/${dayNumber}/order`, { placeIds })
}
