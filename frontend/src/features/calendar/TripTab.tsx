import {
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
  type CSSProperties,
  type FormEvent,
  type PointerEvent as ReactPointerEvent,
  type ReactNode,
} from 'react'
import { getApiError, getHttpStatus } from '@/shared/api'
import { toDateString } from '@/shared/lib'
import { HaruLoader } from '@/shared/ui'
import { useKakaoMap } from './kakaoMap'
import { PlaceSearch } from './PlaceSearch'
import { addDays, formatDate, titleLength } from './scheduleForm'
import { TripMap } from './TripMap'
import {
  dayColor,
  displayedRouteKm,
  distanceKm,
  formatKm,
  routeKm,
  shorterOrder,
  worthTidying,
} from './tripRoute'
import type { Trip, TripDay, TripPlace } from './tripApi'
import {
  formatTripPeriod,
  newTripForm,
  PLACE_MEMO_MAX_LENGTH,
  tripFormToInput,
  tripTiming,
  tripToForm,
  TRIP_TITLE_MAX_LENGTH,
  validateTripForm,
  type TripForm,
  type TripFormError,
} from './tripForm'
import {
  useCreateTrip,
  useDeleteTrip,
  useTrip,
  useTripPlaceMutations,
  useTrips,
  useUpdateTrip,
} from './tripQueries'
import calendarStyles from './CalendarModal.module.css'
import styles from './TripTab.module.css'

/** 여행 탭에서 지금 보고 있는 화면. 캘린더의 여행 띠를 누르면 CalendarModal이 'detail'로 연다. */
export type TripView =
  | { mode: 'list' }
  | { mode: 'create' }
  | { mode: 'detail'; tripId: number }
  | { mode: 'edit'; trip: Trip }

type TripTabProps = {
  islandId: number
  view: TripView
  onViewChange: (view: TripView) => void
  /** 쓰던 메모가 있으면 버려도 되는지 한 번 묻는다. 저장·취소 뒤의 화면 이동에는 쓰지 않는다. */
  canDiscard: () => boolean
  /** 쓰던 내용이 있는지 알린다. 닫거나 화면을 바꾸기 전에 한 번 물어볼 때 쓴다. */
  onDirtyChange: (dirty: boolean) => void
  /** 장소로 새 일정 입력 화면을 연다 (제목은 장소 이름, date는 그 날 'YYYY-MM-DD'). 저장은 사용자가 한다. */
  onMakeSchedule: (title: string, date: string) => void
}

/** 캘린더 모달의 여행 탭 (specs/trip.md "화면"). 여행 목록 → 여행을 열면 날짜별 장소와 지도. */
export function TripTab({
  islandId,
  view,
  onViewChange,
  canDiscard,
  onDirtyChange,
  onMakeSchedule,
}: TripTabProps) {
  switch (view.mode) {
    case 'list':
      return (
        <TripList
          islandId={islandId}
          onOpen={(tripId) => onViewChange({ mode: 'detail', tripId })}
          onCreate={() => onViewChange({ mode: 'create' })}
        />
      )
    case 'create':
      return (
        <TripFormPanel
          islandId={islandId}
          initialForm={newTripForm(toDateString(new Date()))}
          onSaved={(trip) => onViewChange({ mode: 'detail', tripId: trip.id })}
          onCancel={() => onViewChange({ mode: 'list' })}
          onDirtyChange={onDirtyChange}
        />
      )
    case 'edit':
      return (
        <TripFormPanel
          islandId={islandId}
          initialForm={tripToForm(view.trip)}
          tripId={view.trip.id}
          onSaved={(trip) => onViewChange({ mode: 'detail', tripId: trip.id })}
          onCancel={() => onViewChange({ mode: 'detail', tripId: view.trip.id })}
          onDirtyChange={onDirtyChange}
        />
      )
    case 'detail':
      return (
        <TripDetailView
          // 다른 여행을 열면 열려 있던 메모 입력·삭제 확인을 새로 시작한다.
          key={view.tripId}
          islandId={islandId}
          tripId={view.tripId}
          onEdit={(trip) => {
            if (canDiscard()) onViewChange({ mode: 'edit', trip })
          }}
          onBack={() => {
            if (canDiscard()) onViewChange({ mode: 'list' })
          }}
          onDeleted={() => onViewChange({ mode: 'list' })}
          onDirtyChange={onDirtyChange}
          onMakeSchedule={onMakeSchedule}
        />
      )
  }
}

/** 요청 실패를 화면 문구로. 서버 문구가 있으면 그대로 쓴다. */
function errorMessage(error: unknown, fallback: string): string {
  if (getHttpStatus(error) === 409 && getApiError(error)?.code === 'CONFLICT') {
    return '그사이 다른 섬원이 장소를 바꿔서 새로 불러왔어요. 다시 해 주세요.'
  }
  return getApiError(error)?.message ?? fallback
}

const monthFormat = new Intl.DateTimeFormat('ko-KR', { year: 'numeric', month: 'long' })

function monthStart(date: Date): Date {
  return new Date(date.getFullYear(), date.getMonth(), 1)
}

