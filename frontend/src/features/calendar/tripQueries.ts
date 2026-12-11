import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  addTripPlace,
  createTrip,
  deleteTrip,
  deleteTripPlace,
  fetchTrip,
  fetchTrips,
  reorderTripDay,
  updateTrip,
  updateTripPlace,
  type TripDetail,
  type TripInput,
  type TripPlaceInput,
  type TripPlaceUpdate,
} from './tripApi'
import { calendarMutationKey } from './queries'

/**
 * 여행 쿼리 키. 실시간 갱신 알림({ type: 'UPDATED', tripId })을 받으면 tripKeys.island(islandId)로
 * 그 섬의 목록과 열린 여행을 모두 다시 불러온다 (specs/trip.md "여러 사람이 동시에 고칠 때").
 */
export const tripKeys = {
  island: (islandId: number) => ['trips', islandId] as const,
  range: (islandId: number, from: string, to: string) =>
    ['trips', islandId, 'list', from, to] as const,
  detail: (islandId: number, tripId: number) => ['trips', islandId, 'detail', tripId] as const,
}

/** 기간과 겹치는 여행 (캘린더 띠, 여행 목록). */
export function useTrips(islandId: number, range: { from: string; to: string } | null) {
  return useQuery({
    queryKey: tripKeys.range(islandId, range?.from ?? '', range?.to ?? ''),
    queryFn: () => fetchTrips(islandId, range?.from ?? '', range?.to ?? ''),
    enabled: range !== null,
    placeholderData: keepPreviousData,
  })
}

export function useTrip(islandId: number, tripId: number) {
  return useQuery({
    queryKey: tripKeys.detail(islandId, tripId),
    queryFn: () => fetchTrip(islandId, tripId),
  })
}

export function useCreateTrip(islandId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationKey: calendarMutationKey(islandId),
    mutationFn: (input: TripInput) => createTrip(islandId, input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: tripKeys.island(islandId) }),
  })
}

/** 여행 고치기·지우기와 장소 편집은 실패해도 다시 불러온다: 403·404·409는 그사이 다른 섬원이 바꾼 경우라 화면을 서버에 맞춘다. */
export function useUpdateTrip(islandId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationKey: calendarMutationKey(islandId),
    mutationFn: ({ tripId, input }: { tripId: number; input: TripInput }) =>
      updateTrip(islandId, tripId, input),
    onSettled: () => queryClient.invalidateQueries({ queryKey: tripKeys.island(islandId) }),
  })
}

export function useDeleteTrip(islandId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationKey: calendarMutationKey(islandId),
    mutationFn: (tripId: number) => deleteTrip(islandId, tripId),
    // 지운 여행의 상세는 다시 불러오지 않고 캐시에서 뺀다. tripKeys.island로 무효화하면 열려 있는 상세가 404를 받아
    // 지운 사람에게 "이 여행은 지워졌어요" 화면이 잠깐 보이고, 화면 전환(onDeleted)도 그 요청이 끝날 때까지 늦어진다.
    onSuccess: (_data, tripId) =>
      queryClient.removeQueries({ queryKey: tripKeys.detail(islandId, tripId) }),
    // 실패하면(이미 지워짐 등) 열린 상세까지 다시 불러온다.
    onSettled: (_data, error) =>
      queryClient.invalidateQueries({
        queryKey: error ? tripKeys.island(islandId) : [...tripKeys.island(islandId), 'list'],
      }),
  })
}

/** 장소 편집. 목록(캘린더 띠)에는 장소가 없으므로 그 여행만 다시 불러온다. */
export function useTripPlaceMutations(islandId: number, tripId: number) {
  const queryClient = useQueryClient()
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: tripKeys.detail(islandId, tripId) })
  return {
    add: useMutation({
      mutationKey: calendarMutationKey(islandId),
      mutationFn: (input: TripPlaceInput) => addTripPlace(islandId, tripId, input),
      onSettled: refresh,
    }),
    update: useMutation({
      mutationKey: calendarMutationKey(islandId),
      mutationFn: ({ placeId, update }: { placeId: number; update: TripPlaceUpdate }) =>
        updateTripPlace(islandId, tripId, placeId, update),
      onSettled: refresh,
    }),
    remove: useMutation({
      mutationKey: calendarMutationKey(islandId),
      mutationFn: (placeId: number) => deleteTripPlace(islandId, tripId, placeId),
      onSettled: refresh,
    }),
    // 순서는 바로 화면에 반영한다: 끌어다 놓은 줄이 서버 응답을 기다리는 동안 원래 자리로 튀지 않게.
    // 실패하면 이전 모습으로 되돌리고, 성공·실패 모두 서버 값으로 다시 맞춘다.
    reorder: useMutation({
      mutationKey: calendarMutationKey(islandId),
      mutationFn: ({ dayNumber, placeIds }: { dayNumber: number; placeIds: number[] }) =>
        reorderTripDay(islandId, tripId, dayNumber, placeIds),
      onMutate: async ({ dayNumber, placeIds }) => {
        const key = tripKeys.detail(islandId, tripId)
        await queryClient.cancelQueries({ queryKey: key })
        const previous = queryClient.getQueryData<TripDetail>(key)
        if (previous) {
          queryClient.setQueryData<TripDetail>(key, {
            ...previous,
            days: previous.days.map((day) => {
              if (day.dayNumber !== dayNumber) return day
              const byId = new Map(day.places.map((place) => [place.id, place]))
              const ordered = placeIds.flatMap((id) => byId.get(id) ?? [])
              // 그사이 장소가 바뀌어 맞지 않으면 그대로 두고 서버 응답(409)을 따른다.
              return ordered.length === day.places.length ? { ...day, places: ordered } : day
            }),
          })
        }
        return { previous }
      },
      onError: (_error, _input, context) => {
        if (context?.previous) {
          queryClient.setQueryData(tripKeys.detail(islandId, tripId), context.previous)
        }
      },
      onSettled: refresh,
    }),
  }
}
