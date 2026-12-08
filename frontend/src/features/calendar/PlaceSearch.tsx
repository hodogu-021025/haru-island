import { useId, useState, type FormEvent } from 'react'
import type { KakaoMapState, KakaoPlaceResult } from './kakaoMap'
import type { TripPlaceInput } from './tripApi'
import calendarStyles from './CalendarModal.module.css'
import styles from './TripTab.module.css'

/** 검색 결과는 한 번에 이만큼만 보여 준다. 더 찾으려면 검색어를 좁힌다. */
const RESULT_SIZE = 8
/** 서버 검사와 같은 길이 (specs/trip.md "요청"). 카카오 값이 더 길면 잘라서 보낸다. */
const NAME_MAX_LENGTH = 100
const ADDRESS_MAX_LENGTH = 200
const KAKAO_PLACE_ID = /^[0-9]{1,20}$/

type SearchState =
  | { status: 'idle' }
  | { status: 'searching' }
  | { status: 'done'; results: KakaoPlaceResult[] }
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

/**
 * 장소 검색 → 결과에서 골라 그 날의 맨 뒤에 담기 (specs/trip.md "화면").
 * 검색어는 브라우저에서 카카오로 바로 가고 우리 서버에는 남지 않는다.
 */
export function PlaceSearch({
  kakao,
  dayNumber,
  adding,
  onAdd,
}: {
  kakao: KakaoMapState
  /** 담을 날 (지도에 보이는 날) */
  dayNumber: number
  adding: boolean
  onAdd: (input: TripPlaceInput) => void
}) {
  const noteId = useId()
  const [keyword, setKeyword] = useState('')
  const [search, setSearch] = useState<SearchState>({ status: 'idle' })
  const ready = kakao.status === 'ready'

  const submit = (event: FormEvent) => {
    event.preventDefault()
    const query = keyword.trim()
    if (kakao.status !== 'ready' || !query) return
    const { maps } = kakao
    setSearch({ status: 'searching' })
    new maps.services.Places().keywordSearch(
      query,
      (results, status) => {
        if (status === maps.services.Status.ERROR) {
          setSearch({ status: 'failed' })
        } else {
          setSearch({ status: 'done', results: status === maps.services.Status.OK ? results : [] })
        }
      },
      { size: RESULT_SIZE },
    )
  }

  const note =
    kakao.status === 'error'
      ? '카카오맵을 불러오지 못해 지금은 장소 검색을 쓸 수 없어요. 담아 둔 장소는 그대로 고칠 수 있어요.'
      : kakao.status === 'loading'
        ? '장소 검색을 준비하는 중…'
        : null

  return (
    <div className={styles.search}>
      <form className={styles.searchRow} onSubmit={submit} role="search">
        <input
          className={calendarStyles.input}
          value={keyword}
          placeholder="장소 검색 (예: 제주 협재해변)"
          aria-label="장소 검색"
          aria-describedby={note ? noteId : undefined}
          disabled={!ready}
          onChange={(event) => setKeyword(event.target.value)}
        />
        <button
          type="submit"
          className={calendarStyles.secondaryButton}
          disabled={!ready || !keyword.trim() || search.status === 'searching'}
        >
          검색
        </button>
      </form>
      {note && (
        <p id={noteId} className={calendarStyles.hint}>
          {note}
        </p>
      )}

      {search.status === 'searching' && <p className={calendarStyles.hint}>찾는 중…</p>}
      {search.status === 'failed' && (
        <p className={calendarStyles.error} role="alert">
          검색하지 못했어요. 잠시 뒤 다시 해 주세요.
        </p>
      )}
      {search.status === 'done' && search.results.length === 0 && (
        <p className={calendarStyles.hint}>찾는 장소가 없어요. 지역 이름을 붙여 보세요.</p>
      )}
      {search.status === 'done' && search.results.length > 0 && (
        <div className={styles.results}>
          <div className={styles.resultsHeader}>
            <span>{dayNumber}일째에 담을 장소를 고르세요</span>
            <button
              type="button"
              className={styles.textButton}
              onClick={() => setSearch({ status: 'idle' })}
            >
              닫기
            </button>
          </div>
          <ul className={styles.resultList}>
            {search.results.map((result) => {
              const input = toPlaceInput(result, dayNumber)
              return (
                <li key={result.id} className={styles.result}>
                  <div className={styles.resultBody}>
                    <p className={styles.placeName}>{result.place_name}</p>
                    <p className={calendarStyles.detailMeta}>
                      {result.road_address_name || result.address_name}
                    </p>
                  </div>
                  <button
                    type="button"
                    className={styles.textButton}
                    disabled={adding || input === null}
                    onClick={() => {
                      if (input) onAdd(input)
                    }}
                    aria-label={`${result.place_name} ${dayNumber}일째에 담기`}
                  >
                    담기
                  </button>
                </li>
              )
            })}
          </ul>
        </div>
      )}
    </div>
  )
}
