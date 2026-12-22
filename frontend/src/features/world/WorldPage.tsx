import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState, type CSSProperties } from 'react'
import { Link } from 'react-router'
import { MemberInquiryModal, MemberNoticeModal } from '@/features/admin'
import { signOutNow, useMe, useRealtimeConnection } from '@/features/auth'
import { ChatPanel, useLocalChat, WarningBanner } from '@/features/chat'
import {
  InviteCountBadge,
  IslandModal,
  islandKeys,
  useApplyIslandTheme,
  useIsland,
} from '@/features/island'
import { CameraButton, MediaControls, MicButton, VideoGrid } from '@/features/media'
import { MemberShop, ShopDialog, type IslandThemeControl } from '@/features/shop'
import { useStompStatus } from '@/shared/ws'
import { HaruLoader } from '@/shared/ui'
import { AvatarPicker } from './AvatarPicker'
import { RailItem } from './RailItem'
import {
  AdminIcon,
  CalendarIcon,
  ChatIcon,
  InquiryIcon,
  IslandIcon,
  LogoutIcon,
  NoticeIcon,
} from './railIcons'
import { useServerLook } from './avatar/useServerLook'
import { useLookStore, type LookChange } from './avatar/lookStore'
import { useCurrentIsland } from './currentIsland'
import { setMovementBlocked } from './input/inputStore'
import { TouchJoystick } from './input/TouchJoystick'
import { useInteractionStore, type InteractionId } from './interaction/interactionStore'
import { endKeeperTalk, startKeeperTalk } from './keeper/keeperTalk'
import { InteractionPrompt, type InteractionAction } from './InteractionPrompt'
import { IslandAi, IslandAiButton } from './IslandAi'
import { IslandCalendar, type CalendarRequest } from './IslandCalendar'
import { IslandScene } from './IslandScene'
import { IslandShopButton } from './IslandShopButton'
import { IslandSwitchButton } from './IslandSwitchButton'
import { MeetingHud } from './MeetingHud'
import { MeetingLobby } from './MeetingLobby'
import { MeetingNotice } from './MeetingNotice'
import { MeetingTiles } from './MeetingTiles'
import { useMeetingSession } from './useMeetingSession'
import { UNKNOWN_MEMBER, useMemberNames } from './memberNames'
import { useSpawnPoint } from './spawn'
import { RealtimeNotice } from './RealtimeNotice'
import { useReconnecting, useRefetchFailed } from './reconnecting'
import { useIslandSync } from './sync/useIslandSync'
import { useIslandVoice } from './sync/useIslandVoice'
import { useNotifications } from './sync/useNotifications'
import { useRemoteStore } from './sync/remoteStore'
import styles from './WorldPage.module.css'

/** 3D 화면 위에 떠 있는 창. 한 번에 하나만 뜬다. */
type OpenWindow =
  | ({ kind: 'calendar' } & CalendarRequest)
  | { kind: 'ai' }
  | { kind: 'island' }
  | { kind: 'notices'; userId: number }
  | { kind: 'inquiries' }
  | { kind: 'shop' }

