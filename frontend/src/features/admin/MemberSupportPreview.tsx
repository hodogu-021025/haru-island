import { useEffect, useRef, useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemberInquiryPanel } from './MemberInquiryModal'
import { MemberNoticePanel } from './MemberNoticeModal'
import { previewInquiryApi, previewNoticeApi } from './memberSupportPreviewApi'

/** 개발용 섬에서 회원 메뉴를 샘플 데이터로 확인한다. */
export function MemberSupportPreview({
  cornerClassName,
  toolbarClassName,
  simulateDeletedNotice,
}: {
  cornerClassName?: string
  toolbarClassName?: string
  simulateDeletedNotice: boolean
}) {
  const [client] = useState(
    () => new QueryClient({ defaultOptions: { queries: { retry: false } } }),
  )
  const [notices] = useState(() => previewNoticeApi(simulateDeletedNotice ? 'deleted' : 'sample'))
  const [inquiries] = useState(() => previewInquiryApi(false))
  const [open, setOpen] = useState<'notices' | 'inquiries'>()
  const opener = useRef<HTMLButtonElement | null>(null)
  useEffect(() => {
    if (open) return
    opener.current?.focus()
    opener.current = null
  }, [open])
  return (
    <QueryClientProvider client={client}>
      <div className={cornerClassName}>
        <div className={toolbarClassName} inert={open !== undefined}>
          <button
            type="button"
            onClick={(event) => {
              opener.current = event.currentTarget
              setOpen('notices')
            }}
          >
            공지사항
          </button>
          <button
            type="button"
            onClick={(event) => {
              opener.current = event.currentTarget
              setOpen('inquiries')
            }}
          >
            내 문의
          </button>
        </div>
      </div>
      {open === 'notices' && (
        <MemberNoticePanel
          storageKey="member-notices:world-preview:seen"
          onClose={() => setOpen(undefined)}
          api={notices}
        />
      )}
      {open === 'inquiries' && (
        <MemberInquiryPanel onClose={() => setOpen(undefined)} api={inquiries} />
      )}
    </QueryClientProvider>
  )
}
