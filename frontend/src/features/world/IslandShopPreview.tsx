import { useEffect, useRef, useState } from 'react'
import { ShopPreview } from '@/features/shop'
import { IslandShopButton } from './IslandShopButton'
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
        <IslandShopButton
          onOpen={(button) => {
            opener.current = button
            setOpen(true)
          }}
        />
      </div>
      <ShopPreview scenario={scenario} dialog={{ open, onClose: () => setOpen(false) }} />
    </>
  )
}