function TripList({
  islandId,
  onOpen,
  onCreate,
}: {
  islandId: number
  onOpen: (tripId: number) => void
  onCreate: () => void
}) {
  const [month, setMonth] = useState(() => monthStart(new Date()))
  const from = toDateString(month)
  const to = toDateString(new Date(month.getFullYear(), month.getMonth() + 1, 1))
  const trips = useTrips(islandId, { from, to })
  // 달을 넘긴 직후에는 새 달을 받는 동안 앞 달 목록(keepPreviousData)이 온다. 새 달 제목 아래 보이지 않게 받는 중으로 둔다.
  const loading = trips.isPending || trips.isPlaceholderData
  const list = loading ? undefined : trips.data
  const today = toDateString(new Date())
  const moveMonth = (delta: number) =>
    setMonth(new Date(month.getFullYear(), month.getMonth() + delta, 1))

  return (
    <section className={styles.list} aria-label="여행 목록">
      <div className={styles.listHeader}>
        <div className={styles.monthNav}>
          <button
            type="button"
            className={calendarStyles.secondaryButton}
            onClick={() => moveMonth(-1)}
            aria-label="이전 달"
          >
            ‹
          </button>
          <h3 className={styles.month}>{monthFormat.format(month)}</h3>
          <button
            type="button"
            className={calendarStyles.secondaryButton}
            onClick={() => moveMonth(1)}
            aria-label="다음 달"
          >
            ›
          </button>
        </div>
        <button type="button" className={calendarStyles.primaryButton} onClick={onCreate}>
          + 여행
        </button>
      </div>

      {trips.isError && (
        <p className={calendarStyles.error} role="alert">
          {errorMessage(trips.error, '여행을 불러오지 못했어요. 연결을 확인해 주세요.')}
        </p>
      )}
      {loading && !trips.isError && (
        <p className={calendarStyles.hint}>
          <HaruLoader label="불러오는 중" />
        </p>
      )}
      {list?.length === 0 && (
        <p className={calendarStyles.hint}>
          이 달에 잡힌 여행이 없어요. [+ 여행]으로 계획을 시작해 보세요.
        </p>
      )}
      <ul className={styles.tripCards}>
        {list?.map((trip) => {
          const timing = tripTiming(trip, today)
          const cardClass = [
            styles.tripCard,
            timing.kind === 'past' && styles.tripCardPast,
            timing.kind === 'ongoing' && styles.tripCardOngoing,
          ]
            .filter(Boolean)
            .join(' ')
          const badgeClass = [
            styles.timing,
            styles[timing.kind],
            timing.kind === 'upcoming' && timing.soon && styles.soon,
          ]
            .filter(Boolean)
            .join(' ')
          return (
            <li key={trip.id}>
              <button type="button" className={cardClass} onClick={() => onOpen(trip.id)}>
                <span className={styles.tripTitleRow}>
                  <span className={styles.tripTitle}>{trip.title}</span>
                  <span className={badgeClass}>{timing.label}</span>
                </span>
                <span className={calendarStyles.detailText}>{formatTripPeriod(trip)}</span>
                <span className={calendarStyles.detailMeta}>{trip.authorName}</span>
                {timing.kind === 'ongoing' && (
                  <>
                    <span className={styles.tripProgressText}>{timing.dayText}</span>
                    {/* 여행 기간 중 오늘까지 지난 만큼 카드 아래에 초록 막대를 채운다 (읽는 내용은 위 글자) */}
                    <span
                      className={styles.tripProgress}
                      style={{ '--progress': timing.progress } as CSSProperties}
                      aria-hidden="true"
                    />
                  </>
                )}
              </button>
            </li>
          )
        })}
      </ul>
    </section>
  )
}

function toFormError(error: unknown): TripFormError | { field: null; message: string } {
  const apiError = getApiError(error)
  if (!apiError)
    return { field: null, message: '저장하지 못했어요. 연결을 확인하고 다시 해 주세요.' }
  const titleError = apiError.fieldErrors?.find((fieldError) => fieldError.field === 'title')
  if (titleError) return { field: 'title', message: titleError.message }
  return { field: null, message: apiError.message }
}

/** 여행 만들기·고치기. 고칠 때도 모든 값을 다시 보낸다. */
function TripFormPanel({
  islandId,
  initialForm,
  tripId,
  onSaved,
  onCancel,
  onDirtyChange,
}: {
  islandId: number
  initialForm: TripForm
  tripId?: number
  onSaved: (trip: Trip) => void
  onCancel: () => void
  onDirtyChange: (dirty: boolean) => void
}) {
  const titleId = useId()
  const titleErrorId = useId()
  const periodErrorId = useId()
  const [form, setForm] = useState(initialForm)
  const [error, setError] = useState<ReturnType<typeof toFormError> | null>(null)
  const createTrip = useCreateTrip(islandId)
  const updateTrip = useUpdateTrip(islandId)
  const saving = createTrip.isPending || updateTrip.isPending
  const editing = tripId !== undefined
  const length = titleLength(form.title)
  const titleError = error?.field === 'title' ? error.message : null
  const periodError = error?.field === 'period' ? error.message : null
  const otherError = error?.field === null ? error.message : null

  const change = (next: TripForm) => {
    setForm(next)
    setError(null)
    onDirtyChange(
      next.title !== initialForm.title ||
        next.start !== initialForm.start ||
        next.lastDay !== initialForm.lastDay,
    )
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    const invalid = validateTripForm(form)
    if (invalid) {
      setError(invalid)
      return
    }
    const input = tripFormToInput(form)
    const handlers = {
      onSuccess: (trip: Trip) => {
        onDirtyChange(false)
        onSaved(trip)
      },
      onError: (e: unknown) => setError(toFormError(e)),
    }
    if (editing) {
      updateTrip.mutate({ tripId, input }, handlers)
    } else {
      createTrip.mutate(input, handlers)
    }
  }

  return (
    <form className={`${calendarStyles.editor} ${styles.form}`} onSubmit={submit} noValidate>
      <h3 className={calendarStyles.editorTitle}>{editing ? '여행 고치기' : '새 여행'}</h3>

      <label htmlFor={titleId} className={calendarStyles.label}>
        여행 이름
        <span
          className={
            length > TRIP_TITLE_MAX_LENGTH ? calendarStyles.counterOver : calendarStyles.counter
          }
        >
          {length}/{TRIP_TITLE_MAX_LENGTH}
        </span>
      </label>
      <input
        id={titleId}
        className={calendarStyles.input}
        value={form.title}
        placeholder="예: 제주 여행"
        onChange={(event) => change({ ...form, title: event.target.value })}
        aria-invalid={titleError !== null}
        aria-describedby={titleError ? titleErrorId : undefined}
        autoFocus
      />
      {titleError && (
        <p id={titleErrorId} className={calendarStyles.error} role="alert">
          {titleError}
        </p>
      )}

      <div className={calendarStyles.period}>
        <label className={calendarStyles.label}>
          시작
          <input
            type="date"
            className={calendarStyles.input}
            value={form.start}
            onChange={(event) => {
              // 시작을 마지막 날 뒤로 옮기면 마지막 날도 따라가게 한다.
              const start = event.target.value
              const lastDay = start > form.lastDay ? addDays(start, 1) : form.lastDay
              change({ ...form, start, lastDay })
            }}
            aria-invalid={periodError !== null}
            aria-describedby={periodError ? periodErrorId : undefined}
          />
        </label>
        <label className={calendarStyles.label}>
          마지막 날
          <input
            type="date"
            className={calendarStyles.input}
            value={form.lastDay}
            min={form.start}
            onChange={(event) => change({ ...form, lastDay: event.target.value })}
            aria-invalid={periodError !== null}
            aria-describedby={periodError ? periodErrorId : undefined}
          />
        </label>
      </div>
      {periodError && (
        <p id={periodErrorId} className={calendarStyles.error} role="alert">
          {periodError}
        </p>
      )}
      {otherError && (
        <p className={calendarStyles.error} role="alert">
          {otherError}
        </p>
      )}

      <div className={calendarStyles.actions}>
        <button type="submit" className={calendarStyles.primaryButton} disabled={saving}>
          {saving ? <HaruLoader size="inline" tone="onColor" label="저장하는 중" /> : '저장'}
        </button>
        <button
          type="button"
          className={calendarStyles.secondaryButton}
          onClick={() => {
            onDirtyChange(false)
            onCancel()
          }}
        >
          취소
        </button>
      </div>
    </form>
  )
}

