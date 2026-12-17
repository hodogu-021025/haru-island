import { useState } from 'react'
import { getApiError } from '@/shared/api'
import { useBlindChatMessage } from './adminQueries'
import styles from './AdminScreens.module.css'

const FAILED = '가리지 못했습니다. 잠시 뒤에 다시 해 주세요'

/**
 * 전체 채팅 메시지를 가리는 버튼 (specs/admin.md "메시지 가리기"). 신고 화면과 채팅 관리 화면이 같이 쓴다.
 *
 * - 되돌리는 기능이 서버에 없어서, 누르면 한 번 더 묻고 가린다.
 * - 가린 뒤에는 "가렸습니다"만 보여 준다. 이미 가린 메시지를 또 가려도 서버는 성공으로 답한다.
 * - 채팅을 보고 있는 사람들의 화면은 서버가 섬 채널로 알려서 바로 바뀐다. 여기서 할 일은 없다.
 *
 * @param messageId 가릴 전체 채팅 메시지의 id
 * @param label 처음 보이는 버튼 글
 */
export function BlindMessageButton({ messageId, label }: { messageId: number; label: string }) {
  const blind = useBlindChatMessage()
  const [asking, setAsking] = useState(false)

  if (blind.isSuccess) {
    return (
      <p className={styles.result} role="status">
        {messageId}번 메시지를 가렸습니다.
      </p>
    )
  }

  if (!asking) {
    return (
      <button type="button" className={styles.button} onClick={() => setAsking(true)}>
        {label}
      </button>
    )
  }

  const cancel = () => {
    blind.reset()
    setAsking(false)
  }

  return (
    <div className={styles.confirm}>
      <p className={styles.hint}>
        {messageId}번 메시지를 가릴까요? 채팅창에는 "관리자가 가린 메시지입니다"로 보이고, 되돌릴 수
        없습니다.
      </p>
      {blind.isError && (
        <p className={styles.errorText} role="alert">
          {getApiError(blind.error)?.message ?? FAILED}
        </p>
      )}
      <div className={styles.confirmActions}>
        <button type="button" className={styles.button} onClick={cancel}>
          취소
        </button>
        <button
          type="button"
          className={styles.dangerButton}
          onClick={() => blind.mutate(messageId)}
          disabled={blind.isPending}
        >
          {blind.isPending ? '가리는 중…' : '가리기'}
        </button>
      </div>
    </div>
  )
}
