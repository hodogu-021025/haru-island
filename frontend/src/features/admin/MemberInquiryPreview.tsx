import { useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemberInquiryPanel } from './MemberInquiryModal'
import { previewInquiryApi } from './memberSupportPreviewApi'

/** 개발 서버에서만 열리는 미리보기. 등록은 이 창을 새로고침할 때까지 샘플에만 남는다. */
export function MemberInquiryPreview({ empty }: { empty: boolean }) {
  const [open, setOpen] = useState(true)
  const [client] = useState(
    () => new QueryClient({ defaultOptions: { queries: { retry: false } } }),
  )
  const [api] = useState(() => previewInquiryApi(empty))
  return (
    <QueryClientProvider client={client}>
      <main>
        <h1>회원용 문의 미리보기</h1>
        <p>샘플 데이터로 확인합니다. 실제 문의는 등록되지 않습니다.</p>
        <button type="button" onClick={() => setOpen(true)}>
          내 문의 열기
        </button>
      </main>
      {open && <MemberInquiryPanel api={api} onClose={() => setOpen(false)} />}
    </QueryClientProvider>
  )
}
