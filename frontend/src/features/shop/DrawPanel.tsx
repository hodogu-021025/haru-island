import { useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getApiError } from '@/shared/api'
import { HaruLoader } from '@/shared/ui'
import type { DrawList, DrawResult, DrawType, ShopApi, Wallet } from './shopApi'
import { focusOnMount } from './shared'
import { drawsKey } from './useDrawnModels'
import shopStyles from './MemberShop.module.css'
import styles from './DrawPanel.module.css'

/**
 * 뽑은 캐릭터·펫을 보여 주고 바로 쓰는 데 필요한 것. 섬 화면이 넘겨 준다 (상점은 3D 모델과 아바타를 모른다).
 * 넘기지 않으면 그림 없이 이름만 보이고 [바로 사용하기]가 없다.
 */
export type AvatarControl = {
  /** 모델 이름의 그림 주소. 이 화면에 아직 없는 모델이면 null */
  imageUrl: (modelName: string) => string | null
  /** 지금 쓰는 캐릭터와 펫의 모델 이름 */
  current: { character: string; pet: string | null }
  /** 내 캐릭터나 펫을 바꾼다. 실패하면 서버 오류를 그대로 던진다. */
  use: (modelName: string) => Promise<void>
}

const number = new Intl.NumberFormat('ko-KR')
const percent = new Intl.NumberFormat('ko-KR', { style: 'percent', maximumFractionDigits: 1 })

const KINDS = {
  CHARACTER: {
    label: '캐릭터',
    // 받침에 따라 달라지는 조사
    object: '캐릭터를',
    free: '남자 A와 여자 A는 뽑지 않아도 쓸 수 있어요.',
  },
  PET: { label: '펫', object: '펫을', free: null },
} as const

