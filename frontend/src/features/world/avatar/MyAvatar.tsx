import { useFrame } from '@react-three/fiber'
import { useDeferredValue, useMemo, useRef, type RefObject } from 'react'
import type { Group } from 'three'
import { useBubble, useTyping } from '@/features/chat'
import { CHARACTER_SCALE, type CharacterName } from '../assets'
import { isWindowOpen, STOPPED, useInputStore } from '../input/inputStore'
import { dampAngle, facingAngle, frameDelta, stepPosition } from '../movement'
import type { SpawnPlan } from '../spawn'
import { useRemoteStore } from '../sync/remoteStore'
import { reportMyPose, resendMyPose } from '../sync/reportMyPose'
import {
  AVATAR_RADIUS,
  canStandAt,
  DEFAULT_START,
  isOnGround,
  KEEPER_RADIUS,
} from '../terrain/islandLayout'
import { type Body, clearOfBodies, pushOutOf } from './bodies'
import { headTopOf } from './headTop'
import { AvatarVideo } from './AvatarVideo'
import { presenterVideoHeight, useShowsPresenterVideo } from './presenterVideo'
import { MoveGuide } from './MoveGuide'
import { Nameplate } from './Nameplate'
import { useMeetingRole } from '../meetingStore'
import { takePlacement } from './placement'
import { SpeechBubble } from './SpeechBubble'
import { useCharacter } from './useCharacter'

/** 몸을 이동 방향으로 돌리는 빠르기. 클수록 빨리 돈다. */
const TURN_SMOOTHING = 14

/** 이만큼보다 덜 움직였으면 멈춘 것으로 본다 (m). 땅 끝에 막혀 제자리걸음하지 않게 한다. */
const MOVED_EPSILON = 0.0001

/**
 * 같은 섬 다른 사람들의 몸. 서버에서 받은 마지막 좌표를 쓴다. 들어와서 아직 좌표가 오지 않은 사람(seq -1)은 어디 있는지 몰라
 * 그리지 않으므로(RemoteAvatars) 막지도 않는다.
 */
/** 섬지기가 한 프레임 사이 걸어간 방향 (길이 1). 거의 안 움직였으면 null. */
function keeperHeading(
  before: { x: number; z: number } | null,
  now: { x: number; z: number },
): { x: number; z: number } | null {
  if (!before) return null
  const dx = now.x - before.x
  const dz = now.z - before.z
  const length = Math.hypot(dx, dz)
  return length > MOVED_EPSILON ? { x: dx / length, z: dz / length } : null
}

function remoteBodies(): Body[] {
  return Object.values(useRemoteStore.getState().poses)
    .filter((pose) => pose.seq >= 0)
    .map((pose) => ({ x: pose.x, z: pose.z, radius: AVATAR_RADIUS }))
}

/**
 * 내 아바타. 이동 입력(moveInput)을 매 프레임 읽어 움직인다.
 *
 * 창이 떠 있으면(isWindowOpen) 입력이 남아 있어도 서 있는다. 키보드·조이스틱은 키나 손가락이 움직일 때만 창을 확인하므로, 키 반복이
 * 꺼져 있거나 손가락을 멈춘 채 다른 기능의 창이 뜨면 입력이 남는다. 여기서 한 번 더 막아 그사이 걷지 않게 한다.
 *
 * 좌표는 React 상태가 아니라 three.js 객체(ref)에 바로 쓴다. 매 프레임 상태를 바꾸면 초당 60번 다시 그리게 된다 (CONVENTIONS 4장).
 * 카메라와 펫도 같은 ref로 아바타 위치를 읽는다.
 *
 * 캐릭터를 바꾸면 새 모델을 받는 동안 이전 캐릭터를 그대로 보여 준다 (useDeferredValue: 새 값으로 그리다 멈추면 이전 값을 유지).
 * Canvas 안(R3F 트리)에서 늦춰야 효과가 있다: 밖에서 늦춘 값은 Canvas가 R3F 트리로 넘길 때 다시 급한 업데이트가 된다.
 * 이 컴포넌트와 group은 그대로라 서 있던 자리도 유지된다.
 *
 * 닉네임이 있으면 머리 위에 이름표를 띄운다. 이름표 높이는 캐릭터마다 키가 달라서 모델에서 잰다.
 *
 * 섬에 들어오면(spawn.key가 바뀌면) 그 섬에서 내 자리(spawn)로 옮긴다. 같은 섬에서는 다시 옮기지 않는다 (멤버 목록을 다시 받아도
 * 걷던 자리 그대로). 옮긴 자리는 멈춰 있어도 한 번 보내서 다른 사람 화면에도 그 자리에 보인다.
 * 자리를 정하기 전(멤버 목록이나 내 정보를 받는 중)에는 좌표를 보내지 않는다. 보내면 다른 사람 화면에서 서 있던 자리(처음엔
 * DEFAULT_START)에 잠깐 나타났다가 자리로 미끄러진다. 옮기기는 매 프레임 처리 안에서, 보내기 바로 앞에 한다 (effect에서 하면 그 사이 한 프레임이 먼저 보냄).
 */
