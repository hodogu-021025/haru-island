import type { MemberInquiry, MemberInquiryApi } from './memberInquiryApi'
import type { Notice } from './noticeApi'

export type NoticePreviewMode = 'sample' | 'empty' | 'errors' | 'deleted'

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

export function previewNoticeApi(mode: NoticePreviewMode) {
  const notices = mode === 'empty' ? [] : sample
  let firstList = mode === 'errors'
  let firstNextPage = mode === 'errors'
  let firstDetail = mode === 'errors'
  let deleted = false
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
      const rows = notices.filter(
        (row) =>
          !(deleted && row.id === 3) &&
          (before === undefined
            ? !row.pinned
            : row.id < before && (!row.pinned || mode === 'errors')),
      )
      return {
        pinned: before === undefined ? notices.filter((row) => row.pinned) : [],
        items: rows.slice(0, 2),
        hasMore: rows.length > 2,
      }
    },
    async detail(id: number) {
      if ((mode === 'errors' || mode === 'deleted') && id === 3) {
        deleted = true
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

export function previewInquiryApi(empty: boolean): MemberInquiryApi {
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
