import { useRef, useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { getApiError } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import type { OwnedItem } from './shopApi'
import { dateFormat, focusOnMount } from './shared'
import styles from './MemberShop.module.css'

/**
 * 산 테마를 내 섬에 적용하는 데 필요한 것. 섬 화면이 섬 기능에서 꺼내 넘겨 준다 (상점은 섬 기능을 직접 부르지 않는다).
 * 넘기지 않으면 보유 아이템은 목록만 보인다.
 */
export type IslandThemeControl = {
  /** 테마를 적용할 내 섬의 이름. 다른 섬에 있을 때도 어느 섬이 바뀌는지 알 수 있게 보여 준다. */
  islandName: string
  /**
   * 내 섬에 지금 적용한 테마 코드(섬 목록의 theme). 아이템의 assetKey와 같으면 그 테마가 적용 중이다. null이면 기본 테마.
   * 섬 정보의 themeItemId 대신 이 값을 쓰는 것은, 섬 화면이 이미 가진 섬 목록만으로 내 섬을 알 수 있어서다.
   */
  appliedThemeCode: string | null
  /** itemId가 null이면 기본 테마로 되돌린다. 실패하면 서버 오류를 그대로 던진다. */
  apply: (itemId: number | null) => Promise<void>
}

type ApplyRequest = { itemId: number | null; name: string }

/** 보유 아이템 목록. 테마는 내 섬에 적용하거나(적용 중이면) 기본 테마로 되돌릴 수 있다. */
export function OwnedItems({
  items,
  islandTheme,
  disabled,
  onFailure,
}: {
  items: OwnedItem[]
  islandTheme?: IslandThemeControl
  disabled: boolean
  /** 적용에 실패하면 부른다. 상점은 보유 목록을 다시 불러온다 (갖지 않은 테마면 404, specs/errors.md "목록 새로고침"). */
  onFailure: () => void
}) {
  const [successMessage, setSuccessMessage] = useState('')
  const list = useRef<HTMLDivElement>(null)
  const apply = useMutation({
    mutationFn: async ({ itemId }: ApplyRequest) => {
      if (!islandTheme) throw new Error('적용할 내 섬이 없음')
      await islandTheme.apply(itemId)
    },
    onMutate: () => setSuccessMessage(''),
    onSuccess: (_, { itemId, name }) =>
      setSuccessMessage(
        itemId === null
          ? `내 섬(${islandTheme?.islandName})을 기본 테마로 바꿨어요.`
          : `내 섬(${islandTheme?.islandName})에 ${name} 테마를 적용했어요.`,
      ),
    onError: onFailure,
  })
  const busy = disabled || apply.isPending
  const request = (next: ApplyRequest) => {
    // 누른 버튼이 잠기면 초점이 페이지 맨 앞으로 빠지므로, 결과 문구가 뜰 때까지 목록에 둔다.
    list.current?.focus()
    apply.mutate(next)
  }
  const pendingItemId = apply.isPending ? apply.variables.itemId : undefined

  return (
    <div ref={list} tabIndex={-1} className={styles.ownedList}>
      {successMessage && (
        <p role="status" className={styles.notice} tabIndex={-1} ref={focusOnMount}>
          {successMessage}
        </p>
      )}
      {apply.isError && (
        <p role="alert" tabIndex={-1} ref={focusOnMount}>
          {getApiError(apply.error)?.message ?? '테마를 적용하지 못했어요. 다시 시도해 주세요.'}
        </p>
      )}
      {islandTheme && items.some((item) => item.type === 'THEME') && (
        <p className={styles.ownedHint}>
          테마는 내 섬({islandTheme.islandName})에 적용할 수 있어요.
        </p>
      )}
      <ul className={styles.rows}>
        {items.map((item) => {
          const isApplied = islandTheme?.appliedThemeCode === item.assetKey
          return (
            <li key={item.itemId}>
              <div>
                <strong>{item.name}</strong>
                <span>
                  {dateFormat.format(new Date(item.purchasedAt))}{' '}
                  {item.type === 'CHARACTER' || item.type === 'PET' ? '획득' : '구매'}
                </span>
              </div>
              {islandTheme && item.type === 'THEME' && (
                <div className={styles.actions}>
                  {isApplied ? (
                    <>
                      <strong className={styles.appliedBadge}>적용 중</strong>
                      <button
                        type="button"
                        disabled={busy}
                        aria-label={`${item.name} 테마를 빼고 기본 테마로 되돌리기`}
                        onClick={() => request({ itemId: null, name: item.name })}
                      >
                        {pendingItemId === null ? (
                          <HaruLoader size="inline" label="기본 테마로 되돌리는 중" />
                        ) : (
                          '기본 테마로'
                        )}
                      </button>
                    </>
                  ) : (
                    <button
                      type="button"
                      disabled={busy}
                      aria-label={`${item.name} 테마를 내 섬에 적용`}
                      onClick={() => request({ itemId: item.itemId, name: item.name })}
                    >
                      {pendingItemId === item.itemId ? (
                        <HaruLoader size="inline" label="테마 적용 중" />
                      ) : (
                        '내 섬에 적용'
                      )}
                    </button>
                  )}
                </div>
              )}
            </li>
          )
        })}
      </ul>
    </div>
  )
}