/** 상점의 [캐릭터]·[펫] 탭: 아직 갖지 않은 것 가운데 하나를 같은 확률로 뽑는다 (specs/shop.md "캐릭터·펫 뽑기"). */
export function DrawPanel({
  type,
  userId,
  api,
  wallet,
  busy,
  avatar,
  onCharge,
}: {
  type: DrawType
  userId: number | 'preview'
  api: ShopApi
  /** 받지 못했으면 undefined. 잔액을 모르면 뽑지 않는다 */
  wallet: Wallet | undefined
  /** 상점에서 다른 요청을 처리하는 중 */
  busy: boolean
  avatar?: AvatarControl
  onCharge: () => void
}) {
  const client = useQueryClient()
  const kind = KINDS[type]
  const draws = useQuery({ queryKey: drawsKey(userId), queryFn: api.draws })
  const [confirming, setConfirming] = useState(false)
  const [result, setResult] = useState<DrawResult | null>(null)
  const submitting = useRef(false)
  const panel = useRef<HTMLElement>(null)
  const draw = useMutation({
    mutationKey: ['member-shop', userId, 'draw'],
    mutationFn: (price: number) => api.draw(type, price),
    onSuccess: (drawn) => {
      client.setQueryData<Wallet>(
        ['member-shop', userId, 'wallet'],
        (previous) => previous && { ...previous, balance: drawn.balance },
      )
      client.setQueryData<DrawList>(
        drawsKey(userId),
        (previous) =>
          previous && {
            ...previous,
            items: previous.items.map((item) =>
              item.itemId === drawn.itemId ? { ...item, owned: true } : item,
            ),
          },
      )
      setResult(drawn)
      setConfirming(false)
    },
    onSettled: async () => {
      await client.invalidateQueries({ queryKey: ['member-shop', userId] })
      submitting.current = false
    },
  })
  const use = useMutation({
    mutationFn: async (modelName: string) => {
      if (!avatar) throw new Error('바꿀 아바타가 없음')
      await avatar.use(modelName)
    },
  })

  if (draws.isPending) return <HaruLoader label="뽑기 목록을 불러오는 중" />
  if (draws.isError)
    return (
      <p role="alert">
        뽑기 목록을 불러오지 못했어요.{' '}
        <button type="button" onClick={() => void draws.refetch()}>
          다시 시도
        </button>
      </p>
    )

  const { price } = draws.data
  const items = draws.data.items.filter((item) => item.type === type)
  const remaining = items.filter((item) => !item.owned).length
  const chance = remaining > 0 ? percent.format(1 / remaining) : null
  const shortage = wallet ? Math.max(0, price - wallet.balance) : 0
  const inUse =
    result !== null &&
    (type === 'CHARACTER' ? avatar?.current.character : avatar?.current.pet) === result.assetKey
  const ask = () => {
    draw.reset()
    use.reset()
    setResult(null)
    setConfirming(true)
  }
  const submit = () => {
    if (submitting.current || !wallet || shortage > 0) return
    submitting.current = true
    // 누른 버튼이 잠기면 초점이 페이지 맨 앞으로 빠지므로, 결과가 뜰 때까지 이 칸에 둔다.
    panel.current?.focus()
    draw.mutate(price)
  }

  return (
    <section ref={panel} tabIndex={-1} className={styles.panel} aria-label={`${kind.label} 뽑기`}>
      {result ? (
        <div className={styles.result} role="status" tabIndex={-1} ref={focusOnMount}>
          <ModelImage
            className={styles.resultImage}
            src={avatar?.imageUrl(result.assetKey) ?? null}
            size={128}
          />
          <h2>{result.name}</h2>
          <p>새 {kind.object} 뽑았어요!</p>
          {use.isError && (
            <p role="alert">
              {getApiError(use.error)?.message ?? '바꾸지 못했어요. 다시 시도해 주세요.'}
            </p>
          )}
          <div className={shopStyles.actions}>
            {avatar &&
              (inUse && !use.isPending ? (
                <strong className={shopStyles.appliedBadge}>사용 중</strong>
              ) : (
                <button
                  type="button"
                  className={shopStyles.primary}
                  disabled={busy || use.isPending}
                  onClick={() => use.mutate(result.assetKey)}
                >
                  {use.isPending ? (
                    <HaruLoader size="inline" tone="onColor" label="바꾸는 중" />
                  ) : (
                    '바로 사용하기'
                  )}
                </button>
              ))}
            {remaining > 0 && (
              <button type="button" disabled={busy} onClick={ask}>
                한 번 더 뽑기
              </button>
            )}
          </div>
        </div>
      ) : (
        <div className={styles.machine}>
          <h2>{kind.label} 뽑기</h2>
          {chance === null ? (
            <p>{kind.object} 모두 모았어요!</p>
          ) : (
            <>
              <p>
                남은 {remaining}종 가운데 하나가 똑같은 확률(각 {chance})로 나와요. 이미 가진 것은
                나오지 않아요.
              </p>
              {confirming && (
                <p tabIndex={-1} ref={focusOnMount} className={styles.question}>
                  {shortage > 0
                    ? `조개가 ${number.format(shortage)}개 더 필요해요.`
                    : `조개 ${number.format(price)}개로 ${kind.object} 뽑을까요?`}
                </p>
              )}
              {draw.isError && (
                <p role="alert">
                  {getApiError(draw.error)?.message ??
                    '뽑기 결과를 확인하지 못했어요. 잔액과 아래 목록을 확인해 주세요.'}
                </p>
              )}
              <div className={shopStyles.actions}>
                {confirming ? (
                  <>
                    <button type="button" disabled={busy} onClick={() => setConfirming(false)}>
                      취소
                    </button>
                    {shortage > 0 ? (
                      <button
                        type="button"
                        className={shopStyles.primary}
                        disabled={busy}
                        onClick={onCharge}
                      >
                        충전하기
                      </button>
                    ) : (
                      <button
                        type="button"
                        className={shopStyles.primary}
                        disabled={busy || !wallet}
                        onClick={submit}
                      >
                        {draw.isPending ? (
                          <HaruLoader size="inline" tone="onColor" label="뽑는 중" />
                        ) : (
                          '뽑기'
                        )}
                      </button>
                    )}
                  </>
                ) : (
                  <button
                    type="button"
                    className={shopStyles.primary}
                    disabled={busy || !wallet}
                    onClick={ask}
                  >
                    조개 {number.format(price)}개로 뽑기
                  </button>
                )}
              </div>
            </>
          )}
        </div>
      )}

      <p className={styles.count}>
        모은 {kind.label} {items.length - remaining}/{items.length}
        {kind.free && <span>{kind.free}</span>}
      </p>
      <ul className={styles.grid}>
        {items.map((item) => (
          <li key={item.itemId} data-owned={item.owned}>
            <ModelImage
              className={styles.image}
              src={avatar?.imageUrl(item.assetKey) ?? null}
              size={56}
            />
            <strong>{item.name}</strong>
            <span>{item.owned ? '보유' : chance}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}

/** 캐릭터·펫 그림. 이름을 옆에 글자로 쓰므로 대체 글은 비운다. 그림이 없으면 물음표. */
function ModelImage({
  src,
  size,
  className,
}: {
  src: string | null
  size: number
  className: string | undefined
}) {
  return src ? (
    <img className={className} src={src} alt="" width={size} height={size} />
  ) : (
    <span className={className} data-empty aria-hidden="true">
      ?
    </span>
  )
}
