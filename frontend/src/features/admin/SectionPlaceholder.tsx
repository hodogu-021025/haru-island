import styles from './AdminPage.module.css'

type Props = {
  title: string
  /** 담당 GitHub 아이디. 화면에는 보여 주지 않는다 (관리자 화면에 개발자 아이디가 드러나지 않게). */
  owner: string
  description: string
}

/** 아직 만들지 않은 관리자 화면 자리. 담당이 화면을 만들면 sections.tsx에서 이 자리를 바꾼다. */
export function SectionPlaceholder({ title, description }: Props) {
  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>{title}</h2>
      <div className={styles.placeholder}>
        <p className={styles.placeholderText}>{description}</p>
        <p className={styles.placeholderMeta}>준비 중이에요</p>
      </div>
    </section>
  )
}