/**
 * 첫 화면(/): 3D 섬. 화면 전체를 섬이 채우고, 아래에 캐릭터·펫 고르기가 있다. 로그인해야 들어온다 (app/router.tsx).
 *
 * 캐릭터·펫은 서버에 저장한 값(GET /api/me)으로 그리고, 고르면 서버에 저장한다. 내 정보를 받는 동안이나 받지 못했을 때는
 * 이 브라우저(localStorage)에 기억한 값으로 그린다. 내 아바타 머리 위에는 내 닉네임을 띄운다(받기 전에는 띄우지 않음).
 * 화면 버튼은 오른쪽 세로 줄의 동그라미 아이콘이고(RailItem), 이름은 마우스를 올리거나 키보드 초점이 가면 버튼 왼쪽에 뜬다.
 * 들어오면 실시간 연결(STOMP)을 시작하고, 끊기면 왼쪽 위에 안내한다 (RealtimeNotice).
 * 센서 앞에서는 `[F] …` 안내를 띄운다(InteractionPrompt). 캘린더는 게시판 앞 [F]나 세로 줄의 [캘린더]로 열고(IslandCalendar),
 * AI 섬지기는 세로 줄 맨 아래 토끼 버튼이나, 섬을 돌아다니는 섬지기(토끼)에게 [F]로 말을 걸어 연다(IslandAi, keeper/). 섬 관리(멤버, 초대, 받은 초대)는 세로 줄의 [섬 관리]로 연다(섬 기능의 IslandModal). 받은 초대가 있으면 그 버튼에 개수를 띄운다(InviteCountBadge).
 * 공지사항, 내 문의(관리자 기능의 MemberNoticeModal·MemberInquiryModal), 상점은 같은 줄의 제 버튼으로 연다.
 * 섬이 둘(내 섬, 초대받은 섬)이면 세로 줄의 [섬 이동]으로 오가고, 왼쪽 위에 지금 섬 이름을 띄운다.
 * 휴대폰·태블릿은 장면을 끌어서 움직인다(TouchJoystick). 처음 한 번은 "화면을 끌어서 움직여요"를 띄운다.
 * 창은 한 번에 하나만 뜨고, 떠 있는 동안 아바타가 움직이지 않는다. 뒤의 버튼(캐릭터·펫 고르기, 오른쪽 세로 줄)은 inert로 막아
 * Tab이 창 안으로 가게 한다. 닫으면 열 때 누른 버튼으로 초점을 돌려준다.
 * 같은 섬에 들어온 다른 사람들은 실시간 동기화(world/sync)로 받아 그린다. 들어가는 섬은 초대받은 섬이 있으면 그 섬, 없으면 내 섬이고
 * (useCurrentIsland, 섬 기능 창들도 같은 섬), 그 섬에서 빠지면(나감·내보내짐) 내가 속한 섬 목록을 다시 받아 내 섬으로 옮긴다.
 * 이름표의 닉네임은 그 섬의 멤버 목록에서 찾는다.
 * 나에게 오는 알림(받은 초대, 접속만 한 섬에서 빠짐)을 받아 섬 목록과 받은 초대를 다시 불러온다 (useNotifications).
 */
