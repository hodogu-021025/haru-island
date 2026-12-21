import { Instance, Instances, Text } from '@react-three/drei'
import { Suspense } from 'react'
import { FONT_URL } from '../assets'
import { MEETING_SEATS, MEETING_TABLE } from './islandLayout'

/*
 * 회의 탁자 (specs/world.md "회의 탁자"). 지형 키트에 탁자 모델이 없어서 원기둥으로 만든다 (게시판과 같은 방식).
 * 나무 색은 게시판(NoticeBoard.tsx)과 맞추고, 방석은 풀 위에서 눈에 띄게 게시판 일정 칸의 주황과 종이의 크림색을 번갈아 쓴다.
 * 크기는 m 단위다. 상판의 반지름은 막는 반지름(MEETING_TABLE.radius)과 같다.
 */

const WOOD = '#b8673f'
const WOOD_DARK = '#8f4b2c'
const RUNNER = '#fffdf9'
const LABEL = '#3d7a52'
const CUSHIONS = ['#e7a65a', '#f6e6c4'] as const

const TOP_Y = 0.78
const TOP_THICKNESS = 0.1
const LEG_RADIUS = 0.16
const BASE_RADIUS = 0.46
const BASE_HEIGHT = 0.08
const CUSHION_RADIUS = 0.34
const CUSHION_HEIGHT = 0.06
/** 원기둥을 몇 각형으로 그릴지. 키트의 로우폴리 모양에 맞춰 낮게 둔다. */
const SEGMENTS = 14

/**
 * 섬 가운데의 둥근 탁자와 둘레의 방석 6개. 탁자는 아바타가 지나가지 못하고(islandLayout.ts의 BLOCKERS), 방석은 낮아서 밟고 선다.
 * 탁자 곁에 서면 회의에 들어간 것으로 본다 (meeting/MeetingBadge.tsx).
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
      {/* 상판 가운데의 흰 깔개와 글자. 머리 위 이름표로 띄우면 둘러선 사람들의 이름표와 겹쳐서, 게시판처럼 겉면에 적는다. */}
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
      {/* 글꼴을 받는 동안 글자만 늦게 나오게 따로 기다린다 */}
      <Suspense fallback={null}>
        <Text
          font={FONT_URL}
          fontSize={0.3}
          color={LABEL}
          position={[0, TOP_Y + TOP_THICKNESS / 2 + 0.014, 0]}
          rotation={[-Math.PI / 2, 0, 0]}
          anchorX="center"
          anchorY="middle"
        >
          회의
        </Text>
      </Suspense>
    </group>
  )
}