function TripDetailView({
  islandId,
  tripId,
  onEdit,
  onBack,
  onDeleted,
  onDirtyChange,
  onMakeSchedule,
}: {
  islandId: number
  tripId: number
  onEdit: (trip: Trip) => void
  onBack: () => void
  onDeleted: () => void
  onDirtyChange: (dirty: boolean) => void
  onMakeSchedule: (title: string, date: string) => void
}) {
  const kakao = useKakaoMap()
  const detail = useTrip(islandId, tripId)
  const deleteTrip = useDeleteTrip(islandId)
  const places = useTripPlaceMutations(islandId, tripId)
  const [confirmingDelete, setConfirmingDelete] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  // 메모를 고치고 있는 장소 (한 번에 하나)
  const [memoPlaceId, setMemoPlaceId] = useState<number | null>(null)
  // 지도에 보이고 검색한 장소를 담을 날
  const [selectedDay, setSelectedDay] = useState(1)
  // 목록과 지도에서 함께 강조하는 장소
  const [activePlaceId, setActivePlaceId] = useState<number | null>(null)
  // 목록에서 마우스를 올린(키보드로 가리킨) 장소: 지도에서 앞뒤 구간만 진하게
  const [focusPlaceId, setFocusPlaceId] = useState<number | null>(null)
  // 동선 정리로 순서를 바꾼 직후, 되돌릴 원래 순서
  const [tidyUndo, setTidyUndo] = useState<{
    dayNumber: number
    /** 제안 전 순서 (되돌릴 순서) */
    placeIds: number[]
    /** 제안으로 바꾼 순서 */
    tidiedIds: number[]
  } | null>(null)

  const selectDay = (dayNumber: number) => {
    setSelectedDay(dayNumber)
    setActivePlaceId(null)
    setTidyUndo(null)
  }
  const mapColumnRef = useRef<HTMLDivElement>(null)
  const scrollBehavior = (): ScrollBehavior => (prefersReducedMotion() ? 'auto' : 'smooth')
  const isNarrow = () => window.matchMedia?.(NARROW_LAYOUT).matches ?? false
  // 지도 핀으로 고르면 목록에서도 그 장소가 보이게 한다. 좁은 화면에서는 지도가 목록 아래에 있어,
  // 목록으로 올라가면 방금 누른 지도가 사라지므로 움직이지 않는다.
  const selectFromMap = (placeId: number) => {
    setActivePlaceId(placeId)
    if (isNarrow()) return
    document
      .getElementById(placeElementId(placeId))
      ?.scrollIntoView({ block: 'nearest', behavior: scrollBehavior() })
  }
  const selectPlace = (place: TripPlace) => {
    setSelectedDay(place.dayNumber)
    setActivePlaceId(place.id)
    // 좁은 화면에서는 지도가 목록 아래에 있어 눌러도 바뀐 게 안 보인다. 지도가 보이게 내려 준다.
    if (isNarrow()) {
      mapColumnRef.current?.scrollIntoView({ block: 'nearest', behavior: scrollBehavior() })
    }
  }

  if (detail.isPending)
    return (
      <p className={calendarStyles.hint}>
        <HaruLoader label="불러오는 중" />
      </p>
    )
  if (detail.isError) {
    const gone = getHttpStatus(detail.error) === 404
    return (
      <section className={calendarStyles.editor}>
        <p className={calendarStyles.error} role="alert">
          {gone
            ? '이 여행은 지워졌어요.'
            : errorMessage(detail.error, '여행을 불러오지 못했어요. 연결을 확인해 주세요.')}
        </p>
        <div className={calendarStyles.actions}>
          <button type="button" className={calendarStyles.secondaryButton} onClick={onBack}>
            여행 목록
          </button>
        </div>
      </section>
    )
  }

  const { trip, days } = detail.data
  const onFail = (fallback: string) => (error: unknown) =>
    setActionError(errorMessage(error, fallback))
  const busy = places.update.isPending || places.remove.isPending || places.reorder.isPending
  // 기간을 줄여 고른 날이 없어졌으면 첫째 날을 보여 준다. days는 비지 않는다 (여행은 최소 하루).
  const currentDay = days.find((day) => day.dayNumber === selectedDay) ?? days[0]!
  const placeCount = days.reduce((sum, day) => sum + day.places.length, 0)

  // 고른 날의 동선이 꼬였으면 더 짧은 순서를 권한다. 바꾼 직후에는 되돌리기를 보여 준다.
  const tidy = (() => {
    const dayPlaces = currentDay.places
    // 되돌리기는 지금 순서가 제안으로 바꾼 순서 그대로일 때만 보여 준다. 그 뒤 손으로(끌기·메뉴) 바꾸거나
    // 다른 섬원이 바꿨거나 장소가 늘고 줄었으면, 되돌리면 그 변경까지 없어지므로 보여 주지 않는다.
    if (
      tidyUndo?.dayNumber === currentDay.dayNumber &&
      sameOrder(
        dayPlaces.map((place) => place.id),
        tidyUndo.tidiedIds,
      )
    ) {
      return { kind: 'undo', placeIds: tidyUndo.placeIds } as const
    }
    const order = shorterOrder(dayPlaces)
    if (!order) return null
    const tidied = order.map((index) => dayPlaces[index]!)
    const nowKm = routeKm(dayPlaces)
    const tidiedKm = routeKm(tidied)
    if (!worthTidying(nowKm, tidiedKm)) return null
    return {
      kind: 'suggest',
      savedKm: nowKm - tidiedKm,
      placeIds: tidied.map((place) => place.id),
    } as const
  })()
  const applyTidy = (
    placeIds: number[],
    undo: { dayNumber: number; placeIds: number[] } | null,
  ) => {
    setActionError(null)
    places.reorder.mutate(
      { dayNumber: currentDay.dayNumber, placeIds },
      {
        onSuccess: () => setTidyUndo(undo && { ...undo, tidiedIds: placeIds }),
        onError: onFail('순서를 바꾸지 못했어요. 다시 해 주세요.'),
      },
    )
  }

  const move = (day: TripDay, index: number, delta: number) => {
    const ids = day.places.map((place) => place.id)
    const target = index + delta
    const moving = ids[index]
    const other = ids[target]
    if (moving === undefined || other === undefined) return
    ids[index] = other
    ids[target] = moving
    setActionError(null)
    places.reorder.mutate(
      { dayNumber: day.dayNumber, placeIds: ids },
      { onError: onFail('순서를 바꾸지 못했어요. 다시 해 주세요.') },
    )
  }

  return (
    <section className={styles.detail} aria-label={`여행: ${trip.title}`}>
      <header className={styles.detailHeader}>
        <button type="button" className={styles.backLink} onClick={onBack}>
          ← 여행 목록
        </button>
        <div className={styles.detailHeadRow}>
          <div className={styles.detailHeading}>
            <p className={styles.tripStatus}>{tripStatus(trip, toDateString(new Date()))}</p>
            <h3 className={styles.detailTitle}>{trip.title}</h3>
            <p className={styles.detailSub}>
              {formatTripPeriod(trip)}
              {placeCount > 0 && ` · ${placeCount}곳`}
              <span className={styles.detailAuthor}>{trip.authorName}님이 만든 여행</span>
            </p>
          </div>
          {confirmingDelete ? (
            <div className={calendarStyles.confirm}>
              <p className={calendarStyles.detailText}>
                이 여행과 담아 둔 장소를 모두 지울까요? 섬원 모두에게서 사라져요.
              </p>
              <div className={calendarStyles.actions}>
                <button
                  type="button"
                  className={calendarStyles.dangerButton}
                  disabled={deleteTrip.isPending}
                  onClick={() =>
                    deleteTrip.mutate(trip.id, {
                      onSuccess: onDeleted,
                      onError: onFail('지우지 못했어요. 연결을 확인하고 다시 해 주세요.'),
                    })
                  }
                >
                  {deleteTrip.isPending ? '지우는 중' : '지우기'}
                </button>
                <button
                  type="button"
                  className={calendarStyles.secondaryButton}
                  onClick={() => setConfirmingDelete(false)}
                >
                  그만두기
                </button>
              </div>
            </div>
          ) : (
            (trip.editable || trip.deletable) && (
              <div className={styles.headActions}>
                {trip.editable && (
                  <button
                    type="button"
                    className={calendarStyles.secondaryButton}
                    onClick={() => onEdit(trip)}
                  >
                    고치기
                  </button>
                )}
                {trip.deletable && (
                  <button
                    type="button"
                    className={styles.quietDanger}
                    onClick={() => setConfirmingDelete(true)}
                  >
                    지우기
                  </button>
                )}
              </div>
            )
          )}
        </div>
      </header>

      {actionError && (
        <p className={calendarStyles.error} role="alert">
          {actionError}
        </p>
      )}

      <div className={styles.detailBody}>
        <div className={styles.itinerary}>
          <PlaceSearch
            kakao={kakao}
            dayNumber={currentDay.dayNumber}
            addedKakaoIds={new Set(currentDay.places.map((place) => place.kakaoPlaceId))}
            adding={places.add.isPending}
            onAdd={(input) => {
              setActionError(null)
              places.add.mutate(input, {
                // 지도는 보던 시점을 지키므로, 방금 담은 장소를 골라 화면 밖이면 그쪽으로 옮겨 준다.
                onSuccess: (place) => setActivePlaceId(place.id),
                onError: onFail('장소를 담지 못했어요. 다시 해 주세요.'),
              })
            }}
          />
          {days.map((day) => {
            const selected = day.dayNumber === currentDay.dayNumber
            return (
              <section
                key={day.dayNumber}
                className={selected ? `${styles.day} ${styles.daySelected}` : styles.day}
                style={{ '--day-color': dayColor(day.dayNumber) } as CSSProperties}
                aria-label={`${day.dayNumber}일째`}
              >
                <h4 className={styles.dayHead}>
                  <button
                    type="button"
                    className={styles.dayButton}
                    onClick={() => selectDay(day.dayNumber)}
                    aria-pressed={selected}
                  >
                    <span className={styles.dayNumber}>{day.dayNumber}일째</span>
                    <span className={styles.dayDate}>{formatDate(day.date)}</span>
                    {day.places.length > 0 && (
                      <span className={styles.dayCount}>
                        {day.places.length}곳
                        {/* 두 곳부터 그날 동선의 직선거리 합. 장소 옆에 보이는 구간 거리를 더한 값이라 손으로 더해도 맞는다. */}
                        {day.places.length > 1 && ` · ${formatKm(displayedRouteKm(day.places))}`}
                      </span>
                    )}
                  </button>
                </h4>
                {selected && tidy && (
                  <p className={styles.tidy} role="status">
                    {tidy.kind === 'suggest' ? (
                      <>
                        순서를 바꾸면 {formatKm(tidy.savedKm)} 줄어요
                        <button
                          type="button"
                          className={styles.tidyButton}
                          disabled={busy}
                          onClick={() =>
                            applyTidy(tidy.placeIds, {
                              dayNumber: day.dayNumber,
                              placeIds: day.places.map((place) => place.id),
                            })
                          }
                        >
                          바꾸기
                        </button>
                      </>
                    ) : (
                      <>
                        짧은 순서로 바꿨어요
                        <button
                          type="button"
                          className={styles.tidyButton}
                          disabled={busy}
                          onClick={() => applyTidy(tidy.placeIds, null)}
                        >
                          되돌리기
                        </button>
                      </>
                    )}
                  </p>
                )}
                {day.places.length === 0 ? (
                  <p className={styles.dayEmpty}>
                    {selected
                      ? '위 검색창에서 장소를 찾아 담아 보세요.'
                      : '아직 담은 장소가 없어요.'}
                  </p>
                ) : (
                  <PlaceList
                    order={day.places.map((place) => place.id).join(',')}
                    disabled={busy}
                    onReorder={(placeIds) => {
                      setActionError(null)
                      places.reorder.mutate(
                        { dayNumber: day.dayNumber, placeIds },
                        { onError: onFail('순서를 바꾸지 못했어요. 다시 해 주세요.') },
                      )
                    }}
                  >
                    {day.places.map((place, index) => (
                      <PlaceItem
                        key={place.id}
                        place={place}
                        order={index + 1}
                        legKm={
                          index < day.places.length - 1
                            ? distanceKm(place, day.places[index + 1]!)
                            : null
                        }
                        onFocusChange={(focused) => setFocusPlaceId(focused ? place.id : null)}
                        days={days}
                        isFirst={index === 0}
                        isLast={index === day.places.length - 1}
                        busy={busy}
                        active={activePlaceId === place.id}
                        focused={focusPlaceId === place.id}
                        editingMemo={memoPlaceId === place.id}
                        onSelect={() => selectPlace(place)}
                        onMoveUp={() => move(day, index, -1)}
                        onMoveDown={() => move(day, index, 1)}
                        onMoveToDay={(dayNumber) => {
                          setActionError(null)
                          places.update.mutate(
                            { placeId: place.id, update: { dayNumber } },
                            { onError: onFail('다른 날로 옮기지 못했어요. 다시 해 주세요.') },
                          )
                        }}
                        onEditMemo={() => setMemoPlaceId(place.id)}
                        onMakeSchedule={() => onMakeSchedule(place.name, day.date)}
                        onSaveMemo={(memo) => {
                          setActionError(null)
                          places.update.mutate(
                            { placeId: place.id, update: { memo } },
                            {
                              onSuccess: () => {
                                setMemoPlaceId(null)
                                onDirtyChange(false)
                              },
                              onError: onFail('메모를 저장하지 못했어요. 다시 해 주세요.'),
                            },
                          )
                        }}
                        onCancelMemo={() => {
                          setMemoPlaceId(null)
                          onDirtyChange(false)
                        }}
                        onMemoDirtyChange={onDirtyChange}
                        onRemove={() => {
                          setActionError(null)
                          places.remove.mutate(place.id, {
                            onError: onFail('장소를 지우지 못했어요. 다시 해 주세요.'),
                          })
                        }}
                      />
                    ))}
                  </PlaceList>
                )}
              </section>
            )
          })}
        </div>
        <div ref={mapColumnRef} className={styles.mapColumn}>
          <TripMap
            kakao={kakao}
            places={currentDay.places}
            dayNumber={currentDay.dayNumber}
            color={dayColor(currentDay.dayNumber)}
            activePlaceId={activePlaceId}
            focusPlaceId={focusPlaceId}
            onSelectPlace={selectFromMap}
            onHoverPlace={setFocusPlaceId}
            toolbar={
              days.length > 1 && (
                <div className={styles.dayTabs} role="group" aria-label="지도에 볼 날">
                  {days.map((day) => (
                    <button
                      key={day.dayNumber}
                      type="button"
                      className={
                        day.dayNumber === currentDay.dayNumber
                          ? `${styles.dayTab} ${styles.dayTabSelected}`
                          : styles.dayTab
                      }
                      style={{ '--day-color': dayColor(day.dayNumber) } as CSSProperties}
                      onClick={() => selectDay(day.dayNumber)}
                      aria-pressed={day.dayNumber === currentDay.dayNumber}
                    >
                      {day.dayNumber}일째
                    </button>
                  ))}
                </div>
              )
            }
          />
        </div>
      </div>
    </section>
  )
}

