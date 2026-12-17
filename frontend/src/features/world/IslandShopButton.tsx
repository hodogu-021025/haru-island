import { RailItem } from './RailItem'
import { ShopIcon } from './railIcons'
import styles from './WorldPage.module.css'

export function IslandShopButton({
  disabled,
  onOpen,
}: {
  disabled?: boolean
  onOpen: (opener: HTMLButtonElement) => void
}) {
  return (
    <RailItem label="상점">
      <button
        type="button"
        className={styles.railButton}
        aria-label="상점"
        aria-haspopup="dialog"
        disabled={disabled}
        onClick={(event) => onOpen(event.currentTarget)}
      >
        <ShopIcon />
      </button>
    </RailItem>
  )
}
