/**
 * 펫이 주인 아바타를 따라다니는 계산. 화면·three.js와 떨어진 순수 함수다 (movement.ts와 같은 기준: 1단위 = 1m, 모델 정면 +z).
 *
 * 펫 위치는 서버에 보내지 않는다. 화면마다 주인 아바타(내 아바타든 다른 섬원의 아바타든)를 보고 같은 규칙으로 따로 계산한다
 * (specs/world.md "펫").
 */
import type { PetAnimState } from './usePet'
import { facingToward, slideStep, type Position } from '../movement'

export const PET_FOLLOW = {
  /** 주인에서 펫이 서는 자리까지의 거리 (m). */
  slotDistance: 1.3,
  /** 쉬고 있다가 주인이 이보다 멀어지면 따라가기 시작한다 (m). slotDistance보다 커야 자리에 선 뒤 바로 다시 걷지 않는다. */
  startDistance: 2,
  /** 쉬고 있는데 주인이 이보다 가까이 오면(주인이 펫 위로 걸어옴) 비켜서 자리로 간다 (m). 그대로 두면 아바타 몸속에 서 있게 된다. */
  tooCloseDistance: 0.7,
  /** 자리에서 이만큼 안이면 도착한 것으로 본다 (m). */
  arriveDistance: 0.15,
  /** 주인이 이보다 멀면 뛴다 (m). */
  runDistance: 4.5,
  /** 뛰다가 주인이 이보다 가까워지면 다시 걷는다 (m). runDistance와 떨어뜨려서 그 근처에서 뛰기·걷기가 매 프레임 바뀌지 않게 한다. */
  walkAgainDistance: 4,
  /** 걷는 속도 (m/s). 주인(4m/s)보다 조금 빨라야 걸어서도 따라붙는다. */
  walkSpeed: 4.4,
  /** 뛰는 속도 (m/s). */
  runSpeed: 7.5,
  /** 주인이 이보다 멀어지면(순간이동, 다시 입장 등) 걸어가지 않고 주인 옆으로 옮긴다 (m). */
  teleportDistance: 9,
  /** 따라가는데 이만큼 못 움직이면(땅 모양에 막힘) 주인 옆으로 옮긴다 (초). */
  stuckSeconds: 1.2,
  /** 주인이 이보다 느리면 멈춘 것으로 본다 (m/s). */
  ownerStillSpeed: 0.1,
} as const

/** 자리 후보의 방향 (주인이 바라보는 쪽 기준, 라디안). 뒤쪽 옆 → 옆 → 바로 뒤 → 앞쪽 옆 → 앞 순서로 고른다. */
const BEHIND_SIDE = Math.PI - Math.PI / 4
const SIDE = Math.PI / 2
const FRONT_SIDE = Math.PI / 4
const SLOT_ANGLE_PAIRS: readonly (readonly number[])[] = [
  [BEHIND_SIDE, -BEHIND_SIDE],
  [SIDE, -SIDE],
  [Math.PI],
  [FRONT_SIDE, -FRONT_SIDE],
  [0],
]

/** 자리 후보가 하나도 땅 위가 아닐 때(좁은 곳) 이 비율만큼 가까이에서 다시 찾는다. */
const CLOSER_RETRY = 0.6

const MOVED_EPSILON = 0.0001

/** 이보다 가까우면 주인 쪽 방향을 새로 정하지 않는다 (m). */
const MIN_FACING_DISTANCE = 0.05

export interface PetState {
  position: Position
  /** 몸이 바라봐야 할 방향 (라디안). 화면은 이 값으로 부드럽게 돈다. */
  facing: number
  anim: PetAnimState
  /** 따라가는 중인지. 쉬고 있으면 주인이 startDistance보다 멀어질 때까지 그대로 선다. */
  following: boolean
  /** 따라가는데 못 움직인 시간 (초). */
  stuckFor: number
  /** 지난 프레임의 주인 위치. 주인이 움직이는 중인지 볼 때 쓴다. */
  lastOwner: Position
}

type CanStandAt = (x: number, z: number) => boolean

function distance(a: Position, b: Position) {
  return Math.hypot(a.x - b.x, a.z - b.z)
}

/** 펫이 주인을 바라보는 방향. 둘이 거의 겹쳐 방향을 정할 수 없으면 지금 방향을 그대로 둔다 (갑자기 휙 돌지 않게). */
function facingOwner(pet: Position, owner: Position, current: number) {
  return distance(pet, owner) < MIN_FACING_DISTANCE
    ? current
    : facingToward(owner.x - pet.x, owner.z - pet.z)
}

function slotAt(owner: Position, ownerFacing: number, angle: number, radius: number): Position {
  const direction = ownerFacing + angle
  return { x: owner.x + Math.sin(direction) * radius, z: owner.z + Math.cos(direction) * radius }
}

/**
 * 펫이 설 자리. 주인 둘레의 후보 중 설 수 있는 곳(낭떠러지가 아닌 곳)을 고른다. 좌우 한 쌍이면 펫에 가까운 쪽을 먼저 봐서, 주인이 돌
 * 때마다 펫이 반대편으로 건너가지 않게 한다.
 */