function sameOrder(a: number[], b: number[]): boolean {
  return a.length === b.length && a.every((id, index) => id === b[index])
}

/** 목록 아래에 지도가 오는 화면 너비 (TripTab.module.css의 .detailBody와 맞춘다) */
const NARROW_LAYOUT = '(width < 840px)'

/** 순서가 바뀌거나 장소가 늘 때 움직임 (ms) */
const LIST_MOVE_MS = 320
/** 끌다가 스크롤 영역 위·아래 끝에서 이만큼(px) 안쪽이면 저절로 스크롤한다 */
const DRAG_SCROLL_EDGE = 48
/** 저절로 스크롤할 때 한 프레임에 움직이는 가장 큰 거리 (px) */
const DRAG_SCROLL_STEP = 14

/** 끄는 중인 줄. 자리는 모두 목록 안에서의 위치(px)로 잰다. */
type Drag = {
  pointerId: number
  handle: HTMLElement
  items: HTMLElement[]
  tops: number[]
  heights: number[]
  from: number
  to: number
  /** 누른 점이 끄는 줄 위쪽에서 떨어진 거리 */
  grab: number
  clientY: number
  scroller: HTMLElement | null
  frame: number
}

/**
 * 장소 목록. 순서를 바꾸면 줄이 새 자리로 미끄러져 가고, 새로 담은 장소는 살짝 내려앉으며 나타난다.
 * 그리기 직전 자리와 직후 자리의 차이만큼 되돌려 놓고 풀어 주는 방식(FLIP)이다.
 *
 * 번호 동그라미(data-drag-handle)를 잡고 끌면 순서를 바꾼다. 마우스와 손가락 모두 같은 pointer 이벤트로 받고,
 * 끄는 동안 다른 줄이 비켜 주며, 놓으면 onReorder로 새 순서를 알린다. 키보드는 ⋯ 메뉴의 앞으로·뒤로를 쓴다.
 */
