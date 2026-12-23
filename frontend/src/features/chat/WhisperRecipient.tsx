import type { KeyboardEvent, Ref } from 'react'
import { findRecipient, type PresentPerson } from './whisper'
import styles from './ChatPanel.module.css'

/**
 * 귓속말을 받을 사람을 적는 줄. 입력칸 아래에 지금 이 섬에 있는 사람을 버튼으로 보여 줘, 다 적지 않고 눌러 고를 수 있다.
 * 적은 닉네임이 맞으면 버튼은 사라진다.
 *
 * - Enter: 맞는 사람이 한 명이면 그 사람으로 하고 메시지 칸으로 넘어간다 (onDone). Esc는 초점만 뺀다 (메시지 칸과 같음).
 *
 * @param people 지금 이 섬에 접속해 있는 다른 사람들
 * @param name 적은 닉네임
 * @param onDone 받는 사람이 정해져 메시지를 쓸 차례다
 */
export function WhisperRecipient({
  people,
  name,
  inputRef,
  onChange,
  onDone,
}: {
  people: PresentPerson[]
  name: string
  inputRef: Ref<HTMLInputElement>
  onChange: (name: string) => void
  onDone: () => void
}) {
  const recipient = findRecipient(people, name)
  const wanted = name.trim().normalize('NFC').toLowerCase()
  const candidates =
    recipient === null
      ? people.filter((person) => person.nickname.toLowerCase().includes(wanted))
      : []

  const pick = (person: PresentPerson) => {
    onChange(person.nickname)
    onDone()
  }

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Escape') {
      event.currentTarget.blur()
      return
    }
    // 한글을 조합하는 중의 Enter는 글자를 확정하는 것이다.
    if (event.key !== 'Enter' || event.nativeEvent.isComposing) return
    // 막지 않으면 쓰던 메시지가 보내진다.
    event.preventDefault()
    const [only, another] = recipient === null ? candidates : [recipient]
    if (only !== undefined && another === undefined) pick(only)
  }

  return (
    <div className={styles.recipient}>
      <input
        ref={inputRef}
        className={styles.recipientInput}
        value={name}
        onChange={(event) => onChange(event.target.value)}
        onKeyDown={onKeyDown}
        placeholder="받는 사람 닉네임"
        aria-label="귓속말 받는 사람 닉네임"
        autoComplete="off"
      />
      {recipient === null && (
        <div className={styles.candidates}>
          {candidates.map((person) => (
            <button
              key={person.userId}
              type="button"
              className={styles.candidate}
              onClick={() => pick(person)}
              aria-label={`${person.nickname}님에게 귓속말`}
            >
              {person.nickname}
            </button>
          ))}
          {candidates.length === 0 && (
            <span className={styles.candidateNone} role="status">
              {people.length === 0 ? '지금 이 섬에 혼자 있어요' : '지금 이 섬에 없어요'}
            </span>
          )}
        </div>
      )}
    </div>
  )
}
