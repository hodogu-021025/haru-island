import { useFrame, useThree } from '@react-three/fiber'
import { useLayoutEffect, useRef, type RefObject } from 'react'
import { Matrix4, Quaternion, Vector3, type Camera, type Object3D } from 'three'
import { peopleArea, useMeetingStore } from '../meetingStore'
import { damp, frameDelta } from '../movement'
import { MEETING_OUTER_SEAT, PODIUM } from '../terrain/islandLayout'
import { CAMERA_OFFSET } from './cameraOffset'

/** 카메라가 아바타를 따라가는 빠르기. 클수록 바로 붙고, 작을수록 늦게 따라온다. */
const FOLLOW_SMOOTHING = 6
/** 구도를 바꿀 때(따라가기 ↔ 회의 구도) 카메라가 옮겨 가고 도는 빠르기. 따라가기보다 느려서 넘어가는 것이 눈에 보인다. */
const VIEW_SMOOTHING = 3.5

/*
 * 회의 구도 (specs/world.md "회의 구도"): 참여자들 뒤(남쪽)에서 연설 단상을 정면으로 바라본다. 위에서 내려다보지 않고 낮게(약 17°) 봐서,
 * 화면 위쪽에 연설대와 카메라를 보고 선 발표자가, 아래쪽에 등을 보인 참여자들이 크게 온다 (객석에서 무대를 보는 모습).
 * 화면 오른쪽 위에 캘린더가 펴져 있으면 사람들을 그 왼쪽으로 모은다
 * (얼마나 남는지는 회의 줄이 캘린더의 실제 자리를 재서 알려 준다: MeetingHud, WorldPage.module.css의 .meetingCalendar).
 * 연설대의 정면이 남쪽이라서(islandLayout.ts의 PODIUM) 카메라도 남쪽에 둔다.
 */
/** 카메라가 바라보는 점이 연설대에서 정면(남쪽)으로 떨어진 거리 (m). 연설대와 카메라 쪽 참여자 줄 사이다. */
const LOOK_FORWARD = 1.2
/**
 * 카메라가 바라보는 점. 조금 높은 곳을 봐서, 위로는 발표자 머리 위의 영상까지, 아래로는 카메라 쪽 참여자의 몸까지
 * 화면에 들어온다.
 */
const MEETING_CENTER = new Vector3(PODIUM.x, 1.4, PODIUM.z + LOOK_FORWARD)
/** 바라보는 점에서 카메라 쪽으로의 방향: 정남쪽으로, 땅에서 약 17° 위. 옆으로는 돌지 않아서 연설대가 정면으로 보인다. */
const MEETING_DIRECTION = new Vector3(0, 0.3, 1).normalize()
/** 화면에서 오른쪽이 되는 땅 위의 방향 (동쪽). 사람들을 옆으로 모을 때 바라보는 점을 이쪽으로 민다 (음수면 반대쪽). */
const MEETING_RIGHT = new Vector3(1, 0, 0)
/** 방석 가운데에서 벌린 팔 끝까지 (m). */
const ARM_REACH = 0.65
/**
 * 가로로 화면에 들어와야 하는 것: 참여자 가운데 화면 양 끝에 오는 자리 (MEETING_OUTER_SEAT). halfWidth는 가운데에서 그 자리의 팔 끝까지이고,
 * nearerBy는 그 자리가 바라보는 점보다 카메라에 가까운 거리다 (m). 가까운 것일수록 화면에서 넓게 보여서, 이 자리가 들어오면
 * 그 뒤의 연설대는 다 들어온다.
 */
const MEETING_NEAR_ROW = {
  halfWidth: MEETING_OUTER_SEAT.side + ARM_REACH,
  nearerBy: MEETING_OUTER_SEAT.forward - LOOK_FORWARD,
} as const
/**
 * 카메라 거리의 범위 (m, 바라보는 점에서). min은 넓은 화면에서의 기본 거리다: 카메라가 참여자 머리보다 높이(약 2.9m) 올라가서
 * 가운데 두 참여자의 머리 사이로 연설대와 발표자가 보인다. 세로로 긴 화면이나 캘린더를 편 화면에서는 바깥 자리가 들어오도록
 * 멀어지는데, 섬 끝(z 14)을 넘어가지 않게 max로 막는다 (max면 카메라가 z 12.4쯤).
 */
const MEETING_DISTANCE = { min: 5.3, max: 14 }

/** 원근 카메라가 아닐 때 쓰는 화각 (도). 섬 화면의 카메라는 늘 원근 카메라(45°)라 실제로는 쓰이지 않는다. */
const FALLBACK_FOV = 45
/** 카메라 각도가 목표와 이만큼 안으로 들어오면 다 돈 것으로 본다 (라디안). */
const TURN_SETTLED_RAD = 0.001

const UP = new Vector3(0, 1, 0)
// 매 프레임 새로 만들지 않게 하나씩 두고 다시 쓴다.
const lookAt = new Vector3()
const goalPosition = new Vector3()
const goalQuaternion = new Quaternion()
const lookMatrix = new Matrix4()

/**
 * 회의 구도의 카메라 자리와 각도를 모듈의 goalPosition·goalQuaternion에 적는다 (매 프레임 새 객체를 만들지 않으려고 돌려주지 않는다).
 *
 * @param aspect 화면 가로 ÷ 세로
 * @param area 화면 가로 중 사람들이 쓸 자리 (meetingStore의 peopleArea). 왼쪽의 참석자 칸과 오른쪽의 캘린더를 뺀 곳이고,
 *   사람들이 그 안에 다 들어오게 멀어지면서 고개를 옆으로 돌려 그 가운데로 모은다
 */
