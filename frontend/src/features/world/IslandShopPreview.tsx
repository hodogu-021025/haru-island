import { useEffect, useRef, useState } from 'react'
import { ShopPreview } from '@/features/shop'
import { IslandMenuItem } from './IslandMenu'
import { ShopIcon } from './railIcons'
import styles from './WorldPage.module.css'

export function IslandShopPreview({ scenario }: { scenario: string | null }) {
  const [open, setOpen] = useState(false)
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
      <ShopPreview scenario={scenario} dialog={{ open, onClose: () => setOpen(false) }} />
    </>
  )
}
