import { useEffect, useRef, useState } from 'react'
import { ShopPreview } from '@/features/shop'
import { lookChangeFor, modelImageUrl, type AvatarLook } from './avatar/lookStore'
import { DEFAULT_CHARACTER } from './assets'
import { IslandMenuItem } from './IslandMenu'
import { ShopIcon } from './railIcons'
import styles from './WorldPage.module.css'

export function IslandShopPreview({ scenario }: { scenario: string | null }) {
  const [open, setOpen] = useState(false)
  // 미리보기의 내 모습. [바로 사용하기]는 이 값만 바꾼다.
  const [look, setLook] = useState<AvatarLook>({ character: DEFAULT_CHARACTER, pet: null })
  const opener = useRef<HTMLButtonElement | null>(null)

  useEffect(() => {
    if (!open) opener.current?.focus()
  }, [open])

  return (
    <>
      <div className={styles.rail} inert={open}>
        <IslandMenuItem
          label="상점"
          icon={<ShopIcon />}
          onClick={(event) => {
            opener.current = event.currentTarget
            setOpen(true)
          }}
        />
      </div>
      <ShopPreview
        scenario={scenario}
        dialog={{ open, onClose: () => setOpen(false) }}
        avatar={{
          imageUrl: modelImageUrl,
          current: look,
          use: async (modelName) => {
            await new Promise((resolve) => setTimeout(resolve, 300))
            setLook((current) => ({ ...current, ...lookChangeFor(modelName) }))
          },
        }}
      />
    </>
  )
}