function aimAtMeeting(camera: Camera, aspect: number, area: { left: number; right: number }) {
  const fov = 'fov' in camera && typeof camera.fov === 'number' ? camera.fov : FALLBACK_FOV
  const tanHalf = Math.tan((fov * Math.PI) / 360)
  // 화면 가로의 반이 보이는 기울기(tan)와, 화면 가운데에서 쓸 자리의 왼쪽 끝·오른쪽 끝까지의 기울기.
  const tanHalfWidth = tanHalf * aspect
  const tanLeft = (1 - 2 * area.left) * tanHalfWidth
  const tanRight = (2 * area.right - 1) * tanHalfWidth
  // 쓸 자리의 가운데로 사람들을 모으려고 고개를 돌리는 기울기. 양수면 오른쪽으로 돌려 사람들이 왼쪽으로 간다.
  const tanTurn = (tanLeft - tanRight) / 2
  // 바깥 자리는 바라보는 점보다 카메라에 가까워서, 그 자리까지의 거리로 가로가 들어오는지 잰다. 고개를 돌리면 양 끝이 똑같이 밀리지
  // 않으므로(돌린 뒤의 기울기 = (기울기 ± tanTurn) / (1 ∓ 기울기 × tanTurn)) 왼쪽 끝과 오른쪽 끝을 따로 재서 더 좁은 쪽에 맞춘다.
  const reach = Math.min(
    (tanLeft - tanTurn) / (1 + tanTurn * tanLeft),
    (tanRight + tanTurn) / (1 - tanTurn * tanRight),
  )
  const fit = MEETING_NEAR_ROW.halfWidth / reach + MEETING_NEAR_ROW.nearerBy
  const distance = Math.min(Math.max(fit, MEETING_DISTANCE.min), MEETING_DISTANCE.max)
  // 바라보는 점을 옆으로 밀어 고개를 돌린다. 카메라 자리는 옮기지 않는다: 카메라가 연설대의 정면에서 벗어나면 앞에 선 참여자가
  // 연설대 앞으로 겹쳐 보인다 (가까운 사람일수록 화면에서 더 많이 밀린다).
  const shift = tanTurn * distance
  goalPosition.copy(MEETING_CENTER).addScaledVector(MEETING_DIRECTION, distance)
  lookAt.copy(MEETING_CENTER).addScaledVector(MEETING_RIGHT, shift)
  // 카메라는 −z 쪽을 본다. Matrix4.lookAt(눈, 대상)이 그 기준의 회전을 만든다.
  goalQuaternion.setFromRotationMatrix(lookMatrix.lookAt(goalPosition, lookAt, UP))
}

/**
 * 섬 화면의 카메라.
 *
 * - 평소: 고정 쿼터뷰. 각도는 처음에 한 번만 정하고 회전하지 않으며, 위치만 "아바타 위치 + CAMERA_OFFSET"을 부드럽게 따라간다.
 *   매 프레임 lookAt을 다시 부르면 따라가는 동안 각도가 조금씩 흔들려서 부르지 않는다.
 * - 회의 구도(meetingStore의 view가 있음): 아바타를 따라가지 않고 연설 단상을 비추는 정해진 자리로 옮겨 가 그쪽을 본다.
 *   끝나면 다시 아바타를 따라가며 처음 각도로 돌아온다. 넘어가는 동안 위치와 각도를 함께 부드럽게 바꾼다.
 */
export function FollowCamera({ targetRef }: { targetRef: RefObject<Object3D | null> }) {
  const camera = useThree((state) => state.camera)
  // 따라가는 동안의 각도. 회의 구도에서 돌아올 때 이 각도로 되돌린다.
  const followQuaternion = useRef(new Quaternion())

  useLayoutEffect(() => {
    const target = targetRef.current?.position ?? { x: 0, y: 0, z: 0 }
    camera.position.set(
      target.x + CAMERA_OFFSET.x,
      target.y + CAMERA_OFFSET.y,
      target.z + CAMERA_OFFSET.z,
    )
    camera.lookAt(target.x, target.y, target.z)
    followQuaternion.current.copy(camera.quaternion)
  }, [camera, targetRef])

  // 카메라는 useThree 값을 고치지 않고 useFrame이 넘겨주는 state에서 꺼내 쓴다 (react-hooks/immutability).
  useFrame(({ camera, size }, rawDelta) => {
    const target = targetRef.current
    if (!target) return
    const delta = frameDelta(rawDelta)
    const from = camera.position
    const { view, tilesEdge, calendarEdge } = useMeetingStore.getState()
    const inMeeting = view !== null

    if (inMeeting) {
      aimAtMeeting(camera, size.width / size.height, peopleArea(tilesEdge, calendarEdge))
    } else {
      const to = target.position
      goalPosition.set(to.x + CAMERA_OFFSET.x, to.y + CAMERA_OFFSET.y, to.z + CAMERA_OFFSET.z)
      goalQuaternion.copy(followQuaternion.current)
    }

    // 각도가 다 돌아온 뒤에는 평소 빠르기로 따라간다. 구도를 바꾸는 중에는 위치도 각도와 같은 빠르기로 옮겨 함께 움직여 보이게 한다.
    const turning = camera.quaternion.angleTo(goalQuaternion) > TURN_SETTLED_RAD
    const smoothing = inMeeting || turning ? VIEW_SMOOTHING : FOLLOW_SMOOTHING
    from.set(
      damp(from.x, goalPosition.x, smoothing, delta),
      damp(from.y, goalPosition.y, smoothing, delta),
      damp(from.z, goalPosition.z, smoothing, delta),
    )
    if (turning) camera.quaternion.slerp(goalQuaternion, 1 - Math.exp(-VIEW_SMOOTHING * delta))
    else camera.quaternion.copy(goalQuaternion)
  })

  return null
}