function PlaceList({
  order,
  disabled,
  onReorder,
  children,
}: {
  order: string
  disabled: boolean
  onReorder: (placeIds: number[]) => void
  children: ReactNode
}) {
  const listRef = useRef<HTMLOListElement>(null)
  const topsRef = useRef<Map<string, number> | null>(null)
  const dragRef = useRef<Drag | null>(null)
  // 놓은 뒤 새 순서가 그려질 때까지 줄을 놓은 자리에 붙잡아 둔다. 그려지지 않으면(실패) 이 시간 뒤 풀어 준다.
  const heldRef = useRef<ReturnType<typeof setTimeout> | null>(null)

  const release = (items: HTMLElement[], animate: boolean) => {
    if (heldRef.current) clearTimeout(heldRef.current)
    heldRef.current = null
    resetRows(items, animate)
  }

  useLayoutEffect(() => {
    const list = listRef.current
    if (!list) return
    const items = rowsOf(list)
    // 끌어다 놓은 줄은 놓은 자리(지금 보이는 자리)에서 새 자리로 움직이게, 붙잡아 둔 것을 푼 뒤 잰다.
    if (heldRef.current) clearTimeout(heldRef.current)
    heldRef.current = null
    resetRows(items, false)
    finishMotion(items)
    const previous = topsRef.current
    // 목록 안에서의 자리로 잰다. 목록 위의 안내(순서 정리 제안 등)가 생겨 목록째 밀려도 줄은 움직이지 않게.
    const topOf = (item: HTMLElement) =>
      item.getBoundingClientRect().top - list.getBoundingClientRect().top
    const tops = new Map(items.map((item) => [item.dataset.flipId!, topOf(item)]))
    topsRef.current = tops
    // 처음 그릴 때(날을 펼침)는 움직이지 않는다.
    if (!previous || prefersReducedMotion()) return
    items.forEach((item) => {
      const before = previous.get(item.dataset.flipId!)
      const options = { duration: LIST_MOVE_MS, easing: 'cubic-bezier(0.3, 1.2, 0.5, 1)' }
      if (before === undefined) {
        item.animate(
          [
            { opacity: 0, transform: 'translateY(-6px)' },
            { opacity: 1, transform: 'none' },
          ],
          options,
        )
        return
      }
      const moved = before - tops.get(item.dataset.flipId!)!
      if (Math.abs(moved) > 1) {
        item.animate([{ transform: `translateY(${moved}px)` }, { transform: 'none' }], options)
      }
    })
  }, [order])

  // 끄는 도중에 목록이 사라지면(날 삭제 등) 저절로 스크롤을 멈춘다.
  useEffect(
    () => () => {
      if (dragRef.current) cancelAnimationFrame(dragRef.current.frame)
      if (heldRef.current) clearTimeout(heldRef.current)
    },
    [],
  )

  /** 지금 포인터 위치에 맞춰 끄는 줄을 옮기고, 들어갈 자리를 정해 다른 줄을 비켜 준다. */
  const layout = (drag: Drag) => {
    const list = listRef.current
    if (!list) return
    const { items, tops, heights, from } = drag
    const last = items.length - 1
    const pointerTop = drag.clientY - list.getBoundingClientRect().top - drag.grab
    // 목록 밖으로는 끌려 나가지 않게 처음과 끝 줄 사이에 묶는다.
    const top = Math.min(
      Math.max(pointerTop, tops[0]!),
      tops[last]! + heights[last]! - heights[from]!,
    )
    items[from]!.style.transform = `translateY(${top - tops[from]!}px)`
    // 끄는 줄의 앞 끝(위로 끌 때는 윗변, 아래로 끌 때는 아랫변)이 다른 줄의 가운데를 넘으면 그 자리로 간다.
    // 가운데끼리 비교하면 처음·끝 줄에 묶인 채로 가운데가 "같아질" 뿐 넘지 못해 맨 앞·맨 뒤로 갈 수 없다.
    const bottom = top + heights[from]!
    let to = from
    for (let i = from + 1; i <= last; i++) if (bottom > tops[i]! + heights[i]! / 2) to = i
    for (let i = from - 1; i >= 0; i--) if (top < tops[i]! + heights[i]! / 2) to = i
    drag.to = to
    items.forEach((item, i) => {
      // 놓으면 갈 자리의 번호를 미리 보여 준다.
      const slot = i === from ? to : from < i && i <= to ? i - 1 : to <= i && i < from ? i + 1 : i
      showLiveOrder(item, slot === i ? null : slot + 1)
      if (i === from) return
      const shift = from < i && i <= to ? -heights[from]! : to <= i && i < from ? heights[from]! : 0
      item.style.transform = shift ? `translateY(${shift}px)` : ''
    })
  }

  /** 스크롤 영역 끝에 가까우면 조금씩 스크롤하며 계속 따라간다. */
  const autoScroll = () => {
    const drag = dragRef.current
    if (!drag) return
    const box = drag.scroller?.getBoundingClientRect()
    if (drag.scroller && box) {
      const up = box.top + DRAG_SCROLL_EDGE - drag.clientY
      const down = drag.clientY - (box.bottom - DRAG_SCROLL_EDGE)
      const step =
        up > 0
          ? -Math.min(DRAG_SCROLL_STEP, up / 3)
          : down > 0
            ? Math.min(DRAG_SCROLL_STEP, down / 3)
            : 0
      if (step) {
        drag.scroller.scrollTop += step
        layout(drag)
      }
    }
    drag.frame = requestAnimationFrame(autoScroll)
  }

  const onPointerDown = (event: ReactPointerEvent<HTMLOListElement>) => {
    const list = listRef.current
    if (disabled || !list || dragRef.current || event.button !== 0) return
    const handle = (event.target as HTMLElement).closest<HTMLElement>('[data-drag-handle]')
    const row = handle?.closest<HTMLElement>('[data-flip-id]')
    const items = rowsOf(list)
    const from = row ? items.indexOf(row) : -1
    if (!handle || from < 0 || items.length < 2) return
    event.preventDefault()
    handle.setPointerCapture(event.pointerId)
    release(items, false)
    // 방금 놓은 줄이 아직 미끄러지는 중이면 그 움직임이 자리 재기에 섞인다. 끝난 모습으로 놓고 잰다.
    finishMotion(items)
    const listTop = list.getBoundingClientRect().top
    const tops = items.map((item) => item.getBoundingClientRect().top - listTop)
    items.forEach((item, i) => {
      // "동작 줄이기"면 비켜 주는 줄도 미끄러지지 않고 바로 자리를 옮긴다.
      item.style.transition = i === from || prefersReducedMotion() ? 'none' : 'transform 0.2s ease'
    })
    row!.classList.add(styles.placeDragging ?? '')
    list.dataset.dragging = ''
    const drag: Drag = {
      pointerId: event.pointerId,
      handle,
      items,
      tops,
      heights: items.map((item) => item.getBoundingClientRect().height),
      from,
      to: from,
      grab: event.clientY - listTop - tops[from]!,
      clientY: event.clientY,
      scroller: scrollParentOf(list),
      frame: 0,
    }
    dragRef.current = drag
    drag.frame = requestAnimationFrame(autoScroll)
  }

  const onPointerMove = (event: ReactPointerEvent<HTMLOListElement>) => {
    const drag = dragRef.current
    if (!drag || event.pointerId !== drag.pointerId) return
    drag.clientY = event.clientY
    layout(drag)
  }

  const finish = (event: ReactPointerEvent<HTMLOListElement>, dropped: boolean) => {
    const drag = dragRef.current
    const list = listRef.current
    if (!drag || !list || event.pointerId !== drag.pointerId) return
    dragRef.current = null
    cancelAnimationFrame(drag.frame)
    delete list.dataset.dragging
    if (drag.handle.hasPointerCapture(drag.pointerId)) {
      drag.handle.releasePointerCapture(drag.pointerId)
    }
    const { items, from, to } = drag
    if (!dropped || to === from) {
      release(items, true)
      return
    }
    // 지금 보이는 자리를 "그리기 전 자리"로 적어 두고, 새 순서가 그려지면 거기서 새 자리로 움직인다.
    const listTop = list.getBoundingClientRect().top
    topsRef.current = new Map(
      items.map((item) => [item.dataset.flipId!, item.getBoundingClientRect().top - listTop]),
    )
    items[from]!.classList.remove(styles.placeDragging ?? '')
    heldRef.current = setTimeout(() => release(items, true), 1500)
    const ids = items.map((item) => Number(item.dataset.flipId))
    const [moving] = ids.splice(from, 1)
    ids.splice(to, 0, moving!)
    onReorder(ids)
  }

  return (
    <ol
      ref={listRef}
      className={styles.places}
      data-draggable={disabled ? undefined : ''}
      onPointerDown={onPointerDown}
      onPointerMove={onPointerMove}
      onPointerUp={(event) => finish(event, true)}
      onPointerCancel={(event) => finish(event, false)}
      // 손잡이가 포인터를 놓치면(다른 창으로 바뀜 등) pointerup이 오지 않으므로 취소로 본다.
      // 정상적으로 놓은 뒤에도 불리지만, 그때는 이미 끝난 뒤라 아무 일도 하지 않는다.
      onLostPointerCapture={(event) => finish(event, false)}
    >
      {children}
    </ol>
  )
}

