import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router'
import { MemberInquiryModal, MemberNoticeModal } from '@/features/admin'
import { MyInfoDialog, useMe, useRealtimeConnection } from '@/features/auth'
import {
  ChatPanel,
  MyWarningsDialog,
  useLocalChat,
  useUnreadWhisper,
  WarningBanner,
} from '@/features/chat'
import {
  InviteCountBadge,
  IslandModal,
  islandKeys,
  useApplyIslandTheme,
  useIsland,
} from '@/features/island'
import { CameraButton, MediaControls, MicButton, VideoGrid } from '@/features/media'
import {
  MemberShop,
  ShopDialog,
  type AvatarControl,
  type DrawType,
  type IslandThemeControl,
} from '@/features/shop'
import { useStompStatus } from '@/shared/ws'
import { characterFaceUrl } from './assets'
import type { PickerTab } from './AvatarPicker'
import { MemberAvatarPicker } from './MemberAvatarPicker'
import { RailItem } from './RailItem'
import {
  AdminIcon,
  CharacterIcon,
  ChatIcon,
  InquiryIcon,
  IslandIcon,
  MyInfoIcon,
  NoticeIcon,
  ShopIcon,
  WarningIcon,
} from './railIcons'
import { useServerLook } from './avatar/useServerLook'
import { lookChangeFor, modelImageUrl, useLookStore, type LookChange } from './avatar/lookStore'
import { useCurrentIsland } from './currentIsland'
import { markChatted, useChatGuide, useMoveGuide } from './guideStore'
import { setMovementBlocked } from './input/inputStore'
import { TouchJoystick } from './input/TouchJoystick'
import { useInteractionStore, type InteractionId } from './interaction/interactionStore'
import { endKeeperTalk, startKeeperTalk } from './keeper/keeperTalk'
import { InteractionPrompt, type InteractionAction } from './InteractionPrompt'
import { IslandAi, IslandAiButton } from './IslandAi'
import { IslandCalendar, type CalendarRequest } from './IslandCalendar'
import { IslandScene } from './IslandScene'
import { IslandMenu, IslandMenuItem, IslandMenuItemFace } from './IslandMenu'
import { IslandSwitchButton } from './IslandSwitchButton'
import { LostIslandNotice } from './LostIslandNotice'
import { MeetingHud } from './MeetingHud'
import { MeetingLobby } from './MeetingLobby'
import { MeetingNotice } from './MeetingNotice'
import { MeetingTiles } from './MeetingTiles'
import { useMeetingSession } from './useMeetingSession'
import { UNKNOWN_MEMBER, useMemberNames } from './memberNames'
import { useSpawnPoint } from './spawn'
import { RealtimeNotice } from './RealtimeNotice'
import { useReconnecting, useRefetchFailed } from './reconnecting'
import { IslandSign } from './sign/IslandSign'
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
  | { kind: 'warnings' }
  | { kind: 'my-info' }
  | { kind: 'shop'; draw?: DrawType }
  | { kind: 'look' }

