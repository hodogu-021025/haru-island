import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { MemberSupportPreview } from '@/features/admin'
import { meKeys, useMe } from '@/features/auth'
import { apiClient } from '@/shared/api'
import { AvatarPicker } from './AvatarPicker'
import { useLookStore, type LookChange } from './avatar/lookStore'
import { useServerLook } from './avatar/useServerLook'
import styles from './DevPage.module.css'
import { IslandScene } from './IslandScene'
import { IslandShopPreview } from './IslandShopPreview'
import { IslandSign } from './sign/IslandSign'
import type { SignDesign } from './sign/signArt'
import { ISLAND_THEMES, type IslandThemeName } from './theme/islandThemes'
import worldStyles from './WorldPage.module.css'

/** 미리 볼 테마. null은 기본 테마(서버의 테마가 null). */
const THEME_CHOICES: { name: IslandThemeName | null; label: string }[] = [
  { name: null, label: '기본' },
  ...(Object.keys(ISLAND_THEMES) as IslandThemeName[]).map((name) => ({ name, label: name })),
]

/** 고르는 중인 섬 이름 명패 시안. 하나로 정하면 나머지와 함께 지운다. */
const SIGN_CHOICES: { design: SignDesign; label: string }[] = [
  { design: 'log', label: '1 통나무 테두리' },
  { design: 'plank', label: '2 널빤지' },
  { design: 'flower', label: '3 꽃 덩굴' },
  { design: 'lowpoly', label: '4 각진 나무' },
]

/**
 * 개발용 화면 (http://localhost:5173/dev/world). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 왼쪽 위에 Access Token을 넣으면 캐릭터·펫을 서버(내 정보)에서 읽고 고를 때마다 저장하며, 머리 위에 내 닉네임을 띄운다.
 * 비워 두면 이 브라우저에만 기억하고 이름표는 없다.
 *
 * 명패 시안은 오른쪽 아래에서 번갈아 보고, 주소의 `?sign=이름`으로 섬 이름의 길이를 바꿔 본다.
 * 오른쪽 아래에서 섬 테마(하늘·바다·조명 색 묶음)를 골라 미리 본다. 색을 고를 때와 상점 미리보기 그림을 만들 때 쓴다.
 */
export function DevPage() {
  const [params] = useSearchParams()
  const supportPreview = params.get('preview')
  // 로그인 기능이 apiClient에 토큰을 붙이기 전까지 쓰는 임시 칸. 저장하지 않는다.
  const [token, setToken] = useState('')
  const [theme, setTheme] = useState<IslandThemeName | null>(null)
  const [sign, setSign] = useState<SignDesign>('log')
  const [picking, setPicking] = useState(false)
  const closePicker = useCallback(() => setPicking(false), [])
  const trimmed = token.trim()
  // 한 글자씩 치는 동안 덜 친 토큰으로 내 정보를 부르지 않게, JWT 모양(점 두 개)이 됐을 때만 서버를 쓴다.
  const loggedIn = trimmed.split('.').length === 3
  const queryClient = useQueryClient()

  // 이 화면에 있는 동안만 요청에 토큰을 붙이고, 떠나면 뗀다. 토큰이 바뀌면 다른 회원일 수 있으니 받아 둔 내 정보를 버린다.
  useEffect(() => {
    if (!loggedIn) return
    const id = apiClient.interceptors.request.use((config) => {
      config.headers.Authorization = `Bearer ${trimmed}`
      return config
    })
    void queryClient.resetQueries({ queryKey: meKeys.me })
    return () => apiClient.interceptors.request.eject(id)
  }, [trimmed, loggedIn, queryClient])

  const serverLook = useServerLook(loggedIn)
  // useServerLook과 같은 내 정보 캐시를 읽는다 (요청은 한 번).
  const me = useMe(loggedIn)
  const nickname = (loggedIn && me.data?.nickname) || null
  const localCharacter = useLookStore((state) => state.character)
  const localPet = useLookStore((state) => state.pet)
  const changeLocal = useLookStore((state) => state.change)
  // 로그인했으면 서버 값(받기 전에는 이 브라우저의 값), 아니면 이 브라우저의 값으로 그린다.
  const look = (loggedIn && serverLook.look) || { character: localCharacter, pet: localPet }
  const changeLook = (change: LookChange) =>
    loggedIn ? serverLook.change(change, changeLocal) : changeLocal(change)

  const lookError = serverLook.loadError ?? serverLook.saveError
  const status = lookError
    ? { text: lookError, error: true }
    : serverLook.loading
      ? { text: '서버에서 불러오는 중', error: false }
      : serverLook.saving
        ? { text: '저장하는 중', error: false }
        : loggedIn
          ? { text: '서버에 저장됨', error: false }
          : null

  if (supportPreview === 'member-shop') {
    return (
      <main className={styles.page}>
        <IslandScene look={look} nickname={nickname} theme={theme} />
        <IslandShopPreview scenario={params.get('shopScenario')} />
      </main>
    )
  }

  if (supportPreview === 'member-support' || supportPreview === 'member-support-errors') {
    return (
      <main className={styles.page}>
        <IslandScene look={look} nickname={nickname} theme={theme} />
        <MemberSupportPreview
          key={supportPreview}
          cornerClassName={worldStyles.rail}
          toolbarClassName={worldStyles.railItem}
          simulateDeletedNotice={supportPreview === 'member-support-errors'}
        />
      </main>
    )
  }

  return (
    <main className={styles.page}>
      <IslandScene look={look} nickname={nickname} theme={theme} />
      <IslandSign name={params.get('sign') ?? '홍길동의 섬'} design={sign} />
      <label className={styles.token}>
        Access Token (넣으면 캐릭터·펫을 서버에 저장)
        <input
          value={token}
          onChange={(event) => setToken(event.target.value)}
          placeholder="비우면 이 브라우저에만 기억"
          autoComplete="off"
          spellCheck={false}
        />
      </label>
      <button type="button" className={styles.look} onClick={() => setPicking(true)}>
        캐릭터·펫 고르기
      </button>
      {picking && (
        <AvatarPicker look={look} onChange={changeLook} onClose={closePicker} status={status} />
      )}
      <p className={styles.hint}>WASD 또는 방향키로 이동</p>
      <div className={styles.signs} role="group" aria-label="섬 이름 명패 시안">
        {SIGN_CHOICES.map((choice) => (
          <button
            key={choice.design}
            type="button"
            aria-pressed={sign === choice.design}
            onClick={() => setSign(choice.design)}
          >
            {choice.label}
          </button>
        ))}
      </div>
      <div className={styles.themes} role="group" aria-label="섬 테마 미리 보기">
        {THEME_CHOICES.map((choice) => (
          <button
            key={choice.label}
            type="button"
            aria-pressed={theme === choice.name}
            onClick={() => setTheme(choice.name)}
          >
            {choice.label}
          </button>
        ))}
      </div>
    </main>
  )
}
