import { useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemberNoticePanel } from './MemberNoticeModal'
import { previewNoticeApi, type NoticePreviewMode } from './memberSupportPreviewApi'

export function MemberNoticePreview({ mode }: { mode: NoticePreviewMode }) {
  const [open, setOpen] = useState(true)
  const [client] = useState(
    () => new QueryClient({ defaultOptions: { queries: { retry: false } } }),
  )
  const [api] = useState(() => previewNoticeApi(mode))

  return (
    <QueryClientProvider client={client}>
      <main>
        <h1>회원용 공지 미리보기</h1>
        <p>샘플 공지로 확인합니다.</p>
        <button type="button" onClick={() => setOpen(true)}>
          공지사항 열기
        </button>
      </main>
      {open && (
        <MemberNoticePanel
          storageKey={`member-notices:preview:${mode}:seen`}
          api={api}
          onClose={() => setOpen(false)}
        />
      )}
    </QueryClientProvider>
  )
}