export function chooseSlot(
  owner: Position,
  ownerFacing: number,
  pet: Position,
  canStandAt: CanStandAt,
): Position {
  for (const radius of [PET_FOLLOW.slotDistance, PET_FOLLOW.slotDistance * CLOSER_RETRY]) {
    for (const angles of SLOT_ANGLE_PAIRS) {
      const candidates = angles
        .map((angle) => slotAt(owner, ownerFacing, angle, radius))
        .sort((a, b) => distance(a, pet) - distance(b, pet))
      const found = candidates.find((slot) => canStandAt(slot.x, slot.z))
      if (found) return found
    }
  }
  // 주인 둘레가 모두 땅 끝이면(좁은 다리 같은 곳) 펫이 지금 설 수 있으면 그대로, 아니면 주인 자리에 선다.
  return canStandAt(pet.x, pet.z) ? pet : owner
}

/** 처음 나타날 때의 상태. 주인 옆 설 수 있는 자리에 둔다. */
export function initialPetState(
  owner: Position,
  ownerFacing: number,
  canStandAt: CanStandAt,
): PetState {
  const position = chooseSlot(owner, ownerFacing, owner, canStandAt)
  return {
    position,
    facing: ownerFacing,
    anim: 'IDLE',
    following: false,
    stuckFor: 0,
    lastOwner: owner,
  }
}

function placeBeside(
  state: PetState,
  owner: Position,
  ownerFacing: number,
  canStandAt: CanStandAt,
): PetState {
  const position = chooseSlot(owner, ownerFacing, state.position, canStandAt)
  return {
    position,
    facing: facingOwner(position, owner, state.facing),
    anim: 'IDLE',
    following: false,
    stuckFor: 0,
    lastOwner: owner,
  }
}

/**
 * 한 프레임 뒤의 펫 상태. delta는 frameDelta로 자른 값이다.
 *
 * - 쉬는 중: 주인이 startDistance보다 멀어지면 따라가기 시작한다. 그 전까지는 주인 쪽을 보며 선다.
 * - 따라가는 중: 주인 둘레의 설 수 있는 자리로 간다. 멀면 뛴다. 걸음은 땅 끝에서 축마다 막혀 가장자리를 따라 미끄러지므로 섬 밖으로 나가지
 *   않는다. 자리에 닿았고 주인도 멈췄으면 쉰다.
 * - 너무 멀어졌거나, 오래 막혔거나, 설 수 없는 곳에 있으면 주인 옆 설 수 있는 자리로 옮긴다.
 */
export function stepPet(
  state: PetState,
  owner: Position,
  ownerFacing: number,
  delta: number,
  canStandAt: CanStandAt,
): PetState {
  const toOwner = distance(state.position, owner)
  if (toOwner > PET_FOLLOW.teleportDistance || !canStandAt(state.position.x, state.position.z)) {
    return placeBeside(state, owner, ownerFacing, canStandAt)
  }

  const ownerSpeed = delta > 0 ? distance(owner, state.lastOwner) / delta : 0
  const following =
    state.following || toOwner > PET_FOLLOW.startDistance || toOwner < PET_FOLLOW.tooCloseDistance
  if (!following) {
    return {
      ...state,
      facing: facingOwner(state.position, owner, state.facing),
      anim: 'IDLE',
      stuckFor: 0,
      lastOwner: owner,
    }
  }

  const slot = chooseSlot(owner, ownerFacing, state.position, canStandAt)
  const toSlot = distance(state.position, slot)
  if (toSlot <= PET_FOLLOW.arriveDistance && ownerSpeed < PET_FOLLOW.ownerStillSpeed) {
    return {
      ...state,
      facing: facingOwner(state.position, owner, state.facing),
      anim: 'IDLE',
      following: false,
      stuckFor: 0,
      lastOwner: owner,
    }
  }

  const running =
    state.anim === 'RUN' ? toOwner > PET_FOLLOW.walkAgainDistance : toOwner > PET_FOLLOW.runDistance
  const speed = running ? PET_FOLLOW.runSpeed : PET_FOLLOW.walkSpeed
  const step = Math.min(speed * delta, toSlot)
  const dx = toSlot > 0 ? ((slot.x - state.position.x) / toSlot) * step : 0
  const dz = toSlot > 0 ? ((slot.z - state.position.z) / toSlot) * step : 0
  const next = slideStep(state.position, dx, dz, canStandAt)
  const moved = distance(next, state.position)

  // 자리에 거의 붙어서 주인과 함께 걷는 중이면 한 걸음이 아주 작다. 이때는 막힌 것으로 세지 않는다.
  const blocked = moved < MOVED_EPSILON && toSlot > PET_FOLLOW.arriveDistance
  const stuckFor = blocked ? state.stuckFor + delta : 0
  if (stuckFor > PET_FOLLOW.stuckSeconds) {
    return placeBeside(state, owner, ownerFacing, canStandAt)
  }

  return {
    position: next,
    facing:
      moved > MOVED_EPSILON
        ? facingToward(next.x - state.position.x, next.z - state.position.z)
        : state.facing,
    anim: moved > MOVED_EPSILON ? (running ? 'RUN' : 'WALK') : 'IDLE',
    following: true,
    stuckFor,
    lastOwner: owner,
  }
}
