import { useState, type FormEvent } from 'react'
import { getApiError } from '@/shared/api'
import { BANNED_WORD_MAX_LENGTH } from './adminApi'
import { useBannedWords, useCreateBannedWord, useDeleteBannedWord } from './adminQueries'
import { BlindMessageButton } from './BlindMessageButton'
import styles from './AdminScreens.module.css'

const ADD_FAILED = '등록하지 못했습니다. 잠시 뒤에 다시 해 주세요'
const DELETE_FAILED = '삭제하지 못했습니다. 잠시 뒤에 다시 해 주세요'

/** 서버가 준 안내를 그대로 보여 준다 (이미 등록된 금칙어입니다 등). 응답이 없으면 기본 안내. */
function failMessage(error: unknown, fallback: string): string {
  const apiError = getApiError(error)
  return apiError?.fieldErrors?.[0]?.message ?? apiError?.message ?? fallback
}

/**
 * 관리자 채팅 관리 화면 (specs/admin.md "채팅 관리"). 관리자 화면의 [채팅 관리] 메뉴에 붙인다: <AdminChatManagement />
 *
 * - 금칙어: 목록, 등록, 삭제. 등록·삭제는 서버가 조치 이력에 남긴다.
 * - 메시지 가리기: 메시지 번호를 적어 가린다. 관리자는 남의 섬 대화를 볼 수 없어서(specs/admin.md),
 *   번호를 알 수 있는 곳은 [신고] 메뉴의 메시지 신고뿐이다. 그 화면에서 바로 가릴 수도 있다.
 */
export function AdminChatManagement() {
  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>채팅 관리</h2>
      <BannedWords />
      <BlindByNumber />
    </section>
  )
}

function BannedWords() {
  const words = useBannedWords()
  const create = useCreateBannedWord()
  const remove = useDeleteBannedWord()
  const [draft, setDraft] = useState('')

  const add = (event: FormEvent) => {
    event.preventDefault()
    const word = draft.trim()
    if (word === '' || create.isPending) return
    remove.reset()
    create.mutate(word, { onSuccess: () => setDraft('') })
  }

  const deleteWord = (id: number) => {
    create.reset()
    remove.mutate(id)
  }

  const error = create.isError
    ? failMessage(create.error, ADD_FAILED)
    : remove.isError
      ? failMessage(remove.error, DELETE_FAILED)
      : null

  return (
    <div className={styles.card}>
      <h3 className={styles.cardTitle}>금칙어</h3>
      <p className={styles.hint}>
        채팅에 이 말이 들어 있으면 ***로 바뀌어 보입니다. 대소문자를 가리지 않고, 낱말 안에 끼어
        있어도 찾습니다. 닉네임에도 쓸 수 없습니다.
      </p>
      <form className={styles.inlineForm} onSubmit={add}>
        <input
          className={styles.textInput}
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
          maxLength={BANNED_WORD_MAX_LENGTH}
          placeholder="금칙어"
          aria-label="등록할 금칙어"
          autoComplete="off"
        />
        <button
          type="submit"
          className={styles.button}
          disabled={draft.trim() === '' || create.isPending}
        >
          등록
        </button>
      </form>
      {error !== null && (
        <p className={styles.errorText} role="alert">
          {error}
        </p>
      )}
      {words.isPending && <p className={styles.info}>불러오는 중…</p>}
      {words.isError && <p className={styles.errorText}>금칙어 목록을 불러오지 못했습니다</p>}
      {words.data?.length === 0 && <p className={styles.info}>등록된 금칙어가 없습니다</p>}
      <ul className={styles.wordList}>
        {words.data?.map((item) => (
          <li key={item.id} className={styles.word}>
            <span>{item.word}</span>
            {item.createdBy === null && <span className={styles.badge}>기본</span>}
            <button
              type="button"
              className={styles.linkButton}
              onClick={() => deleteWord(item.id)}
              disabled={remove.isPending}
              aria-label={`${item.word} 삭제`}
            >
              삭제
            </button>
          </li>
        ))}
      </ul>
    </div>
  )
}

function BlindByNumber() {
  const [value, setValue] = useState('')
  const id = Number(value)
  const valid = value.trim() !== '' && Number.isInteger(id) && id >= 1

  return (
    <div className={styles.card}>
      <h3 className={styles.cardTitle}>메시지 가리기</h3>
      <p className={styles.hint}>
        가릴 전체 채팅 메시지의 번호를 적습니다. 번호는 [신고] 메뉴의 메시지 신고에 적혀 있고,
        거기서 바로 가릴 수도 있습니다. 근접 말풍선과 귓속말은 저장하지 않아 가릴 것이 없습니다.
      </p>
      <label className={styles.field}>
        <span className={styles.label}>메시지 번호</span>
        <input
          className={styles.daysInput}
          type="number"
          min={1}
          value={value}
          onChange={(event) => setValue(event.target.value)}
        />
      </label>
      {/* 번호가 바뀌면 버튼을 새로 그린다 (key). 앞 번호의 "가렸습니다"가 남지 않게. */}
      {valid && <BlindMessageButton key={id} messageId={id} label={`${id}번 메시지 가리기`} />}
    </div>
  )
}
