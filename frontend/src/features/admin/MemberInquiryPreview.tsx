import { useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemberInquiryPanel } from './MemberInquiryModal'
import type { MemberInquiry, MemberInquiryApi } from './memberInquiryApi'

function previewApi(empty: boolean): MemberInquiryApi {
  const items: MemberInquiry[] = empty
    ? []
    : [
        {
          id: 2,
          category: 'BUG',
          title: '섬에서 지도가 열리지 않아요',
          status: 'OPEN',
          createdAt: '2026-12-10T00:00:00Z',
          answeredAt: null,
          content: '휴대폰으로 접속하면 여행 지도가 열리지 않아요.',
          answer: null,
        },
        {
          id: 1,
          category: 'SUGGESTION',
          title: '공지 글씨가 조금 더 크면 좋겠어요',
          status: 'ANSWERED',
          createdAt: '2026-12-09T00:00:00Z',
          answeredAt: '2026-12-10T00:00:00Z',
          content: '작은 화면에서 공지 글씨가 잘 보이면 좋겠어요.',
          answer: '의견을 보내 주셔서 감사해요. 좁은 화면에서도 읽기 편하도록 확인해 볼게요.',
        },
      ]
  return {
    async list(before) {
      const rows = items.filter((item) => before === undefined || item.id < before)
      return { items: rows.slice(0, 20), hasMore: rows.length > 20 }
    },
    async detail(id) {
      const item = items.find((row) => row.id === id)
      if (!item) throw new Error('미리보기 문의 없음')
      return item
    },
    async create(input) {
      const item: MemberInquiry = {
        ...input,
        id: (items[0]?.id ?? 0) + 1,
        status: 'OPEN',
        createdAt: new Date().toISOString(),
        answeredAt: null,
        answer: null,
      }
      items.unshift(item)
      return item
    },
  }
}

/** 개발 서버에서만 열리는 미리보기. 등록은 이 창을 새로고침할 때까지 샘플에만 남는다. */
export function MemberInquiryPreview({ empty }: { empty: boolean }) {
  const [open, setOpen] = useState(true)
  const [client] = useState(
    () => new QueryClient({ defaultOptions: { queries: { retry: false } } }),
  )
  const [api] = useState(() => previewApi(empty))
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
