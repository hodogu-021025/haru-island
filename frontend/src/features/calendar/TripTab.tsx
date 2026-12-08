import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { getApiError, getHttpStatus } from '@/shared/api'
import { toDateString } from '@/shared/lib'
import { useKakaoMap } from './kakaoMap'
import { PlaceSearch } from './PlaceSearch'
import { addDays, formatDate, titleLength } from './scheduleForm'
import { TripMap } from './TripMap'
import type { Trip, TripDay, TripPlace } from './tripApi'
import {
  formatTripPeriod,
  newTripForm,
  PLACE_MEMO_MAX_LENGTH,
  tripFormToInput,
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
}

/** 캘린더 모달의 여행 탭 (specs/trip.md "화면"). 여행 목록 → 여행을 열면 날짜별 장소와 지도. */
export function TripTab({ islandId, view, onViewChange, canDiscard, onDirtyChange }: TripTabProps) {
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
      {trips.isPending && <p className={calendarStyles.hint}>불러오는 중…</p>}
      {trips.data?.length === 0 && (
        <p className={calendarStyles.hint}>
          이 달에 잡힌 여행이 없어요. [+ 여행]으로 계획을 시작해 보세요.
        </p>
      )}
      <ul className={styles.tripCards}>
        {trips.data?.map((trip) => (
          <li key={trip.id}>
            <button type="button" className={styles.tripCard} onClick={() => onOpen(trip.id)}>
              <span className={styles.tripTitle}>{trip.title}</span>
              <span className={calendarStyles.detailText}>{formatTripPeriod(trip)}</span>
              <span className={calendarStyles.detailMeta}>{trip.authorName}</span>
            </button>
          </li>
        ))}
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
          {saving ? '저장 중' : '저장'}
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
}: {
  islandId: number
  tripId: number
  onEdit: (trip: Trip) => void
  onBack: () => void
  onDeleted: () => void
  onDirtyChange: (dirty: boolean) => void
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

  // 지도 핀으로 고르면 목록에서도 그 장소가 보이게 한다 (목록에서 고른 경우는 이미 보이므로 움직이지 않음).
  useEffect(() => {
    if (activePlaceId === null) return
    document
      .getElementById(placeElementId(activePlaceId))
      ?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
  }, [activePlaceId])

  const selectDay = (dayNumber: number) => {
    setSelectedDay(dayNumber)
    setActivePlaceId(null)
  }
  const selectPlace = (place: TripPlace) => {
    setSelectedDay(place.dayNumber)
    setActivePlaceId(place.id)
  }

  if (detail.isPending) return <p className={calendarStyles.hint}>불러오는 중…</p>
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
        <div>
          <h3 className={styles.detailTitle}>{trip.title}</h3>
          <p className={calendarStyles.detailText}>{formatTripPeriod(trip)}</p>
          <p className={calendarStyles.detailMeta}>{trip.authorName}</p>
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
          <div className={calendarStyles.actions}>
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
                className={calendarStyles.dangerButton}
                onClick={() => setConfirmingDelete(true)}
              >
                지우기
              </button>
            )}
            <button type="button" className={calendarStyles.secondaryButton} onClick={onBack}>
              여행 목록
            </button>
          </div>
        )}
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
                      <span className={styles.dayCount}>{day.places.length}곳</span>
                    )}
                  </button>
                </h4>
                {day.places.length === 0 ? (
                  <p className={styles.dayEmpty}>
                    {selected
                      ? '위 검색창에서 장소를 찾아 담아 보세요.'
                      : '아직 담은 장소가 없어요.'}
                  </p>
                ) : (
                  <ol className={styles.places}>
                    {day.places.map((place, index) => (
                      <PlaceItem
                        key={place.id}
                        place={place}
                        order={index + 1}
                        days={days}
                        isFirst={index === 0}
                        isLast={index === day.places.length - 1}
                        busy={busy}
                        active={activePlaceId === place.id}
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
                  </ol>
                )}
              </section>
            )
          })}
        </div>
        <div className={styles.mapColumn}>
          <TripMap
            kakao={kakao}
            places={currentDay.places}
            dayNumber={currentDay.dayNumber}
            activePlaceId={activePlaceId}
            onSelectPlace={setActivePlaceId}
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

/** 장소 한 줄. 누르면 지도에서 그 장소를 보여 주고, 고치는 일은 ⋯ 메뉴에 모은다. */
function PlaceItem({
  place,
  order,
  days,
  isFirst,
  isLast,
  busy,
  active,
  editingMemo,
  onSelect,
  onMoveUp,
  onMoveDown,
  onMoveToDay,
  onEditMemo,
  onSaveMemo,
  onCancelMemo,
  onMemoDirtyChange,
  onRemove,
}: {
  place: TripPlace
  order: number
  days: TripDay[]
  isFirst: boolean
  isLast: boolean
  busy: boolean
  active: boolean
  editingMemo: boolean
  onSelect: () => void
  onMoveUp: () => void
  onMoveDown: () => void
  onMoveToDay: (dayNumber: number) => void
  onEditMemo: () => void
  onSaveMemo: (memo: string) => void
  onCancelMemo: () => void
  onMemoDirtyChange: (dirty: boolean) => void
  onRemove: () => void
}) {
  const [confirmingRemove, setConfirmingRemove] = useState(false)

  return (
    <li
      id={placeElementId(place.id)}
      className={active ? `${styles.place} ${styles.placeActive}` : styles.place}
    >
      <span className={styles.order} aria-hidden="true">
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
