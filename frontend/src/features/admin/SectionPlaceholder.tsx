import styles from './AdminPage.module.css'

type Props = {
  title: string
  owner: string
  description: string
}

/** 아직 만들지 않은 관리자 화면 자리. 담당이 화면을 만들면 sections.tsx에서 이 자리를 바꾼다. */
export function SectionPlaceholder({ title, owner, description }: Props) {
  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>{title}</h2>
      <div className={styles.placeholder}>
        <p className={styles.placeholderText}>{description}</p>
        <p className={styles.placeholderMeta}>준비 중 · 담당 {owner}</p>
      </div>
    </section>
  )
}