/**
 * 첫 화면(/): 3D 섬. 화면 전체를 섬이 채운다. 로그인해야 들어온다 (app/router.tsx).
 *
 * 캐릭터·펫은 서버에 저장한 값(GET /api/me)으로 그리고, [메뉴]의 [캐릭터]에서 고르면(AvatarPicker) 서버에 저장한다. 뽑지 않은 것은 잠겨 있고, 누르면 상점의 뽑기로 간다. 내 정보를 받는 동안이나 받지 못했을 때는
 * 이 브라우저(localStorage)에 기억한 값으로 그린다. 내 아바타 머리 위에는 내 닉네임을 띄운다(받기 전에는 띄우지 않음).
 * 화면 버튼은 오른쪽 위에 가로로 놓인 동그라미 아이콘이고(RailItem), 이름은 마우스를 올리거나 키보드 초점이 가면 버튼 아래에 뜬다.
 * 자주 쓰지 않는 것은 줄 맨 오른쪽 [메뉴]를 누르면 아래로 펼쳐진다(IslandMenu).
 * 들어오면 실시간 연결(STOMP)을 시작하고, 끊기면 왼쪽 위에 안내한다 (RealtimeNotice).
 * 센서 앞에서는 `[F] …` 안내를 띄운다(InteractionPrompt). 캘린더는 게시판 앞 [F]로 열고(IslandCalendar),
 * AI 섬지기는 오른쪽 아래 토끼 버튼이나, 섬을 돌아다니는 섬지기(토끼)에게 [F]로 말을 걸어 연다(IslandAi, keeper/). 섬 관리(멤버, 초대, 받은 초대)는 [메뉴]의 [섬 관리]로 연다(섬 기능의 IslandModal). 받은 초대가 있으면 그 버튼과 [메뉴]에 개수를 띄운다(InviteCountBadge).
 * 공지사항, 내 문의(관리자 기능의 MemberNoticeModal·MemberInquiryModal), 받은 경고(채팅 기능의 MyWarningsDialog), 상점도 [메뉴]에서 연다. 로그아웃과 회원 탈퇴는 [메뉴]의 [내 정보] 창(로그인 기능의 MyInfoDialog)에 있다.
 * 섬이 둘(내 섬, 초대받은 섬)이면 [메뉴]의 [섬 이동]으로 오가고, 화면 위 가운데에 지금 섬 이름을 적은 명패를 띄운다 (sign/IslandSign). 보던 섬에서 빠지면(내보내짐, 섬장
 * 탈퇴) 내 섬으로 옮기고 까닭을 알린다(LostIslandNotice).
 * 접속하면 첫 걸음을 뗄 때까지 아바타 둘레에 이동 안내를, Enter로 채팅창을 열거나 채팅을 보낼 때까지 [섬 채팅] 버튼 아래에 채팅 안내를 띄운다 (guideStore).
 * 휴대폰·태블릿은 장면을 끌어서 움직인다(TouchJoystick). 처음 한 번은 "화면을 끌어서 움직여요"를 띄운다.
 * 창은 한 번에 하나만 뜨고, 떠 있는 동안 아바타가 움직이지 않는다. 뒤의 버튼(오른쪽 위 버튼 줄 등)은 inert로 막아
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
  // 지금 섬에 있는 다른 사람들. 채팅창이 귓속말 받을 사람을 고르는 데 쓴다. 닉네임을 아직 모르는 사람(목록을 다시 받는 중)은 뺀다.
  const presentIds = useRemoteStore((state) => state.userIds)
  const presentPeople = useMemo(
    () =>
      presentIds.flatMap((userId) => {
        const name = memberNames[userId]
        return name === undefined ? [] : [{ userId, nickname: name }]
      }),
    [presentIds, memberNames],
  )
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
    if (!(active instanceof HTMLElement) || active === document.body) {
      openerRef.current = null
      return
    }
    // 메뉴의 항목은 창이 뜨면 메뉴와 함께 숨으므로 [메뉴] 버튼으로 돌려준다 (항목에 초점을 둔 채 [F]로 연 경우).
    openerRef.current =
      active.closest('[data-island-menu]')?.querySelector<HTMLElement>('button') ?? active
  }, [])
  // 제목 없이 처음 화면으로 연다: 게시판 앞 [F]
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
  const openWarnings = () => {
    rememberOpener()
    setOpenWindow({ kind: 'warnings' })
  }
  // 배너의 [?]는 까닭을 보면 배너와 함께 사라지므로, 닫을 때 초점을 [메뉴]로 돌려준다 (같은 창을 여는 [받은 경고]가 그 안에 있다).
  const openWarningsFromBanner = () => {
    openWarnings()
    openerRef.current = document.querySelector<HTMLElement>('[data-island-menu] > button')
  }
  const openMyInfo = () => {
    rememberOpener()
    setOpenWindow({ kind: 'my-info' })
  }
  const openShop = () => {
    rememberOpener()
    setOpenWindow({ kind: 'shop' })
  }
  const openLook = () => {
    rememberOpener()
    setOpenWindow({ kind: 'look' })
  }
  // 캐릭터 창에서 상점으로 넘어갈 때는 초점을 돌려줄 버튼을 바꾸지 않는다 (AI 창에서 캘린더로 넘어갈 때와 같다).
  const openDraw = (tab: PickerTab) =>
    setOpenWindow({ kind: 'shop', draw: tab === 'pet' ? 'PET' : 'CHARACTER' })
  const clearSaveError = server.clearSaveError
  const closeLook = useCallback(() => {
    clearSaveError()
    setOpenWindow((w) => (w?.kind === 'look' ? null : w))
  }, [clearSaveError])
  const closeNotices = () => setOpenWindow((w) => (w?.kind === 'notices' ? null : w))
  const closeInquiries = () => setOpenWindow((w) => (w?.kind === 'inquiries' ? null : w))
  const closeWarnings = () => setOpenWindow((w) => (w?.kind === 'warnings' ? null : w))
  const closeMyInfo = () => setOpenWindow((w) => (w?.kind === 'my-info' ? null : w))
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

  // 섬지기에게 말을 걸면 오른쪽 아래의 토끼 버튼과 같은 AI 창을 연다. 창이 떠 있는 동안 섬지기는 내 화면에서 멈춰 나를 바라본다.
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
  const myId = me?.id ?? null
  const moveGuide = useMoveGuide(myId)
  const chatGuide = useChatGuide(myId)
  const [joystickUsed, setJoystickUsed] = useState(readJoystickUsed)
  // 채팅창: 섬을 가리지 않게 접은 채로 시작한다 (마우스가 있는 넓은 화면도 같다). [섬 채팅] 버튼이나 Enter로 펼친다.
  const [chatOpen, setChatOpen] = useState(false)
  const unreadWhisper = useUnreadWhisper(island.islandId)
  // 빈 입력칸의 Enter로 접는다. Enter를 써 본 것이므로 채팅 안내도 끝낸다 (버튼으로 펼쳤으면 아직 떠 있다).
  const closeChat = useCallback(() => {
    markChatted(myId)
    setChatOpen(false)
  }, [myId])
  // Enter로 펼칠 때마다 1씩 늘린다. 채팅창은 이 값이 바뀔 때 입력칸에 초점을 준다 (버튼으로 펼칠 때는 주지 않음).
  const [chatFocusRequest, setChatFocusRequest] = useState(0)
  const hasIsland = island.islandId !== null
  // 회의 구도의 캘린더와 캐릭터 창은 버튼 줄 바로 아래에 뜨므로 그동안 말풍선을 띄우지 않는다.
  const chatGuideShown =
    chatGuide && hasIsland && !chatOpen && !meeting.on && openWindow?.kind !== 'look'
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
      markChatted(myId)
      setChatOpen(true)
      setChatFocusRequest((request) => request + 1)
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [windowOpen, hasIsland, myId])
  const markJoystickUsed = useCallback(() => {
    setJoystickUsed(true)
    rememberJoystickUsed()
  }, [])

  const look = server.look ?? { character, pet }
  // 저장된 값만 이 브라우저에 기억해, 다음에 내 정보를 받는 동안 보인다 (갖지 않은 것이면 서버가 거절한다).
  const change = (next: LookChange) => server.change(next, changeLocal)
  // 상점의 뽑기에 넘긴다. 로그인한 내 정보가 있을 때만 상점이 열리므로 서버에 저장하기를 기다린다.
  const avatarControl: AvatarControl = {
    imageUrl: modelImageUrl,
    current: look,
    use: async (modelName) => {
      const next = lookChangeFor(modelName)
      if (!next) throw new Error('이 화면에 없는 모델')
      changeLocal(await server.changeAndWait(next))
    },
  }
  // 서버와 끊겨 받지 못한 것은 연결 안내(RealtimeNotice) 하나로 알리고, 다시 붙으면 저절로 다시 받는다 (useRefetchFailed).
  const loadError = reconnecting && server.unreachable ? null : server.loadError
  const islandError =
    island.failed && !(reconnecting && island.unreachable)
      ? '섬 정보를 불러오지 못해 캘린더, 섬 관리, AI 섬지기를 열 수 없어요.'
      : null
  const error = loadError ?? server.saveError ?? islandError
  // 보이는 오류와 같은 것을 다시 받는다. 둘 다 실패했으면 내 정보를 받은 뒤 섬 목록의 오류와 버튼이 이어서 보인다.
  const retry = loadError ? server.retry : server.saveError ? null : island.retry

  return (
    <main
      className={styles.page}
      data-chat-open={chatOpen && island.islandId !== null}
      data-meeting={meeting.on || undefined}
    >
      <IslandScene
        look={look}
        nickname={nickname}
        myUserId={me?.id ?? null}
        memberNames={memberNames}
        islandName={island.current?.name ?? null}
        spawn={spawn}
        theme={theme}
        // 창이 떠 있거나 회의에 참석해 있으면 걸을 수 없으므로 띄우지 않는다.
        moveGuide={moveGuide && !windowOpen && !meeting.attending}
      />
      <TouchJoystick onStart={joystickUsed ? undefined : markJoystickUsed} />
      {/*
        섬이 둘일 때만 지금 섬을 알려 준다. [섬 이동]을 누르면 초점은 [메뉴]로 가므로, 바뀐 섬을 화면 낭독기가 읽게 한다.
        회의 구도에서는 그 자리에 캘린더가 뜨므로 띄우지 않는다.
      */}
      {island.other && island.current && !meeting.on && <IslandSign name={island.current.name} />}
      {/*
        창이 떠 있는 동안 뒤에서 아직 누를 수 있는 것(오른쪽 위의 버튼 줄, 채팅창 등)은 inert로 막는다. 창들은 초점을 창 안으로
        옮기지 않아서, 막지 않으면 Tab이 여기로 간다. 실시간 연결 안내와 오류는 막지 않는다: 창이 떠 있어도 읽어 줘야 한다.
      */}
      {/*
        자주 쓰는 것만 [메뉴] 왼쪽에 가로로 두고 나머지는 [메뉴] 안에 넣는다. 카메라는 회의에서만 쓰므로 회의 구도일 때만 마이크 옆에 띄우고, 회의가
        끝나면 꺼진다. 권한이 없거나 음성·화상을 못 쓰는 까닭은 마이크는 왼쪽으로 늘어나, 카메라는 아래 말풍선으로 알린다. 섬이 없으면 음성·화상도 없다.
      */}
      <div className={styles.rail} inert={windowOpen}>
        {island.islandId !== null && (
          <RailItem label="마이크" className={styles.railMic}>
            <MicButton />
          </RailItem>
        )}
        {island.islandId !== null && meeting.on && (
          <RailItem label="카메라" className={styles.railCamera}>
            <CameraButton />
          </RailItem>
        )}
        <RailItem label="섬 채팅" className={styles.railChat}>
          <button
            type="button"
            className={styles.railButton}
            onClick={() => setChatOpen((open) => !open)}
            disabled={island.islandId === null}
            aria-label={
              (unreadWhisper ? '섬 채팅, 새 귓속말' : '섬 채팅') +
              (chatGuideShown ? `. ${CHAT_GUIDE}` : '')
            }
            aria-expanded={chatOpen}
            aria-controls="island-chat"
          >
            <ChatIcon />
            {chatGuideShown && <span className={styles.railBubble}>{CHAT_GUIDE}</span>}
            {unreadWhisper && <span className={styles.railDot} aria-hidden="true" />}
          </button>
        </RailItem>
        <IslandMenu blocked={windowOpen}>
          <IslandMenuItem
            label="캐릭터"
            icon={<CharacterIcon />}
            onClick={openLook}
            disabled={!me}
          />
          <IslandMenuItem
            label="섬 관리"
            icon={<IslandIcon />}
            badge={<InviteCountBadge />}
            onClick={openIsland}
            disabled={island.islandId === null}
          />
          {island.other && (
            <IslandSwitchButton
              destination={island.other.name}
              // 회의 구도에서 섬을 옮기면 회의가 묻지 않고 끝나 캘린더에 쓰던 내용이 사라진다. 회의를 끝낸 뒤에 옮기게 한다.
              disabled={meeting.attending}
              onMove={island.moveToOther}
            />
          )}
          <IslandMenuItem label="상점" icon={<ShopIcon />} onClick={openShop} disabled={!me} />
          <IslandMenuItem
            label="공지사항"
            icon={<NoticeIcon />}
            onClick={openNotices}
            disabled={!me}
          />
          <IslandMenuItem label="내 문의" icon={<InquiryIcon />} onClick={openInquiries} />
          <IslandMenuItem label="받은 경고" icon={<WarningIcon />} onClick={openWarnings} />
          <IslandMenuItem label="내 정보" icon={<MyInfoIcon />} onClick={openMyInfo} />
          {me?.role === 'ADMIN' && (
            <Link to="/admin" className={styles.menuItem}>
              <IslandMenuItemFace label="관리자 메뉴" icon={<AdminIcon />} />
            </Link>
          )}
        </IslandMenu>
      </div>
      {/* AI 섬지기: 오른쪽 아래 */}
      <div className={styles.keeperCorner} inert={windowOpen}>
        <IslandAiButton disabled={island.islandId === null || windowOpen} onOpen={openAi} />
      </div>
      {/*
        채팅창: [섬 채팅] 버튼 아래에서 펼쳐져, 뒤의 것을 밀어내지 않고 위에 겹친다.
        접어도 붙여 둔다(hidden): 보낸 직후 접어도 거부 안내와 10초 잠금을 놓치지 않고, 쓰던 글과 읽던 자리도 남는다.
        창이 떠 있는 동안에는 뒤의 다른 버튼처럼 inert로 막는다.
      */}
      {island.islandId !== null && (
        <div id="island-chat" className={styles.chat} hidden={!chatOpen} inert={windowOpen}>
          <ChatPanel
            islandId={island.islandId}
            people={presentPeople}
            className={styles.chatPanel}
            visible={chatOpen}
            focusRequest={chatFocusRequest}
            onClose={closeChat}
            onSend={() => markChatted(myId)}
          />
        </div>
      )}
      <div className={styles.status}>
        {/*
          받은 경고는 [?]로 까닭을 봐야 사라지므로 맨 위에 둔다 (specs/admin.md "경고"). 확인하지 않은 경고가 없으면 아무것도 그리지 않는다.
          창이 떠 있는 동안에는 다른 뒤쪽 버튼처럼 inert로 막는다.
        */}
        <div className={styles.warning} inert={windowOpen}>
          <WarningBanner onOpen={openWarningsFromBanner} />
        </div>
        {/* 계정이 바뀌면 앞사람에게 띄운 안내를 버린다. */}
        <LostIslandNotice key={me?.id} current={island.current} canAct={!windowOpen} />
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
          근접 음성·화상 (features/media): 권한·장치 안내와 [소리 켜기], 그 아래 가까운 사람 영상(최대 5명, 받는 영상이 없으면 그리지 않음).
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
      {openWindow?.kind === 'look' && me && (
        <MemberAvatarPicker
          userId={me.id}
          look={look}
          onChange={change}
          onClose={closeLook}
          onDraw={openDraw}
        />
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
      <MyWarningsDialog open={openWindow?.kind === 'warnings'} onClose={closeWarnings} />
      {openWindow?.kind === 'my-info' && (
        <MyInfoDialog faceUrl={characterFaceUrl(look.character)} onClose={closeMyInfo} />
      )}
      {openWindow?.kind === 'shop' && me && (
        <ShopDialog onClose={closeShop}>
          <MemberShop
            userId={me.id}
            onClose={closeShop}
            islandTheme={islandTheme}
            avatar={avatarControl}
            initialDraw={openWindow.draw}
          />
        </ShopDialog>
      )}
    </main>
  )
}

/** Enter로 채팅창을 열거나 채팅을 보낼 때까지 [섬 채팅] 버튼 아래에 띄우는 안내 */
const CHAT_GUIDE = 'Enter로 채팅할 수 있어요!'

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