export function WorldPage() {
  useRealtimeConnection()
  const server = useServerLook(true)
  // useServerLook과 같은 내 정보 캐시를 읽는다 (요청은 한 번).
  const meQuery = useMe()
  const me = meQuery.data
  const nickname = me?.nickname ?? null
  const character = useLookStore((state) => state.character)
  const pet = useLookStore((state) => state.pet)
  const changeLocal = useLookStore((state) => state.change)
  const [leaving, setLeaving] = useState(false)
  const [logoutError, setLogoutError] = useState<string | null>(null)
  const island = useCurrentIsland()
  const queryClient = useQueryClient()
  const loseIsland = useCallback(
    () => void queryClient.invalidateQueries({ queryKey: islandKeys.all }),
    [queryClient],
  )
  useIslandSync(island.islandId, loseIsland)
  // 섬 입장 스냅샷을 받은 섬의 근접 음성·화상 방에 들어가고, 0.3초마다 거리를 넘긴다 (specs/media.md). 마이크·카메라는 꺼진 채로 들어간다.
  useIslandVoice()
  // 가까운 사람의 말풍선은 채팅창을 접어 두어도 받는다.
  useLocalChat(island.islandId)
  useNotifications()
  const reconnecting = useReconnecting()
  useRefetchFailed(reconnecting)
  const memberNames = useMemberNames(island.islandId)
  // 섬 테마: 입장 스냅샷을 받은 뒤에는 실시간 값(스냅샷·THEME), 그 전에는 섬 목록의 값. 섬 번호가 다르면 앞 섬의 값이라 쓰지 않는다.
  // 연결이 끊긴 동안에도 섬 목록의 값을 쓴다: 그동안은 THEME을 받지 못해, 내가 방금 적용한 테마가 화면에 반영되지 않는다.
  const liveTheme = useRemoteStore((state) => state.theme)
  const realtimeConnected = useStompStatus((state) => state.status === 'connected')
  const theme =
    realtimeConnected && liveTheme && liveTheme.islandId === island.islandId
      ? liveTheme.name
      : (island.current?.theme ?? null)
  // 내 정보를 받는 중이면 undefined: 그동안은 처음 자리를 정하지 않고 좌표도 보내지 않는다.
  const spawn = useSpawnPoint(island.islandId, meQuery.isPending ? undefined : (me?.id ?? null))
  // 섬이 둘이면 다른 섬의 멤버 목록도 미리 받아 둔다. [섬 이동] 뒤 사람들은 실시간으로 바로 오는데 목록을 그때 받으면, 받는 동안
  // 이름표 없이 보이고 처음 자리도 늦게 정해진다. 같은 캐시라 옮긴 뒤 useMemberNames·useSpawnPoint가 바로 쓴다.
  useIsland(island.other?.islandId ?? null)
  // 상점에서 산 테마는 내 섬(내가 섬장인 섬)에만 적용한다. 초대받은 섬에 있을 때도 내 섬이 바뀐다.
  const ownIsland = [island.current, island.other].find((item) => item?.role === 'OWNER') ?? null
  const applyTheme = useApplyIslandTheme()
  const applyThemeAsync = applyTheme.mutateAsync
  const islandTheme = useMemo<IslandThemeControl | undefined>(
    () =>
      ownIsland
        ? {
            islandName: ownIsland.name,
            appliedThemeCode: ownIsland.theme,
            apply: (itemId) => applyThemeAsync({ islandId: ownIsland.islandId, itemId }),
          }
        : undefined,
    [ownIsland, applyThemeAsync],
  )
  const [openWindow, setOpenWindow] = useState<OpenWindow | null>(null)
  const openCalendar = useCallback(
    (request: CalendarRequest = {}) => setOpenWindow({ kind: 'calendar', ...request }),
    [],
  )
  // 창을 열 때 초점이 있던 곳(누른 버튼). 닫으면 거기로 돌려준다: 키보드로 쓰는 사람이 자리를 잃지 않게.
  // AI 창에서 캘린더로 넘어갈 때는 바꾸지 않아서, 캘린더를 닫으면 처음 누른 AI 버튼으로 돌아간다.
  const openerRef = useRef<HTMLElement | null>(null)
  const rememberOpener = useCallback(() => {
    const active = document.activeElement
    openerRef.current = active instanceof HTMLElement && active !== document.body ? active : null
  }, [])
  // 제목 없이 처음 화면으로 연다: [캘린더] 바로가기와 게시판 앞 [F]
  const showCalendar = useCallback(() => {
    rememberOpener()
    openCalendar()
  }, [rememberOpener, openCalendar])
  const openAi = useCallback(() => {
    rememberOpener()
    setOpenWindow({ kind: 'ai' })
  }, [rememberOpener])
  // 닫기는 그 창이 아직 떠 있을 때만 닫는다: AI 창은 캘린더로 넘기면서(onOpenCalendar) 곧바로 자기 onClose도 부른다.
  const closeCalendar = useCallback(
    () => setOpenWindow((w) => (w?.kind === 'calendar' ? null : w)),
    [],
  )
  const closeAi = useCallback(() => setOpenWindow((w) => (w?.kind === 'ai' ? null : w)), [])
  const openIsland = useCallback(() => {
    rememberOpener()
    setOpenWindow({ kind: 'island' })
  }, [rememberOpener])
  const closeIsland = useCallback(() => setOpenWindow((w) => (w?.kind === 'island' ? null : w)), [])
  const openNotices = () => {
    if (!me) return
    rememberOpener()
    setOpenWindow({ kind: 'notices', userId: me.id })
  }
  const openInquiries = () => {
    rememberOpener()
    setOpenWindow({ kind: 'inquiries' })
  }
  const closeNotices = () => setOpenWindow((w) => (w?.kind === 'notices' ? null : w))
  const closeInquiries = () => setOpenWindow((w) => (w?.kind === 'inquiries' ? null : w))
  const closeShop = () => setOpenWindow((w) => (w?.kind === 'shop' ? null : w))
  // 섬 회의: 참석 알림, 대기 화면, 회의 구도 (specs/world.md "회의 알림과 참석", "회의 구도").
  const meeting = useMeetingSession(island.islandId, me?.id ?? null)
  // 회의 대기 화면도 창처럼 뒤의 섬 화면을 가린다 (뒤의 버튼·단축키·걷기를 막는 기준이 창과 같다).
  const lobbyOpen = meeting.stage === 'gathering'
  // 회의를 연 사람의 닉네임 (참석 알림과 대기 화면에 쓴다). 멤버 목록을 받기 전이면 "섬 멤버".
  const meetingHostName =
    meeting.hostId === null ? UNKNOWN_MEMBER : (memberNames[meeting.hostId] ?? UNKNOWN_MEMBER)
  const windowOpen = openWindow !== null || lobbyOpen

  // 창이 떠 있거나 회의에 참석해 있는 동안에는 아바타가 걷지 않는다. 회의에서는 자리에 선 채로 있어야 구도가 유지된다.
  useEffect(() => {
    setMovementBlocked(windowOpen || meeting.attending)
    return () => setMovementBlocked(false)
  }, [windowOpen, meeting.attending])

  // 창이 닫히면 연 버튼으로 초점을 돌려준다. 그 버튼이 사라졌으면(게시판에서 멀어진 [F] 안내) 그냥 둔다.
  useEffect(() => {
    if (windowOpen) return
    const opener = openerRef.current
    openerRef.current = null
    if (opener?.isConnected) opener.focus()
  }, [windowOpen])

  // 섬지기에게 말을 걸면 세로 줄의 토끼 버튼과 같은 AI 창을 연다. 창이 떠 있는 동안 섬지기는 내 화면에서 멈춰 나를 바라본다.
  const talkToKeeper = useCallback(() => {
    startKeeperTalk()
    openAi()
  }, [openAi])
  // AI 창이 닫히면(캘린더로 넘길 때 포함) 대화를 끝내 섬지기가 다시 걷게 한다.
  const aiOpen = openWindow?.kind === 'ai'
  useEffect(() => {
    if (!aiOpen) endKeeperTalk()
  }, [aiOpen])
  useEffect(() => endKeeperTalk, [])

  // 센서마다 할 수 있는 것. 텐트 같은 센서를 붙이면 여기에 한 줄씩 더한다.
  const interactions = useMemo<Record<InteractionId, InteractionAction>>(
    () => ({
      calendar: {
        label: '캘린더 열기',
        available: island.islandId !== null,
        onActivate: showCalendar,
      },
      keeper: {
        label: '섬지기와 대화',
        available: island.islandId !== null,
        onActivate: talkToKeeper,
      },
      meeting: {
        label: '회의 시작',
        available: meeting.canStart,
        onActivate: meeting.start,
      },
    }),
    [island.islandId, showCalendar, talkToKeeper, meeting.canStart, meeting.start],
  )
  const nearSensor = useInteractionStore((state) => state.nearby !== null)
  const [joystickUsed, setJoystickUsed] = useState(readJoystickUsed)
  // 채팅창: 섬을 가리지 않게 접은 채로 시작한다 (마우스가 있는 넓은 화면도 같다). [섬 채팅] 버튼이나 Enter로 펼친다.
  const [chatOpen, setChatOpen] = useState(false)
  const closeChat = useCallback(() => setChatOpen(false), [])
  // Enter로 펼칠 때마다 1씩 늘린다. 채팅창은 이 값이 바뀔 때 입력칸에 초점을 준다 (버튼으로 펼칠 때는 주지 않음).
  const [chatFocusRequest, setChatFocusRequest] = useState(0)
  const hasIsland = island.islandId !== null
  // 걷는 중에 Enter를 누르면 채팅창을 펼치고 입력칸에 초점을 준다 (specs/chat.md "섬 화면에서"). 창이 떠 있으면 듣지 않는다.
  // 빈 칸의 Enter로 접을 때 그 Enter가 여기까지 올라온다. 그때는 초점이 이미 빠져 있어서, 지금 초점이 있는 곳이 아니라
  // 키를 누른 곳(event.target)을 봐야 접자마자 다시 펼쳐지지 않는다.
  useEffect(() => {
    if (windowOpen || !hasIsland) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Enter' || event.repeat || event.isComposing || event.defaultPrevented)
        return
      // Ctrl+Enter 같은 조합은 브라우저·확장 프로그램의 단축키일 수 있어 듣지 않는다 (InteractionPrompt의 F와 같음).
      if (event.ctrlKey || event.metaKey || event.altKey) return
      if (event.target instanceof Element && event.target.closest(ENTER_USED_HERE) !== null) return
      event.preventDefault()
      setChatOpen(true)
      setChatFocusRequest((request) => request + 1)
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [windowOpen, hasIsland])
  const markJoystickUsed = useCallback(() => {
    setJoystickUsed(true)
    rememberJoystickUsed()
  }, [])

  const look = server.look ?? { character, pet }
  // 내 정보를 받는 동안 고른 것. 받은 뒤 서버에 저장한다: 그냥 두면 받자마자 서버 값으로 되돌아가 고른 것이 사라진다.
  const pendingRef = useRef<LookChange | null>(null)
  // 서버 값이 있으면 서버에 저장하고, 다음에 받는 동안 보일 값도 같게 이 브라우저에 기억한다.
  const change: typeof changeLocal = (next) => {
    changeLocal(next)
    if (server.look) server.change(next)
    else if (server.loading) pendingRef.current = { ...pendingRef.current, ...next }
  }
  const serverReady = server.look !== null
  const saveServerLook = server.change
  useEffect(() => {
    if (!serverReady || !pendingRef.current) return
    saveServerLook(pendingRef.current)
    pendingRef.current = null
  }, [serverReady, saveServerLook])

  const logout = async () => {
    setLeaving(true)
    setLogoutError(null)
    try {
      // 끝나면 로그인 상태가 풀려 RequireAuth가 /login으로 보낸다.
      await signOutNow()
    } catch {
      // 서버가 쿠키를 지우지 못했을 수 있어 로그인 상태를 그대로 둔다 (signOutNow). 다시 누르게 한다.
      setLeaving(false)
      setLogoutError('로그아웃하지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요.')
    }
  }
  // 서버와 끊겨 받지 못한 것은 연결 안내(RealtimeNotice) 하나로 알리고, 다시 붙으면 저절로 다시 받는다 (useRefetchFailed).
  const loadError = reconnecting && server.unreachable ? null : server.loadError
  const islandError =
    island.failed && !(reconnecting && island.unreachable)
      ? '섬 정보를 불러오지 못해 캘린더, 섬 관리, AI 섬지기를 열 수 없어요.'
      : null
  const error = logoutError ?? loadError ?? server.saveError ?? islandError
  // 보이는 오류와 같은 것을 다시 받는다. 둘 다 실패했으면 내 정보를 받은 뒤 섬 목록의 오류와 버튼이 이어서 보인다.
  const retry = logoutError
    ? null
    : loadError
      ? server.retry
      : server.saveError
        ? null
        : island.retry

  // 세로 줄의 동그라미 버튼 수(토끼 빼고). 채팅창이 줄을 덮지 않게 높이를 정하는 데 쓴다 (WorldPage.module.css의 --rail-bottom).
  const railButtons = 7 + (island.other ? 1 : 0) + (me?.role === 'ADMIN' ? 1 : 0)

  return (
    <main
      className={styles.page}
      style={{ '--rail-buttons': railButtons } as CSSProperties}
      data-chat-open={chatOpen && island.islandId !== null}
    >
      <IslandScene
        look={look}
        nickname={nickname}
        myUserId={me?.id ?? null}
        memberNames={memberNames}
        islandName={island.current?.name ?? null}
        spawn={spawn}
        theme={theme}
      />
      <TouchJoystick onStart={joystickUsed ? undefined : markJoystickUsed} />
      {/*
        창이 떠 있는 동안 뒤에서 아직 누를 수 있는 것(캐릭터·펫 고르기, 오른쪽 세로 줄)은 inert로 막는다. 창들은 초점을 창 안으로
        옮기지 않아서, 막지 않으면 Tab이 여기로 간다. 실시간 연결 안내와 오류는 막지 않는다: 창이 떠 있어도 읽어 줘야 한다.
      */}
      <div className={styles.behindWindow} inert={windowOpen}>
        <AvatarPicker look={look} onChange={change} />
      </div>
      {/* 마이크와 카메라는 자주 켜고 끄므로 세로 줄 왼쪽에 따로 둔다. 카메라는 회의에서만 쓰므로 회의 구도일 때만 띄우고, 회의가 끝나면 꺼진다. 권한이 없으면 왼쪽으로 늘어나 안내한다. 섬이 없으면 음성·화상도 없다. */}
      {island.islandId !== null && (
        <div className={styles.devices} inert={windowOpen}>
          <RailItem label="마이크">
            <MicButton />
          </RailItem>
          {meeting.on && (
            <RailItem label="카메라">
              <CameraButton />
            </RailItem>
          )}
        </div>
      )}
      <div className={styles.rail} inert={windowOpen}>
        <RailItem label="캘린더" className={styles.railBesideDevices}>
          <button
            type="button"
            className={styles.railButton}
            onClick={showCalendar}
            disabled={island.islandId === null || windowOpen}
            aria-label="캘린더"
          >
            <CalendarIcon />
          </button>
        </RailItem>
        <RailItem label="섬 채팅" className={styles.railBesideDevices}>
          <button
            type="button"
            className={styles.railButton}
            onClick={() => setChatOpen((open) => !open)}
            disabled={island.islandId === null}
            aria-label="섬 채팅"
            aria-expanded={chatOpen}
            aria-controls="island-chat"
          >
            <ChatIcon />
          </button>
        </RailItem>
        <RailItem label="섬 관리">
          <button
            type="button"
            className={styles.railButton}
            onClick={openIsland}
            disabled={island.islandId === null || windowOpen}
          >
            <IslandIcon />
            {/* aria-label 대신 숨긴 글자로 이름을 붙인다: 그래야 배지의 "받은 초대 N건"까지 버튼 이름으로 함께 읽힌다. */}
            <span className={styles.srOnly}>섬 관리</span>
            <span className={styles.railBadge}>
              <InviteCountBadge />
            </span>
          </button>
        </RailItem>
        {island.other && (
          <RailItem label={`섬 이동 · ${island.other.name}`}>
            <IslandSwitchButton
              destination={island.other.name}
              // 회의 구도에서 섬을 옮기면 회의가 묻지 않고 끝나 캘린더에 쓰던 내용이 사라진다. 회의를 끝낸 뒤에 옮기게 한다.
              disabled={windowOpen || meeting.attending}
              onMove={island.moveToOther}
            />
          </RailItem>
        )}
        <RailItem label="공지사항">
          <button
            type="button"
            className={styles.railButton}
            onClick={openNotices}
            disabled={!me || windowOpen}
            aria-label="공지사항"
          >
            <NoticeIcon />
          </button>
        </RailItem>
        <RailItem label="내 문의">
          <button
            type="button"
            className={styles.railButton}
            onClick={openInquiries}
            disabled={windowOpen}
            aria-label="내 문의"
          >
            <InquiryIcon />
          </button>
        </RailItem>
        <IslandShopButton
          disabled={!me}
          onOpen={(opener) => {
            openerRef.current = opener
            setOpenWindow({ kind: 'shop' })
          }}
        />
        {me?.role === 'ADMIN' && (
          <RailItem label="관리자 화면">
            <Link to="/admin" className={styles.railButton} aria-label="관리자 화면">
              <AdminIcon />
            </Link>
          </RailItem>
        )}
        <RailItem label="로그아웃" className={styles.railLogout}>
          <button
            type="button"
            className={styles.railButton}
            onClick={() => void logout()}
            disabled={leaving}
          >
            {/* aria-label을 두면 나가는 동안에도 "로그아웃"으로만 읽히므로, 이름은 안의 글자(숨긴 글자, 받는 중 안내)로 붙인다. */}
            {leaving ? (
              <span className={styles.railLoading}>
                <HaruLoader size="inline" label="로그아웃하는 중" />
              </span>
            ) : (
              <>
                <LogoutIcon />
                <span className={styles.srOnly}>로그아웃</span>
              </>
            )}
          </button>
        </RailItem>
        <IslandAiButton disabled={island.islandId === null || windowOpen} onOpen={openAi} />
      </div>
      {/*
        접어도 붙여 둔다(hidden): 보낸 직후 접어도 거부 안내와 10초 잠금을 놓치지 않고, 쓰던 글과 읽던 자리도 남는다.
        창이 떠 있는 동안에는 뒤의 다른 버튼처럼 inert로 막는다.
      */}
      {island.islandId !== null && (
        <div id="island-chat" className={styles.chat} hidden={!chatOpen} inert={windowOpen}>
          <ChatPanel
            islandId={island.islandId}
            className={styles.chatPanel}
            visible={chatOpen}
            focusRequest={chatFocusRequest}
            onClose={closeChat}
          />
        </div>
      )}
      <div className={styles.status}>
        {/*
          받은 경고는 [확인]을 눌러야 사라지므로 맨 위에 둔다 (specs/admin.md "경고"). 확인하지 않은 경고가 없으면 아무것도 그리지 않는다.
          창이 떠 있는 동안에는 다른 뒤쪽 버튼처럼 inert로 막는다.
        */}
        <div className={styles.warning} inert={windowOpen}>
          <WarningBanner />
        </div>
        <p className={styles.hint}>WASD 또는 방향키로 이동{hasIsland && ' · Enter로 채팅'}</p>
        {/* 섬이 둘일 때만 지금 섬을 알려 준다. [섬 이동]을 눌러도 초점은 버튼에 남아서, 바뀐 섬을 화면 낭독기가 읽게 한다. */}
        {island.other && island.current && (
          <p className={styles.islandName} aria-live="polite">
            {island.current.name}에 있어요
          </p>
        )}
        {/*
          회의 안내: 열린 회의에 아직 참석하지 않았으면 [참석] (specs/world.md "회의 알림과 참석"). 참석한 뒤에는 대기 화면(MeetingLobby)이나 회의 줄(MeetingHud)이 대신한다.
        */}
        {island.islandId !== null && (
          <MeetingNotice
            stage={meeting.stage}
            running={meeting.inProgress}
            count={meeting.attendees.length}
            hostName={meetingHostName}
            canAct={!windowOpen}
            onJoin={meeting.join}
          />
        )}
        {/*
          근접 음성·화상 (features/media): 안내와 [다시 연결]·[소리 켜기], 그 아래 가까운 사람 영상(최대 5명, 받는 영상이 없으면 그리지 않음).
          가운데나 아래에 두면 좁은 화면에서 캐릭터 고르기·AI 섬지기·채팅창과 겹쳐서 이 줄에 쌓는다. 창이 떠 있는 동안에는 inert로 막는다.
        */}
        {island.islandId !== null && (
          <div className={styles.media} inert={windowOpen}>
            <MediaControls />
            <div className={styles.videos}>
              {/*
                회의 구도에서는 참석자의 영상을 참석자 칸(MeetingTiles)에 띄우므로 여기에 한 번 더 그리지 않는다.
                참석하지 않고 5m 안에 있어 영상을 받고 있는 사람은 그동안 보이지 않는다 (회의에는 참여자만 보임).
              */}
              {!meeting.on && (
                <VideoGrid nameOf={(userId) => memberNames[userId] ?? UNKNOWN_MEMBER} />
              )}
            </div>
          </div>
        )}
        <RealtimeNotice />
        {error && (
          <p className={styles.error} role="alert">
            {error}
            {retry && (
              <button type="button" className={styles.errorRetry} onClick={retry}>
                다시 시도
              </button>
            )}
          </p>
        )}
        {/* 회의 구도의 참석자 칸. 이 줄에서 가장 커서, 위의 안내와 오류를 밀어내지 않게 맨 아래에 둔다. */}
        {meeting.on && meeting.hostId !== null && (
          <MeetingTiles
            members={meeting.members}
            attendees={meeting.attendees}
            hostId={meeting.hostId}
            presenterId={meeting.presenterId ?? meeting.hostId}
            floorRequests={meeting.floorRequests}
            myUserId={me?.id ?? null}
            myCharacter={look.character}
          />
        )}
      </div>
      {/* 회의 구도에서는 `[F]` 안내 자리에 회의 줄을 띄운다. */}
      {!meeting.on && <InteractionPrompt actions={interactions} canOpen={!windowOpen} />}
      {meeting.on && meeting.presenterId !== null && island.islandId !== null && (
        <MeetingHud
          islandId={island.islandId}
          count={meeting.attendees.length}
          presenterName={
            meeting.isPresenter ? '나' : (memberNames[meeting.presenterId] ?? UNKNOWN_MEMBER)
          }
          blocked={windowOpen}
          isHost={meeting.isHost}
          onEnd={meeting.isHost ? meeting.end : meeting.leave}
          floor={{
            presenting: meeting.isPresenter,
            requested: meeting.floorRequested,
            requests: meeting.floorRequests.map((userId) => ({
              userId,
              nickname: memberNames[userId] ?? UNKNOWN_MEMBER,
            })),
            onRequest: meeting.requestFloor,
            onCancel: meeting.cancelFloor,
            onAccept: meeting.acceptFloor,
            onDecline: meeting.declineFloor,
            onReturn: meeting.returnFloor,
          }}
        />
      )}
      {lobbyOpen && meeting.hostId !== null && (
        <MeetingLobby
          members={meeting.members}
          hostId={meeting.hostId}
          hostName={meetingHostName}
          attendees={meeting.attendees}
          myUserId={me?.id ?? null}
          myCharacter={look.character}
          isHost={meeting.isHost}
          onProceed={meeting.proceed}
          onCancel={meeting.end}
          onLeave={meeting.leave}
        />
      )}
      {!joystickUsed && !nearSensor && !windowOpen && !meeting.on && (
        <p className={styles.touchHint}>화면을 끌어서 움직여요</p>
      )}
      <IslandCalendar
        calendar={openWindow?.kind === 'calendar' ? openWindow : null}
        islandId={island.islandId}
        onClose={closeCalendar}
      />
      <IslandModal
        open={openWindow?.kind === 'island'}
        islandId={island.islandId ?? undefined}
        onClose={closeIsland}
      />
      <IslandAi
        open={openWindow?.kind === 'ai'}
        islandId={island.islandId}
        onClose={closeAi}
        onOpenCalendar={openCalendar}
      />
      {openWindow?.kind === 'notices' && (
        <MemberNoticeModal open userId={openWindow.userId} onClose={closeNotices} />
      )}
      <MemberInquiryModal
        open={openWindow?.kind === 'inquiries'}
        userId={me?.id}
        onClose={closeInquiries}
      />
      {openWindow?.kind === 'shop' && me && (
        <ShopDialog onClose={closeShop}>
          <MemberShop userId={me.id} onClose={closeShop} islandTheme={islandTheme} />
        </ShopDialog>
      )}
    </main>
  )
}

/** Enter를 이미 쓰는 곳. 여기서 누른 Enter는 채팅창을 여는 데 쓰지 않는다 (글쓰기, 버튼·링크 누르기, 떠 있는 창). */
const ENTER_USED_HERE = 'input, textarea, select, button, a, [contenteditable], [aria-modal="true"]'

/** 터치 조이스틱을 한 번이라도 썼는지 이 브라우저에 기억하는 키. 쓰고 나면 "화면을 끌어서 움직여요"를 다시 띄우지 않는다. */
const JOYSTICK_USED_KEY = 'haru.world.joystick-used.v1'

function readJoystickUsed(): boolean {
  try {
    return localStorage.getItem(JOYSTICK_USED_KEY) === 'true'
  } catch {
    // 저장소를 막은 브라우저(사생활 보호 모드 등)는 매번 안내한다.
    return false
  }
}

function rememberJoystickUsed(): void {
  try {
    localStorage.setItem(JOYSTICK_USED_KEY, 'true')
  } catch {
    // 기억하지 못해도 이번 접속에서는 안내를 지운다.
  }
}