export function MyAvatar({
  avatarRef,
  keeperRef = null,
  character: chosen,
  nickname,
  myUserId = null,
  spawn = null,
  moveGuide = false,
}: {
  avatarRef: RefObject<Group | null>
  /** 섬지기의 group. 섬지기에게 막히고, 걸어오는 섬지기에게 밀려 비켜선다. null이면 섬지기가 없다 */
  keeperRef?: RefObject<Group | null> | null
  character: CharacterName
  /** 머리 위에 띄울 닉네임. null이면 이름표를 그리지 않는다 (로그인 전) */
  nickname: string | null
  /** 내 회원 번호. 내 말풍선(chat의 useBubble)을 읽는 데 쓴다. null이면(로그인 전) 말풍선을 띄우지 않는다 */
  myUserId?: number | null
  /** 이 섬에서 처음 설 자리 (spawn.ts). null이면(섬 없음) 옮기지도 기다리지도 않는다 */
  spawn?: SpawnPlan | null
  /** 둘레에 이동 안내(화살표와 "WASD 또는 방향키로 이동")를 띄울지 */
  moveGuide?: boolean
}) {
  const character = useDeferredValue(chosen)
  // 마지막으로 처음 자리를 정한 섬. 같은 섬이면 다시 옮기지 않는다.
  const placedKeyRef = useRef<number | null>(null)
  // 처음 그려질 때 한 번 기본 자리(DEFAULT_START)에 세웠는지.
  const placedAtDefaultRef = useRef(false)
  // 앞 프레임의 섬지기 자리. 섬지기가 걸어가는 방향을 재서, 앞에 선 내 아바타를 옆으로 비켜서게 한다.
  const keeperBeforeRef = useRef<{ x: number; z: number } | null>(null)
  const { model, play } = useCharacter(character)
  const headTop = useMemo(() => headTopOf(model, CHARACTER_SCALE), [model])
  // 내가 [근처]로 보낸 말. 서버가 돌려주지 않아서 채팅창이 보내는 즉시 내 번호로 띄운다.
  const bubble = useBubble(myUserId)
  // 내가 채팅을 쓰는 중인지. 서버가 돌려주지 않아서 채팅창이 바로 켜고 끈다. 말풍선이 떠 있으면 말풍선이 먼저다.
  const typing = useTyping(myUserId)
  // 회의 구도에서 내 카메라 영상을 머리 위에 띄울지 (발표자이고 카메라를 켰을 때). 띄우면 말풍선을 그 위로 올린다.
  const showsVideo = useShowsPresenterVideo(myUserId, true)
  const meetingRole = useMeetingRole(myUserId)

  // 우선순위 -1: 카메라(0)보다 먼저 움직여서 카메라가 이번 프레임 위치를 따라가게 한다. 같은 우선순위면 먼저 붙은 순서대로 도는데,
  // 아바타는 모델을 받은 뒤에 붙어서 카메라가 한 프레임 전 위치를 쫓게 된다. 음수는 R3F의 자동 렌더를 끄지 않는다.
  useFrame((_, rawDelta) => {
    const avatar = avatarRef.current
    if (!avatar) return
    // group은 가운데(0, 0)에서 시작하는데 거기는 이야기 탁자의 방석 바로 옆이다. 처음 자리를 받지 못해도 남의 자리와 겹치지 않게 기본 자리에 세운다.
    if (!placedAtDefaultRef.current) {
      placedAtDefaultRef.current = true
      avatar.position.x = DEFAULT_START.x
      avatar.position.z = DEFAULT_START.z
    }
    // 새 섬이면 자리를 정할 수 있을 때 처음 자리로 옮긴다. 정하기 전에는 아래에서 보내지 않는다.
    const placing = spawn !== null && placedKeyRef.current !== spawn.key
    if (placing && spawn.ready) {
      placedKeyRef.current = spawn.key
      if (spawn.point) {
        avatar.position.x = spawn.point.x
        avatar.position.z = spawn.point.z
      }
      resendMyPose()
    }
    // 걸어가지 않고 세워 달라는 요청(회의의 내 자리)이 있으면 그 자리로 옮기고, 멈춰 있어도 한 번 보낸다.
    // 처음 자리를 아직 정하지 못했으면 꺼내지 않고 둔다: 먼저 세우면 뒤에 정해지는 처음 자리가 덮는다
    // (회의 중에 새로고침하면 회의 상태가 섬 멤버 목록보다 먼저 올 수 있다).
    const placement = placing && !spawn.ready ? null : takePlacement()
    if (placement) {
      avatar.position.x = placement.x
      avatar.position.z = placement.z
      avatar.rotation.y = placement.rotY
      resendMyPose()
    }
    const delta = frameDelta(rawDelta)
    const input = isWindowOpen() ? STOPPED : useInputStore.getState().moveInput

    const from = { x: avatar.position.x, z: avatar.position.z }
    // 막힌 자리 안에 서 있으면(소품 자리가 바뀌기 전에 서 있던 곳 등) 땅만 보고 걷게 해서 갇히지 않고 걸어 나오게 한다.
    const ground = canStandAt(from.x, from.z) ? canStandAt : isOnGround
    // 다른 섬원과 섬지기에게도 막힌다 (specs/world.md "다른 섬원·섬지기와 겹치지 않기").
    const people = remoteBodies()
    const keeper = keeperRef?.current
    const keeperBody = keeper
      ? { x: keeper.position.x, z: keeper.position.z, radius: KEEPER_RADIUS }
      : null
    const free = clearOfBodies(from, keeperBody ? [...people, keeperBody] : people)
    const stepped = stepPosition(from, input, delta, (x, z) => ground(x, z) && free(x, z))
    // 섬지기는 모든 화면에서 같은 길을 걸어야 해서 멈추지 않는다. 걸어오는 섬지기에 겹치면 내가 비켜선다.
    // 밀린 자리도 보내므로 다른 사람 화면에서도 비켜선 것으로 보인다. 밀 때도 나무·땅 끝·다른 섬원은 넘지 않는다.
    const clearOfPeople = clearOfBodies(stepped, people)
    const to = keeperBody
      ? pushOutOf(
          stepped,
          keeperBody,
          keeperHeading(keeperBeforeRef.current, keeperBody),
          (x, z) => ground(x, z) && clearOfPeople(x, z),
        )
      : stepped
    keeperBeforeRef.current = keeperBody && { x: keeperBody.x, z: keeperBody.z }
    const moved = Math.hypot(to.x - from.x, to.z - from.z) > MOVED_EPSILON
    avatar.position.x = to.x
    avatar.position.z = to.z

    if (input.x !== 0 || input.y !== 0) {
      avatar.rotation.y = dampAngle(avatar.rotation.y, facingAngle(input), TURN_SMOOTHING, delta)
    }
    const animState = moved ? 'WALK' : 'IDLE'
    // 조이스틱을 조금만 기울이면 천천히 걷는다. 걷기 애니메이션도 그만큼 느리게 틀어 발이 미끄러져 보이지 않게 한다.
    play(animState, moved ? Math.hypot(input.x, input.y) : 1)
    // 다른 사람 화면에 알린다. 보내는 간격과 멈출 때 바로 보내기는 world/sync가 정한다. 처음 자리를 정하기 전이면 미룬다.
    if (placing && !spawn.ready) return
    reportMyPose({ x: to.x, z: to.z, rotY: avatar.rotation.y, animState })
  }, -1)

  return (
    <group ref={avatarRef}>
      <primitive object={model} scale={CHARACTER_SCALE} />
      {nickname && (
        <Nameplate
          nickname={nickname}
          headTop={headTop}
          speaker="me"
          audience={meetingRole === 'audience'}
        />
      )}
      <AvatarVideo show={showsVideo} userId={myUserId} mine headTop={headTop} />
      <SpeechBubble
        text={bubble}
        typing={typing}
        headTop={headTop}
        lift={showsVideo ? presenterVideoHeight() : 0}
      />
      {/* 위쪽 화살표가 말풍선과 같은 자리라 말풍선이나 "• • •"가 떠 있는 동안에는 비켜 준다. */}
      <MoveGuide show={moveGuide && bubble === null && !typing} />
    </group>
  )
}
