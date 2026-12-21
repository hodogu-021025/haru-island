import { Clone, Instance, Instances } from '@react-three/drei'
import { useModel } from '../assets'
import { MEETING_SEATS, MEETING_TABLE } from './islandLayout'

/*
 * 회의 탁자 (specs/world.md "회의 탁자"). 지형 키트에 탁자 모델이 없어서 원기둥으로 만든다 (게시판과 같은 방식).
 * 나무 색은 게시판(NoticeBoard.tsx)과 맞추고, 방석은 풀 위에서 눈에 띄게 게시판 일정 칸의 주황과 종이의 크림색을 번갈아 쓴다.
 * 탁자 북쪽의 파란 방석은 회의 구도에서 발표자가 서는 자리다.
 * 상판 가운데에는 꽃병을 둔다: 병은 원기둥으로 만들고, 꽃은 섬에 심은 키 큰 꽃(flowersTall) 모델을 작게 줄여 꽂는다.
 * 크기는 m 단위다. 상판의 반지름은 막는 반지름(MEETING_TABLE.radius)과 같다.
 */

const WOOD = '#b8673f'
const WOOD_DARK = '#8f4b2c'
const RUNNER = '#fffdf9'
const VASE = '#4a7fa0'
const VASE_RIM = '#6f9db9'
const ORANGE = '#e7a65a'
const CREAM = '#f6e6c4'
/**
 * 방석 색 (MEETING_SEATS와 같은 순서). 발표자 방석(맨 앞, 270°)은 꽃병과 같은 파랑으로 구별하고, 참여자 방석(90°·150°·30°·210°·330°)은
 * 탁자 둘레를 따라 주황과 크림이 번갈아 오게 한다: 30° 주황, 90° 크림, 150° 주황, 210° 크림, (270° 파랑), 330° 크림.
 */
const CUSHIONS = [VASE, CREAM, ORANGE, ORANGE, CREAM, CREAM] as const

const TOP_Y = 0.78
const TOP_THICKNESS = 0.1
const LEG_RADIUS = 0.16
const BASE_RADIUS = 0.46
const BASE_HEIGHT = 0.08
const CUSHION_RADIUS = 0.34
const CUSHION_HEIGHT = 0.06
/** 원기둥을 몇 각형으로 그릴지. 키트의 로우폴리 모양에 맞춰 낮게 둔다. */
const SEGMENTS = 14
const VASE_HEIGHT = 0.26
/** 꽃병은 아래가 넓고 위가 좁다 (반지름, m). */
const VASE_BOTTOM_RADIUS = 0.13
const VASE_TOP_RADIUS = 0.09
/** 꽃 모델을 줄이는 배율. 섬에 심은 꽃은 MODEL_SCALE(2)로 약 1m인데, 병에 꽂을 만큼(약 0.45m) 줄인다. */
const FLOWER_SCALE = 0.9
/** 줄기 아랫부분이 병 속에 잠기게 병 입구에서 이만큼 내려 꽂는다 (m). */
const FLOWER_SINK = 0.1

/**
 * 섬 가운데 조금 남쪽의 둥근 탁자와 둘레의 방석 6개. 탁자는 아바타가 지나가지 못하고(islandLayout.ts의 BLOCKERS), 방석은 낮아서 밟고 선다.
 * 탁자 곁에 서면 회의에 들어간 것으로 본다 (meeting.ts).
 */
export function MeetingTable() {
  const legHeight = TOP_Y - TOP_THICKNESS / 2 - BASE_HEIGHT
  return (
    <group position={[MEETING_TABLE.x, 0, MEETING_TABLE.z]}>
      <mesh position={[0, BASE_HEIGHT / 2, 0]} castShadow receiveShadow>
        <cylinderGeometry args={[BASE_RADIUS, BASE_RADIUS, BASE_HEIGHT, SEGMENTS]} />
        <meshStandardMaterial color={WOOD_DARK} roughness={0.9} />
      </mesh>
      <mesh position={[0, BASE_HEIGHT + legHeight / 2, 0]} castShadow>
        <cylinderGeometry args={[LEG_RADIUS, LEG_RADIUS, legHeight, SEGMENTS]} />
        <meshStandardMaterial color={WOOD_DARK} roughness={0.9} />
      </mesh>
      <mesh position={[0, TOP_Y, 0]} castShadow receiveShadow>
        <cylinderGeometry
          args={[MEETING_TABLE.radius, MEETING_TABLE.radius - 0.06, TOP_THICKNESS, SEGMENTS]}
        />
        <meshStandardMaterial color={WOOD} roughness={0.9} />
      </mesh>
      {/* 상판 가운데의 흰 깔개. 그 위에 꽃병을 올린다. */}
      <mesh position={[0, TOP_Y + TOP_THICKNESS / 2 + 0.006, 0]} receiveShadow>
        <cylinderGeometry
          args={[MEETING_TABLE.radius * 0.55, MEETING_TABLE.radius * 0.55, 0.012, SEGMENTS]}
        />
        <meshStandardMaterial color={RUNNER} roughness={1} />
      </mesh>
      {/* 방석 6개를 한 번에 그린다 (인스턴싱) */}
      <Instances limit={MEETING_SEATS.length} receiveShadow>
        <cylinderGeometry args={[CUSHION_RADIUS, CUSHION_RADIUS, CUSHION_HEIGHT, SEGMENTS]} />
        <meshStandardMaterial roughness={1} />
        {MEETING_SEATS.map((seat, index) => (
          <Instance
            key={index}
            position={[seat.x - MEETING_TABLE.x, CUSHION_HEIGHT / 2, seat.z - MEETING_TABLE.z]}
            color={CUSHIONS[index % CUSHIONS.length]}
          />
        ))}
      </Instances>
      <FlowerVase y={TOP_Y + TOP_THICKNESS / 2 + 0.012} />
    </group>
  )
}

/**
 * 탁자 가운데의 꽃병. 병 입구에는 밝은 테를 두르고, 꽃은 섬의 키 큰 꽃 모델을 줄여 꽂는다.
 *
 * @param y 병 바닥의 높이 (깔개 윗면, m)
 */
function FlowerVase({ y }: { y: number }) {
  const { scene } = useModel('flowersTall')
  return (
    <group position={[0, y, 0]}>
      <mesh position={[0, VASE_HEIGHT / 2, 0]} castShadow receiveShadow>
        <cylinderGeometry args={[VASE_TOP_RADIUS, VASE_BOTTOM_RADIUS, VASE_HEIGHT, SEGMENTS]} />
        <meshStandardMaterial color={VASE} roughness={0.5} />
      </mesh>
      <mesh position={[0, VASE_HEIGHT, 0]} castShadow>
        <cylinderGeometry args={[VASE_TOP_RADIUS + 0.02, VASE_TOP_RADIUS + 0.02, 0.03, SEGMENTS]} />
        <meshStandardMaterial color={VASE_RIM} roughness={0.5} />
      </mesh>
      <Clone
        object={scene}
        position={[0, VASE_HEIGHT - FLOWER_SINK, 0]}
        scale={FLOWER_SCALE}
        castShadow
      />
    </group>
  )
}
