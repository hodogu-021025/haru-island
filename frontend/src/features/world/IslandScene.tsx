import { Canvas } from '@react-three/fiber'
import { Suspense, useCallback, useEffect, useRef, useState } from 'react'
import type { Group } from 'three'
import { HaruLoader } from '@/shared/ui'
import { preloadModels } from './assets'
import type { AvatarLook } from './avatar/lookStore'
import { MyAvatar } from './avatar/MyAvatar'
import { Pet } from './avatar/Pet'
import { RemoteAvatars } from './avatar/RemoteAvatars'
import { CAMERA_OFFSET } from './camera/cameraOffset'
import { FollowCamera } from './camera/FollowCamera'
import { useKeyboardInput } from './input/useKeyboardInput'
import { IslandKeeper } from './keeper/IslandKeeper'
import { ProximitySensor } from './interaction/ProximitySensor'
import { NOTICE_BOARD_SENSOR } from './terrain/islandLayout'
import { NoticeBoard } from './terrain/NoticeBoard'
import { Podium } from './terrain/Podium'
import { SignpostBubble } from './terrain/SignpostBubble'
import { TalkTable } from './terrain/TalkTable'
import { Ground, Props, Sea } from './terrain/Terrain'
import { resolveIslandTheme } from './theme/islandThemes'
import type { SpawnPlan } from './spawn'
import styles from './IslandScene.module.css'

/** memberNames를 넘기지 않았을 때. 매 렌더 새 객체를 만들지 않게 하나를 둔다. */
const NO_NAMES: Record<number, string> = {}

/** 섬과 내 아바타의 모델을 다 받아 처음 그려지면 알린다. 같은 Suspense 안에 두어 모델과 함께 나타난다. */
function SceneReady({ onReady }: { onReady: () => void }) {
  useEffect(onReady, [onReady])
  return null
}

/**
 * 3D 섬 장면. 부모 요소의 크기를 가득 채운다.
 *
 * 섬과 내 아바타의 모델을 받는 동안에는 하늘색 바탕에 HARU 로더를 덮는다. 느린 연결에서 몇 초 동안 빈 화면만 보이지 않게 한다.
 *
 * 캘린더 게시판 앞에는 센서가 있어서, 아바타가 들어가면 interactionStore의 nearby가 'calendar'가 된다 (안내와 열기는 부르는 화면이 함).
 * 섬 가운데 조금 남쪽에는 이야기 탁자(terrain/TalkTable)가, 동북쪽에는 회의를 하는 연설 단상(terrain/Podium)이 있다. 회의의 상태는 서버가 들고 있고 장면이 아니라 부르는 화면이 받아서(useMeetingSession),
 * 참석 알림·대기 화면·회의 줄도 거기서 둔다 (MeetingNotice, MeetingLobby, MeetingHud). 회의 구도의 카메라와 머리 위 영상은 장면 안에 있다.
 * 게시판 왼쪽의 표지판에 다가가면 섬 이름 말풍선이 뜬다 (terrain/SignpostBubble).
 * AI 섬지기(keeper/IslandKeeper)는 산책 경로를 돌아다니고, 둘레의 센서에 들어가면 nearby가 'keeper'가 된다.
 *
 * 하늘·바다·조명은 섬 테마의 색 묶음으로 칠한다 (theme/islandThemes.ts). 이름이 바뀌면 바로 바뀐다.
 *
 * dpr은 1~1.5로 제한한다: 고해상도 화면(dpr 3)에서 그대로 그리면 픽셀 수가 4배가 되어 모바일에서 느려진다.
 *
 * @param look 내 아바타의 캐릭터와 펫. 로그인했으면 서버 값, 아니면 이 브라우저에 기억한 값이다 (부르는 쪽이 정함)
 * @param nickname 내 아바타 머리 위에 띄울 닉네임. 없으면(로그인 전) 이름표를 그리지 않는다
 * @param theme 섬 테마 이름 (예: 'sunset'). 없거나 모르는 이름이면 기본 테마
 * @param memberNames 다른 사람 아바타의 이름표에 쓸 userId → 닉네임. 다른 사람은 world/sync의 접속자 목록대로 그리고, 목록이
 *   비어 있으면(동기화를 붙이지 않은 개발 화면) 아무도 그리지 않는다
 * @param islandName 지금 섬의 이름. 표지판에 다가가면 말풍선으로 띄운다. 없으면 띄우지 않는다
 * @param moveGuide 내 아바타 둘레에 이동 안내를 띄울지 (guideStore의 useMoveGuide). 기본은 띄우지 않음
 * @param spawn 이 섬에서 내 아바타가 처음 설 자리 (spawn.ts). 없으면 서 있던 자리 그대로
 */
