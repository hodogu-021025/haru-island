import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import type { KakaoMapState, KakaoPlaceResult } from './kakaoMap'
import type { TripPlaceInput } from './tripApi'
import calendarStyles from './CalendarModal.module.css'
import styles from './TripTab.module.css'
import { HaruLoader } from '@/shared/ui'

/** 검색 결과는 한 번에 이만큼만 보여 준다. 더 찾으려면 검색어를 좁힌다. */
const RESULT_SIZE = 8
/** 서버 검사와 같은 길이 (specs/trip.md "요청"). 카카오 값이 더 길면 잘라서 보낸다. */
const NAME_MAX_LENGTH = 100
const ADDRESS_MAX_LENGTH = 200
const KAKAO_PLACE_ID = /^[0-9]{1,20}$/

type SearchState =
  | { status: 'idle' }
  | { status: 'searching' }
  | { status: 'done'; query: string; results: KakaoPlaceResult[] }
  | { status: 'failed' }

/** 글자(코드 포인트) 단위로 자른다. 이모지가 반으로 잘리지 않게 한다. */
function cut(text: string, max: number): string {
  return Array.from(text.trim()).slice(0, max).join('')
}

/** 카카오 검색 결과를 장소 추가 요청으로. 형식이 맞지 않는 결과는 null (보내도 서버가 400으로 거절함). */
function toPlaceInput(result: KakaoPlaceResult, dayNumber: number): TripPlaceInput | null {
  const latitude = Number(result.y)
  const longitude = Number(result.x)
  const name = cut(result.place_name, NAME_MAX_LENGTH)
  if (!KAKAO_PLACE_ID.test(result.id) || !name) return null
  if (!Number.isFinite(latitude) || !Number.isFinite(longitude)) return null
  const address = cut(result.road_address_name || result.address_name, ADDRESS_MAX_LENGTH)
  return {
    dayNumber,
    kakaoPlaceId: result.id,
    name,
    address: address || null,
    latitude,
    longitude,
    memo: null,
  }
}

/** "여행 > 관광,명소 > 해수욕장" → "해수욕장" */
function categoryOf(result: KakaoPlaceResult): string {
  return result.category_name.split('>').pop()?.trim() ?? ''
}

/**
 * 장소 검색 → 결과에서 골라 그 날의 맨 뒤에 담기 (specs/trip.md "화면").
 * 결과는 검색창 아래로 펼쳐지고, 담은 장소는 "담음"으로 바뀌어 여러 곳을 이어서 담을 수 있다.
 * 검색어는 브라우저에서 카카오로 바로 가고 우리 서버에는 남지 않는다.
 */
