import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { meKeys } from '@/features/auth'
import { apiClient } from '@/shared/api'
import { InviteLinkView } from './InviteLinkPage'
import { IslandModal } from './IslandModal'
import { PREVIEW_LINK_TOKEN, startPreview } from './preview'
import { islandKeys } from './queries'

/**
 * 개발용 화면 (http://localhost:5173/dev/island). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 프론트 로그인(토큰 보관·자동 첨부)이 생기기 전까지는, 로그인 API(POST /api/auth/login)로 받은 accessToken을
 * 직접 넣는다. 토큰은 이 화면이 열려 있는 동안만 apiClient에 붙이고, 화면을 떠나면 뗀다.
 * 초대·수락은 다른 계정의 토큰으로 바꿔 넣어 확인한다.
 *
 * 디자인만 볼 때는 [예시로 보기]를 켠다. 로그인 없이 가짜 데이터로 섬 관리 창과 초대 링크 화면을 그린다.
 */
export function DevPage() {
  const queryClient = useQueryClient()
  const [token, setToken] = useState('')
  const [preview, setPreview] = useState(false)
  const [open, setOpen] = useState(false)
  const [linkToken, setLinkToken] = useState('')
  const ready = preview || token.trim() !== ''
  // 예시 데이터는 화면이 그려지기 전에 넣어야 첫 요청이 나가지 않는다. 그래서 효과가 아니라 체크할 때 넣는다.
  const stopPreview = useRef<(() => void) | null>(null)
  const togglePreview = (on: boolean) => {
    stopPreview.current?.()
    stopPreview.current = on ? startPreview(queryClient) : null
    setPreview(on)
  }
  useEffect(() => () => stopPreview.current?.(), [])

  useEffect(() => {
    if (preview) return
    const value = token.trim()
    if (value) apiClient.defaults.headers.common.Authorization = `Bearer ${value}`
    // 다른 사람으로 바꿔 넣었을 때 이전 사람의 내 정보·섬·초대가 남지 않게 한다.
    queryClient.removeQueries({ queryKey: meKeys.me })
    queryClient.removeQueries({ queryKey: islandKeys.all })
    return () => {
      delete apiClient.defaults.headers.common.Authorization
    }
  }, [token, preview, queryClient])

  const shownLinkToken = preview ? PREVIEW_LINK_TOKEN : linkToken

  return (
    <main style={{ padding: 24, maxWidth: 640 }}>
      <h1>섬과 멤버 개발 화면</h1>
      <p>
        <button
          type="button"
          onClick={() => {
            if (!preview) togglePreview(true)
            setOpen(true)
          }}
          style={{ padding: '10px 16px', fontSize: '1rem', fontWeight: 600 }}
        >
          로그인 없이 예시로 섬 관리 열기
        </button>
      </p>
      <p>
        <label>
          <input
            type="checkbox"
            checked={preview}
            onChange={(event) => togglePreview(event.target.checked)}
          />{' '}
          예시로 보기 (로그인 없이 가짜 데이터로 디자인만 확인)
        </label>
      </p>
      {!preview && (
        <>
          <p>
            로그인 API(<code>POST /api/auth/login</code>)로 받은 accessToken을 넣고 섬 관리 창을
            엽니다.
          </p>
          <p>
            <label>
              accessToken{' '}
              <input
                value={token}
                onChange={(event) => setToken(event.target.value)}
                style={{ width: '100%' }}
              />
            </label>
          </p>
        </>
      )}
      <button type="button" disabled={!ready} onClick={() => setOpen(true)}>
        섬 관리 열기
      </button>
      <IslandModal open={open && ready} onClose={() => setOpen(false)} />

      <h2>초대 링크 화면</h2>
      {!preview && (
        <>
          <p>
            섬 관리 창에서 만든 링크의 토큰(<code>/invite/</code> 뒤)을 넣으면 링크를 연 화면을 보여
            줍니다.
          </p>
          <input
            value={linkToken}
            onChange={(event) => setLinkToken(event.target.value.trim())}
            aria-label="초대 링크 토큰"
            style={{ width: '100%' }}
          />
        </>
      )}
      {ready && shownLinkToken && (
        <InviteLinkView key={`${String(preview)}-${shownLinkToken}`} token={shownLinkToken} />
      )}
    </main>
  )
}
