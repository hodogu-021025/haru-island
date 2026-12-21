import type { Position } from '../movement'
import { slideStep } from '../movement'
import { AVATAR_RADIUS } from '../terrain/islandLayout'

/** 땅 위에서 본 다른 몸 하나 (다른 섬원의 아바타, 섬지기). 원으로 본다. */
export type Body = { x: number; z: number; radius: number }

/** 서 있던 자리에서 이보다 덜 멀어졌으면 다가간 것으로 본다 (m). 계산 오차로 겹친 몸에서 못 빠져나오지 않게 한다. */
const DISTANCE_EPSILON = 1e-6

/**
 * 내 아바타가 from에서 (x, z)로 가도 다른 몸과 겹치지 않는지 판정하는 함수 (specs/world.md "다른 섬원·섬지기와 겹치지 않기").
 * 각 화면이 자기 아바타만 막으므로, 서로의 화면에서 모두 같은 거리에서 멈춘다.
 *
 * 이미 겹쳐 있는 몸(섬을 옮겨 들어옴, 둘이 동시에 부딪힘, 섬지기에게 밀릴 곳이 없음)에서는 멀어지는 걸음만 막지 않는다.
 * 그래야 겹친 채로 갇히지 않고 걸어 나온다.
 */
export function clearOfBodies(
  from: Position,
  bodies: readonly Body[],
): (x: number, z: number) => boolean {
  return (x, z) =>
    bodies.every((body) => {
      const reach = body.radius + AVATAR_RADIUS
      const next = Math.hypot(x - body.x, z - body.z)
      return (
        next >= reach || next >= Math.hypot(from.x - body.x, from.z - body.z) - DISTANCE_EPSILON
      )
    })
}

/**
 * 다가온 몸(걸어오는 섬지기)에 겹쳤으면 비켜선 자리. 겹치지 않았으면 그대로 돌려준다.
 *
 * - 몸이 걸어가는 앞쪽에 있으면 **옆으로만** 비켜선다. 몸에서 곧장 멀어지게 밀면 정면에 선 아바타가 몸 앞에 붙은 채 길 끝까지 밀려간다.
 *   한가운데(옆으로 치우침 없음)에 있으면 걸어가는 쪽의 왼쪽으로 비켜선다.
 * - 뒤나 옆에 있거나, 몸이 멈춰 있으면(heading null) 몸 반대쪽으로 민다. 한가운데에 서 있으면 화면 앞쪽(+z)으로 민다.
 * - 밀 때도 canStandAt으로 축마다 막아서 나무·땅 끝을 넘지 않는다. 밀 곳이 없으면 겹친 채로 둔다 (그 뒤 걸어서 빠져나올 수 있다).
 *
 * @param heading 몸이 이번 프레임에 걸어간 방향 (길이 1). 멈춰 있으면 null
 */
export function pushOutOf(
  position: Position,
  body: Body,
  heading: Position | null,
  canStandAt: (x: number, z: number) => boolean,
): Position {
  const reach = body.radius + AVATAR_RADIUS
  const dx = position.x - body.x
  const dz = position.z - body.z
  const distance = Math.hypot(dx, dz)
  if (distance >= reach) return position
  if (heading) {
    const along = dx * heading.x + dz * heading.z
    if (along > 0) {
      // 걸어가는 쪽의 왼쪽 직각 (-z가 화면 위, +x가 오른쪽인 땅에서 (x, z) → (z, -x)).
      const leftX = heading.z
      const leftZ = -heading.x
      const side = dx * leftX + dz * leftZ
      const sign = side < 0 ? -1 : 1
      // 앞뒤 거리는 그대로 두고, 옆으로 몸 둘레(reach)에 닿을 만큼만 비켜선다.
      const needed = Math.sqrt(reach * reach - along * along) - Math.abs(side)
      return slideStep(position, sign * leftX * needed, sign * leftZ * needed, canStandAt)
    }
  }
  const [nx, nz] = distance > DISTANCE_EPSILON ? [dx / distance, dz / distance] : [0, 1]
  const push = reach - distance
  return slideStep(position, nx * push, nz * push, canStandAt)
}
