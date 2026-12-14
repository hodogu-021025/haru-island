import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { apiClient } from '@/shared/api'
import { AdminPage } from './AdminPage'
import { MemberInquiryPreview } from './MemberInquiryPreview'
import { MemberNoticePreview } from './MemberNoticePreview'
import { PaymentPreview } from './PaymentPreview'

/**
 * 개발용 화면 (http://localhost:5173/dev/admin). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 프론트 로그인(토큰 붙이기)이 아직 없어서 권한 확인을 건너뛴다. 실제 /admin은 AdminPage를 그대로 붙인다.
 * 목록 화면은 실제 관리자 API를 부르므로, 위 칸에 관리자 계정의 Access Token을 넣어야 한다.
 */
export function DevPage() {
  const [params] = useSearchParams()
  const preview = params.get('preview')
  if (params.get('menu') === 'member-inquiries') {
    return <MemberInquiryPreview key={preview} empty={preview === 'empty'} />
  }
  if (params.get('menu') === 'member-notices') {
    const mode = preview === 'empty' || preview === 'errors' ? preview : 'sample'
    return <MemberNoticePreview key={mode} mode={mode} />
  }
  if (params.get('menu') === 'payments' && preview !== 'live') {
    const mode = preview === 'empty' || preview === 'error' ? preview : 'sample'
    return <PaymentPreview key={mode} mode={mode} />
  }
  return <LiveDevPage />
}

function LiveDevPage() {
  // 로그인 기능이 apiClient에 토큰을 붙이기 전까지 쓰는 임시 칸. 저장하지 않는다.
  const [token, setToken] = useState('')

  // 이 화면에 있는 동안만 요청에 토큰을 붙이고, 떠나면 뗀다.
  useEffect(() => {
    const trimmed = token.trim()
    if (!trimmed) return
    const id = apiClient.interceptors.request.use((config) => {
      config.headers.Authorization = `Bearer ${trimmed}`
      return config
    })
    return () => apiClient.interceptors.request.eject(id)
  }, [token])

  return (
    <>
      <label
        style={{
          display: 'flex',
          gap: 8,
          alignItems: 'center',
          padding: '8px 16px',
          background: '#fff8e1',
          fontSize: 13,
        }}
      >
        개발용 Access Token (관리자 계정, 저장 안 함)
        <input
          type="password"
          value={token}
          onChange={(event) => setToken(event.target.value)}
          autoComplete="off"
          style={{ width: 280 }}
        />
      </label>
      <AdminPage skipAuthCheck />
    </>
  )
}