function rowsOf(list: HTMLOListElement): HTMLElement[] {
  return [...list.children].filter(
    (child): child is HTMLElement => child instanceof HTMLElement && !!child.dataset.flipId,
  )
}

/** 끌기로 옮겨 둔 줄을 제자리로. animate면 미끄러져 돌아간다. */
/** 줄에 걸린 움직임(미끄러짐·나타남)을 끝난 모습으로 바로 넘긴다. 자리를 재기 전에 부른다. */
function finishMotion(items: HTMLElement[]) {
  items.forEach((item) => item.getAnimations().forEach((animation) => animation.finish()))
}

function resetRows(items: HTMLElement[], animate: boolean) {
  items.forEach((item) => {
    item.style.transition =
      animate && !prefersReducedMotion() ? `transform ${LIST_MOVE_MS}ms ease` : ''
    item.style.transform = ''
    item.classList.remove(styles.placeDragging ?? '')
    showLiveOrder(item, null)
  })
}

/**
 * 끄는 동안 번호 동그라미에 바뀔 번호를 보여 준다. 번호 글자는 React가 그린 것이라 직접 바꾸지 않고,
 * 속성에 적어 CSS(attr)로 덮어 보여 준다. null이면 원래 번호로.
 */
function showLiveOrder(item: HTMLElement, order: number | null) {
  const handle = item.querySelector<HTMLElement>('[data-drag-handle]')
  if (!handle) return
  if (order === null) delete handle.dataset.liveOrder
  else handle.dataset.liveOrder = String(order)
}

