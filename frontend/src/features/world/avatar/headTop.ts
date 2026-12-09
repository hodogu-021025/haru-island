import { Box3, Vector3, type Object3D } from 'three'

/**
 * 모델의 기준점(발)에서 머리 꼭대기까지 높이 (m, 장면에 그릴 배율 scale을 곱한 값).
 *
 * 캐릭터마다 키가 달라서(원래 0.66~0.84) 한 값으로 정하지 않고 모델에서 잰다. 모델이 이미 장면에 붙어 배율·위치가 바뀌었을 수
 * 있어서, 잰 값에서 모델 자신의 위치와 배율을 덜어 낸 뒤 scale을 곱한다.
 */
export function headTopOf(model: Object3D, scale: number): number {
  const box = new Box3().setFromObject(model)
  const origin = new Vector3().setFromMatrixPosition(model.matrixWorld)
  const ownScale = model.getWorldScale(new Vector3()).y
  return ((box.max.y - origin.y) / ownScale) * scale
}
