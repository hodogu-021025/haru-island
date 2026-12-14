import { useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemberNoticePanel } from './MemberNoticeModal'
import type { Notice } from './noticeApi'

type Mode = 'sample' | 'empty' | 'errors'

const sample: Notice[] = [
  {
    id: 2,
    title: '하루섬 이용 안내',
    content: '섬마다 함께 지킬 약속이 있어요.\n서로 존중하며 즐거운 하루를 보내 주세요.',
    pinned: true,
    createdAt: '2026-12-09T00:00:00Z',
    updatedAt: '2026-12-09T00:00:00Z',
  },
  {
    id: 4,
    title: '12월 서비스 점검 안내',
    content: '12월 18일 오전 8시부터 9시까지 점검합니다.\n점검 중에는 섬에 접속할 수 없어요.',
    pinned: false,
    createdAt: '2026-12-14T00:00:00Z',
    updatedAt: '2026-12-14T00:00:00Z',
  },
  {
    id: 3,
    title: '섬 초대가 더 쉬워졌어요',
    content: '섬 관리에서 초대 링크를 만들 수 있어요.',
    pinned: false,
    createdAt: '2026-12-12T00:00:00Z',
    updatedAt: '2026-12-12T00:00:00Z',
  },
  {
    id: 1,
    title: '하루섬에 오신 것을 환영해요',
    content: '친구를 초대하고 함께 일정을 만들어 보세요.',
    pinned: false,
    createdAt: '2026-12-08T00:00:00Z',
    updatedAt: '2026-12-08T00:00:00Z',
  },
]

function previewApi(mode: Mode) {
  const notices = mode === 'empty' ? [] : sample
  let firstList = mode === 'errors'
  let firstNextPage = mode === 'errors'
  let firstDetail = mode === 'errors'
  return {
    async list(before?: number) {
      if (before === undefined && firstList) {
        firstList = false
        throw new Error('목록 연결 실패')
      }
      if (before !== undefined && firstNextPage) {
        firstNextPage = false
        throw new Error('다음 페이지 연결 실패')
      }
      const rows = notices.filter((row) =>
        before === undefined ? !row.pinned : row.id < before && (!row.pinned || mode === 'errors'),
      )
      return {
        pinned: before === undefined ? notices.filter((row) => row.pinned) : [],
        items: rows.slice(0, 2),
        hasMore: rows.length > 2,
      }
    },
    async detail(id: number) {
      if (mode === 'errors' && id === 3) {
        throw Object.assign(new Error('삭제된 공지'), {
          isAxiosError: true,
          response: { status: 404 },
        })
      }
      if (firstDetail) {
        firstDetail = false
        throw new Error('상세 연결 실패')
      }
      const notice = notices.find((row) => row.id === id)
      if (!notice) throw new Error('미리보기 공지 없음')
      return notice
    },
  }
}

export function MemberNoticePreview({ mode }: { mode: Mode }) {
  const [open, setOpen] = useState(true)
  const [client] = useState(
    () => new QueryClient({ defaultOptions: { queries: { retry: false } } }),
  )
  const [api] = useState(() => previewApi(mode))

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