/** 세로로 스크롤되는 가장 가까운 조상 (모달 본문). 없으면 null */
function scrollParentOf(element: HTMLElement): HTMLElement | null {
  for (let node = element.parentElement; node; node = node.parentElement) {
    const { overflowY } = getComputedStyle(node)
    if ((overflowY === 'auto' || overflowY === 'scroll') && node.scrollHeight > node.clientHeight) {
      return node
    }
  }
  return null
}

function prefersReducedMotion(): boolean {
  return window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false
}

/** 장소 한 줄. 누르면 지도에서 그 장소를 보여 주고, 고치는 일은 ⋯ 메뉴에 모은다. */
function PlaceItem({
  place,
  order,
  legKm,
  onFocusChange,
  days,
  isFirst,
  isLast,
  busy,
  active,
  focused,
  editingMemo,
  onSelect,
  onMoveUp,
  onMoveDown,
  onMoveToDay,
  onEditMemo,
  onMakeSchedule,
  onSaveMemo,
  onCancelMemo,
  onMemoDirtyChange,
  onRemove,
}: {
  place: TripPlace
  order: number
  /** 다음 장소까지의 직선거리. 마지막 장소면 null */
  legKm: number | null
  onFocusChange: (focused: boolean) => void
  days: TripDay[]
  isFirst: boolean
  isLast: boolean
  busy: boolean
  active: boolean
  /** 목록이나 지도에서 가리킨 장소 */
  focused: boolean
  editingMemo: boolean
  onSelect: () => void
  onMoveUp: () => void
  onMoveDown: () => void
  onMoveToDay: (dayNumber: number) => void
  onEditMemo: () => void
  onMakeSchedule: () => void
  onSaveMemo: (memo: string) => void
  onCancelMemo: () => void
  onMemoDirtyChange: (dirty: boolean) => void
  onRemove: () => void
}) {
  const [confirmingRemove, setConfirmingRemove] = useState(false)

  return (
    <li
      id={placeElementId(place.id)}
      data-flip-id={place.id}
      className={[styles.place, active && styles.placeActive, focused && styles.placeFocused]
        .filter(Boolean)
        .join(' ')}
      onMouseEnter={() => onFocusChange(true)}
      onMouseLeave={() => onFocusChange(false)}
      onFocus={() => onFocusChange(true)}
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) onFocusChange(false)
      }}
    >
      <span className={styles.order} aria-hidden="true" data-drag-handle title="끌어서 순서 바꾸기">
        {order}
      </span>
      <div className={styles.placeBody}>
        <div className={styles.placeRow}>
          <button
            type="button"
            className={styles.placeMain}
            onClick={onSelect}
            aria-pressed={active}
            aria-label={`${order}. ${place.name} 지도에서 보기`}
          >
            <span className={styles.placeName}>{place.name}</span>
            {place.address && <span className={styles.placeAddress}>{place.address}</span>}
          </button>
          {legKm !== null && (
            <span className={styles.leg}>
              <span className={styles.srOnly}>다음 장소까지 </span>
              <span aria-hidden="true">↓ </span>
              {formatKm(legKm)}
            </span>
          )}
          {!editingMemo && !confirmingRemove && (
            <PlaceMenu
              place={place}
              days={days}
              isFirst={isFirst}
              isLast={isLast}
              busy={busy}
              onMoveUp={onMoveUp}
              onMoveDown={onMoveDown}
              onMoveToDay={onMoveToDay}
              onEditMemo={onEditMemo}
              onMakeSchedule={onMakeSchedule}
              onRemove={() => setConfirmingRemove(true)}
            />
          )}
        </div>
        {editingMemo ? (
          <MemoEditor
            initial={place.memo ?? ''}
            saving={busy}
            onSave={onSaveMemo}
            onCancel={onCancelMemo}
            onDirtyChange={onMemoDirtyChange}
          />
        ) : (
          place.memo && <p className={styles.memo}>{place.memo}</p>
        )}
        {confirmingRemove && (
          <div className={styles.removeConfirm}>
            <span>이 장소를 지울까요?</span>
            <button
              type="button"
              className={calendarStyles.dangerButton}
              disabled={busy}
              onClick={onRemove}
            >
              지우기
            </button>
            <button
              type="button"
              className={calendarStyles.secondaryButton}
              onClick={() => setConfirmingRemove(false)}
            >
              그만두기
            </button>
          </div>
        )}
      </div>
    </li>
  )
}