export function IslandScene({
  look,
  nickname = null,
  myUserId = null,
  theme = null,
  memberNames = NO_NAMES,
  islandName = null,
  spawn = null,
  moveGuide = false,
}: {
  look: AvatarLook
  nickname?: string | null
  /** 내 회원 번호. 내 머리 위 근접 말풍선을 읽는 데 쓴다. 없으면(로그인 전) 말풍선을 띄우지 않는다 */
  myUserId?: number | null
  theme?: string | null
  memberNames?: Record<number, string>
  islandName?: string | null
  spawn?: SpawnPlan | null
  moveGuide?: boolean
}) {
  preloadModels(look)
  const avatarRef = useRef<Group>(null)
  // 섬지기 자리. 내 아바타가 섬지기와 겹치지 않게 읽는다.
  const keeperRef = useRef<Group>(null)
  useKeyboardInput()
  const colors = resolveIslandTheme(theme)
  const [ready, setReady] = useState(false)
  const markReady = useCallback(() => setReady(true), [])

  return (
    <>
      <Canvas
        // three 0.187은 PCFSoftShadowMap(R3F의 shadows 기본값)을 없애고 PCF로 바꿔 쓰며 경고를 낸다. 처음부터 PCF로 지정한다.
        shadows="percentage"
        dpr={[1, 1.5]}
        camera={{
          position: [CAMERA_OFFSET.x, CAMERA_OFFSET.y, CAMERA_OFFSET.z],
          fov: 45,
          near: 0.1,
          far: 300,
        }}
      >
        <color attach="background" args={[colors.sky]} />
        <fog attach="fog" args={[colors.sky, 40, 120]} />
        <hemisphereLight
          args={[colors.ambient.sky, colors.ambient.ground, colors.ambient.intensity]}
        />
        <directionalLight
          position={[12, 24, 8]}
          color={colors.sun.color}
          intensity={colors.sun.intensity}
          castShadow
          // 그림자 범위(±18m)에 1024면 한 칸이 약 3.5cm라 로우폴리에는 충분하다. 2048은 GPU 메모리만 4배(16MB) 쓴다.
          shadow-mapSize={[1024, 1024]}
          shadow-camera-left={-18}
          shadow-camera-right={18}
          shadow-camera-top={18}
          shadow-camera-bottom={-18}
          shadow-bias={-0.0005}
        />
        <Suspense fallback={null}>
          <Ground />
          <Props />
          <NoticeBoard />
          <TalkTable />
          <Podium />
          <MyAvatar
            avatarRef={avatarRef}
            keeperRef={keeperRef}
            character={look.character}
            nickname={nickname}
            myUserId={myUserId}
            spawn={spawn}
            moveGuide={moveGuide}
          />
          <SceneReady onReady={markReady} />
        </Suspense>
        {/* 펫은 따로 기다린다. 펫을 처음 데려올 때 모델을 받는 동안 섬과 아바타가 사라지지 않게 한다. */}
        <Suspense fallback={null}>
          {look.pet && <Pet name={look.pet} ownerRef={avatarRef} />}
        </Suspense>
        {/* 다른 사람들은 사람마다 따로 기다린다 (RemoteAvatars). */}
        <RemoteAvatars nicknames={memberNames} />
        <Sea color={colors.sea} />
        {/* 섬지기 모델은 따로 기다린다. 받는 동안 섬과 아바타가 사라지지 않게 한다. */}
        <Suspense fallback={null}>
          <IslandKeeper avatarRef={avatarRef} keeperRef={keeperRef} nickname={nickname} />
        </Suspense>
        <ProximitySensor
          id="calendar"
          center={NOTICE_BOARD_SENSOR}
          enterRadius={NOTICE_BOARD_SENSOR.enterRadius}
          leaveRadius={NOTICE_BOARD_SENSOR.leaveRadius}
          targetRef={avatarRef}
        />
        <SignpostBubble avatarRef={avatarRef} islandName={islandName} />
        <FollowCamera targetRef={avatarRef} />
      </Canvas>
      {/* 캔버스 뒤에 두어야 그 위에 그려진다. 옆의 버튼들은 이 뒤에 오므로 가리지 않는다. */}
      {!ready && (
        <div className={styles.loading} style={{ background: colors.sky }}>
          <HaruLoader label="섬을 불러오는 중" />
        </div>
      )}
    </>
  )
}