export function PlaceSearch({
  kakao,
  dayNumber,
  addedKakaoIds,
  adding,
  onAdd,
}: {
  kakao: KakaoMapState
  /** 담을 날 (지도에 보이는 날) */
  dayNumber: number
  /** 그 날에 이미 담은 카카오 장소 번호. 결과에서 "담음"으로 보인다. */
  addedKakaoIds: ReadonlySet<string>
  adding: boolean
  onAdd: (input: TripPlaceInput) => void
}) {
  const noteId = useId()
  const rootRef = useRef<HTMLDivElement>(null)
  const [keyword, setKeyword] = useState('')
  const [search, setSearch] = useState<SearchState>({ status: 'idle' })
  // 검색마다 번호를 올린다. 빨리 두 번 찾거나 찾는 중에 닫으면, 늦게 온 앞 결과가 지금 화면을 덮지 않게
  // 마지막 요청의 결과만 받는다.
  const requestRef = useRef(0)
  const ready = kakao.status === 'ready'
  const open = search.status !== 'idle'

  // 펼친 결과는 바깥을 누르거나 Esc로 닫는다.
  useEffect(() => {
    if (!open) return
    const close = () => {
      requestRef.current += 1
      setSearch({ status: 'idle' })
    }
    const onPointerDown = (event: PointerEvent) => {
      if (!rootRef.current?.contains(event.target as Node)) close()
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      // 모달의 Esc(여행 목록으로 돌아가기)까지 가지 않게 여기서 끝낸다.
      event.preventDefault()
      close()
    }
    document.addEventListener('pointerdown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('pointerdown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [open])

  const submit = (event: FormEvent) => {
    event.preventDefault()
    const query = keyword.trim()
    if (kakao.status !== 'ready' || !query) return
    const { maps } = kakao
    const request = ++requestRef.current
    setSearch({ status: 'searching' })
    new maps.services.Places().keywordSearch(
      query,
      (results, status) => {
        if (request !== requestRef.current) return
        if (status === maps.services.Status.ERROR) {
          setSearch({ status: 'failed' })
        } else {
          setSearch({
            status: 'done',
            query,
            results: status === maps.services.Status.OK ? results : [],
          })
        }
      },
      { size: RESULT_SIZE },
    )
  }

  const note =
    kakao.status === 'error'
      ? '카카오맵을 불러오지 못해 지금은 장소를 찾을 수 없어요.'
      : kakao.status === 'loading'
        ? '장소 찾기를 준비하는 중'
        : null

  return (
    <div className={styles.search} ref={rootRef}>
      <form className={styles.searchBar} onSubmit={submit} role="search">
        <input
          className={styles.searchInput}
          value={keyword}
          placeholder={`${dayNumber}일째에 담을 장소 찾기`}
          aria-label="장소 찾기"
          aria-describedby={note ? noteId : undefined}
          aria-expanded={open}
          disabled={!ready}
          onChange={(event) => setKeyword(event.target.value)}
        />
        <button
          type="submit"
          className={styles.searchButton}
          disabled={!ready || !keyword.trim() || search.status === 'searching'}
        >
          찾기
        </button>
      </form>
      {note && (
        <p id={noteId} className={calendarStyles.hint}>
          {kakao.status === 'loading' ? <HaruLoader label={note} /> : note}
        </p>
      )}

      {open && (
        <div className={styles.results} role="region" aria-label="찾은 장소">
          {search.status === 'searching' && (
            <p className={styles.resultsNote}>
              <HaruLoader label="찾는 중" />
            </p>
          )}
          {search.status === 'failed' && (
            <p className={styles.resultsNote} role="alert">
              찾지 못했어요. 잠시 뒤 다시 해 주세요.
            </p>
          )}
          {search.status === 'done' && search.results.length === 0 && (
            <p className={styles.resultsNote}>
              ‘{search.query}’에 맞는 장소가 없어요. 지역 이름을 붙여 보세요.
            </p>
          )}
          {search.status === 'done' && search.results.length > 0 && (
            <ul className={styles.resultList}>
              {search.results.map((result) => {
                const input = toPlaceInput(result, dayNumber)
                const added = addedKakaoIds.has(result.id)
                return (
                  <li key={result.id} className={styles.result}>
                    <div className={styles.resultBody}>
                      <p className={styles.resultName}>
                        {result.place_name}
                        {categoryOf(result) && (
                          <span className={styles.resultCategory}>{categoryOf(result)}</span>
                        )}
                      </p>
                      <p className={styles.resultAddress}>
                        {result.road_address_name || result.address_name}
                      </p>
                    </div>
                    {added ? (
                      <span className={styles.resultAdded}>담음</span>
                    ) : (
                      <button
                        type="button"
                        className={styles.resultAdd}
                        disabled={adding || input === null}
                        onClick={() => {
                          if (input) onAdd(input)
                        }}
                        aria-label={`${result.place_name} ${dayNumber}일째에 담기`}
                      >
                        + {dayNumber}일째
                      </button>
                    )}
                  </li>
                )
              })}
            </ul>
          )}
        </div>
      )}
    </div>
  )
}
