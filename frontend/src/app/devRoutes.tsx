import type { ReactElement } from 'react'
import { DevPage as AuthDevPage } from '@/features/auth'
import { DevPage as IslandDevPage } from '@/features/island'
import { DevPage as WorldDevPage } from '@/features/world'
import { DevPage as CalendarDevPage } from '@/features/calendar'
import { DevPage as ChatDevPage } from '@/features/chat'
import { DevPage as MediaDevPage } from '@/features/media'
import { DevPage as AiDevPage } from '@/features/ai'
import { DevPage as ShopDevPage } from '@/features/shop'
import { DevPage as RecordDevPage } from '@/features/record'
import { DevPage as AdminDevPage } from '@/features/admin'

/**
 * 기능별 개발용 화면 (/dev/기능이름). 각 담당은 자기 기능 폴더의 DevPage.tsx만 고치고, 이 파일과 라우터는 건드리지 않는다.
 * 개발 서버(import.meta.env.DEV)에서만 라우터에 붙는다.
 */
export const devPages: { path: string; label: string; element: ReactElement }[] = [
  { path: 'auth', label: '로그인', element: <AuthDevPage /> },
  { path: 'island', label: '섬과 멤버', element: <IslandDevPage /> },
  { path: 'world', label: '3D 섬', element: <WorldDevPage /> },
  { path: 'calendar', label: '캘린더', element: <CalendarDevPage /> },
  { path: 'chat', label: '채팅', element: <ChatDevPage /> },
  { path: 'media', label: '음성·화상', element: <MediaDevPage /> },
  { path: 'ai', label: 'AI 섬지기', element: <AiDevPage /> },
  { path: 'shop', label: '상점', element: <ShopDevPage /> },
  { path: 'record', label: '하루 기록', element: <RecordDevPage /> },
  { path: 'admin', label: '관리자', element: <AdminDevPage /> },
]
