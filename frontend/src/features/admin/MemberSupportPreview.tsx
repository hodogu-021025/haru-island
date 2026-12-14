import { useEffect, useRef, useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemberInquiryPanel } from './MemberInquiryModal'
import { MemberNoticePanel } from './MemberNoticeModal'
import { MemberSupportMenu } from './MemberSupportMenu'
import { previewInquiryApi, previewNoticeApi } from './memberSupportPreviewApi'

/** 개발용 섬에서 회원 메뉴를 샘플 데이터로 확인한다. */
export function MemberSupportPreview({
  cornerClassName,
  toolbarClassName,
  buttonClassName,
  simulateDeletedNotice,
}: {
  cornerClassName?: string
  toolbarClassName?: string
  buttonClassName?: string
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
          <MemberSupportMenu
            buttonClassName={buttonClassName}
            onOpen={(kind, button) => {
              opener.current = button
              setOpen(kind)
            }}
          />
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
