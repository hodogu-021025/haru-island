import { Instance, Instances } from '@react-three/drei'

const RADIUS = 0.34
const HEIGHT = 0.06
/** 원기둥을 몇 각형으로 그릴지. 키트의 로우폴리 모양에 맞춰 낮게 둔다. */
const SEGMENTS = 14

/**
 * 땅에 놓인 둥근 방석 여러 개를 한 번에 그린다 (인스턴싱). 낮아서 밟고 서며 막지 않는다 (이야기 탁자의 둘레, 연설 단상 앞).
 *
 * @param seats 방석 자리 (섬 좌표)
 * @param colors 방석 색. seats의 순서대로 쓰고, 모자라면 처음부터 다시 쓴다
 */
export function Cushions({
  seats,
  colors,
}: {
  seats: readonly { x: number; z: number }[]
  colors: readonly string[]
}) {
  return (
    <Instances limit={seats.length} receiveShadow>
      <cylinderGeometry args={[RADIUS, RADIUS, HEIGHT, SEGMENTS]} />
      <meshStandardMaterial roughness={1} />
      {seats.map((seat, index) => (
        <Instance
          key={index}
          position={[seat.x, HEIGHT / 2, seat.z]}
          color={colors[index % colors.length]}
        />
      ))}
    </Instances>
  )
}