/** 장소 고치기 메뉴: 순서, 다른 날로, 메모, 지우기. 바깥을 누르거나 Esc로 닫는다. */
function PlaceMenu({
  place,
  days,
  isFirst,
  isLast,
  busy,
  onMoveUp,
  onMoveDown,
  onMoveToDay,
  onEditMemo,
  onMakeSchedule,
  onRemove,
}: {
  place: TripPlace
  days: TripDay[]
  isFirst: boolean
  isLast: boolean
  busy: boolean
  onMoveUp: () => void
  onMoveDown: () => void
  onMoveToDay: (dayNumber: number) => void
  onEditMemo: () => void
  onMakeSchedule: () => void
  onRemove: () => void
}) {
  const menuId = useId()
  const rootRef = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)

  useEffect(() => {
    if (!open) return
    const onPointerDown = (event: PointerEvent) => {
      if (!rootRef.current?.contains(event.target as Node)) setOpen(false)
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      // 모달의 Esc(여행 목록으로 돌아가기)까지 가지 않게 여기서 끝낸다.
      event.preventDefault()
      setOpen(false)
    }
    document.addEventListener('pointerdown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('pointerdown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [open])

  const run = (action: () => void) => () => {
    setOpen(false)
    action()
  }

  return (
    <div className={styles.menuRoot} ref={rootRef}>
      <button
        type="button"
        className={styles.menuButton}
        onClick={() => setOpen(!open)}
        aria-label={`${place.name} 고치기`}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
      >
        ⋯
      </button>
      {open && (
        <div id={menuId} className={styles.menu} role="menu">
          <p className={styles.menuMeta}>{place.addedByName}님이 담음</p>
          <button
            type="button"
            role="menuitem"
            className={styles.menuItem}
            disabled={busy || isFirst}
            onClick={run(onMoveUp)}
          >
            앞으로 옮기기
          </button>
          <button
            type="button"
            role="menuitem"
            className={styles.menuItem}
            disabled={busy || isLast}
            onClick={run(onMoveDown)}
          >
            뒤로 옮기기
          </button>
          {days
            .filter((day) => day.dayNumber !== place.dayNumber)
            .map((day) => (
              <button
                key={day.dayNumber}
                type="button"
                role="menuitem"
                className={styles.menuItem}
                disabled={busy}
                onClick={run(() => onMoveToDay(day.dayNumber))}
              >
                {day.dayNumber}일째로 옮기기
              </button>
            ))}
          <button
            type="button"
            role="menuitem"
            className={styles.menuItem}
            onClick={run(onEditMemo)}
          >
            {place.memo ? '메모 고치기' : '메모 남기기'}
          </button>
          <button
            type="button"
            role="menuitem"
            className={styles.menuItem}
            onClick={run(onMakeSchedule)}
          >
            일정으로 만들기
          </button>
          <button
            type="button"
            role="menuitem"
            className={`${styles.menuItem} ${styles.menuDanger}`}
            onClick={run(onRemove)}
          >
            지우기
          </button>
        </div>
      )}
    </div>
  )
}

/** 머리의 한 줄 상태: "11일 남음", "여행 중 · 2일째", "다녀온 여행". 날짜는 'YYYY-MM-DD' 문자열 */
function tripStatus(trip: Trip, today: string): string {
  const dayOf = (date: string) =>
    Date.UTC(+date.slice(0, 4), +date.slice(5, 7) - 1, +date.slice(8, 10))
  const diff = Math.round((dayOf(trip.startDate) - dayOf(today)) / 86_400_000)
  if (diff > 0) return diff === 1 ? '내일 떠나요' : `${diff}일 남음`
  if (today < trip.endDate) return `여행 중 · ${1 - diff}일째`
  return '다녀온 여행'
}

/** 지도 핀을 눌렀을 때 목록에서 그 장소를 찾아 보이게 하려고 쓰는 id */
function placeElementId(placeId: number): string {
  return `trip-place-${placeId}`
}

function MemoEditor({
  initial,
  saving,
  onSave,
  onCancel,
  onDirtyChange,
}: {
  initial: string
  saving: boolean
  onSave: (memo: string) => void
  onCancel: () => void
  onDirtyChange: (dirty: boolean) => void
}) {
  const [memo, setMemo] = useState(initial)
  const length = titleLength(memo)
  const tooLong = length > PLACE_MEMO_MAX_LENGTH

  return (
    <form
      className={styles.memoForm}
      onSubmit={(event) => {
        event.preventDefault()
        if (!tooLong) onSave(memo.trim())
      }}
    >
      <div className={styles.memoRow}>
        <input
          className={calendarStyles.input}
          value={memo}
          placeholder="짧은 메모 (비우면 메모 없음)"
          aria-label="메모"
          aria-invalid={tooLong}
          onChange={(event) => {
            setMemo(event.target.value)
            onDirtyChange(event.target.value !== initial)
          }}
          autoFocus
        />
        <span className={tooLong ? calendarStyles.counterOver : calendarStyles.counter}>
          {length}/{PLACE_MEMO_MAX_LENGTH}
        </span>
      </div>
      <div className={calendarStyles.actions}>
        <button type="submit" className={calendarStyles.primaryButton} disabled={saving || tooLong}>
          저장
        </button>
        <button type="button" className={calendarStyles.secondaryButton} onClick={onCancel}>
          취소
        </button>
      </div>
    </form>
  )
}
