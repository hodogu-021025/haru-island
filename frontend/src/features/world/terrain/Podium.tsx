import { Instance, Instances } from '@react-three/drei'
import { MEETING_AUDIENCE_SEATS, PODIUM, PODIUM_SPEAKER_BACK } from './islandLayout'

/*
 * 연설 단상 (specs/world.md "연설 단상"): 낮은 마루 위에 마이크가 달린 연설대가 서 있다. 지형 키트에 모델이 없어서 상자와 원기둥으로 만든다
 * (게시판·이야기 탁자와 같은 방식). 연설대의 나무 색은 게시판(NoticeBoard.tsx)과, 방석의 주황·크림은 이야기 탁자의 방석과 맞춘다. 크기는 m 단위다.
 *
 * 이 파일 안에서는 +z가 정면(듣는 사람 쪽)이고 −z가 말하는 사람이 서는 쪽이다. 캐릭터는 머리가 커서 얼굴이 낮다(입이 땅에서 약 0.65m).
 * 그래서 연설대는 가슴 높이(0.5m쯤), 마이크 머리는 0.7m쯤이다.
 */

const WOOD = '#b8673f'
const WOOD_DARK = '#8f4b2c'
const DECK_WOOD = '#dcb58a'
const PANEL = '#f3e3c3'
const MAT = '#4a7fa0'
const METAL = '#2b2d31'
const METAL_LIGHT = '#8a9099'
/** 참여자 방석 색 (MEETING_AUDIENCE_SEATS의 순서: 가운데 둘, 바깥 둘, 다섯째). 화면 왼쪽부터 주황·크림·주황·크림으로 번갈아 온다. */
const CUSHIONS = ['#f6e6c4', '#e7a65a', '#e7a65a', '#f6e6c4', '#f6e6c4'] as const
const CUSHION_RADIUS = 0.34
const CUSHION_HEIGHT = 0.06

/** 마루: 낮아서 밟고 선다 (방석과 같은 높이). 연설대 뒤(−z)로 길게 깔아 말하는 사람이 그 위에 선다. */
const DECK = { width: 2.4, depth: 1.9, height: 0.06, centerZ: -0.35 } as const
/** 마루 둘레에 살짝 보이는 어두운 테의 너비. */
const DECK_TRIM = 0.06
/** 말하는 사람(회의의 발표자)이 서는 자리의 발판. 발표자 자리(islandLayout.ts의 MEETING_PRESENTER_SEAT)와 같은 곳이다. */
const MAT_Z = -PODIUM_SPEAKER_BACK
const MAT_RADIUS = 0.36

const PLINTH = { width: 0.84, height: 0.04, depth: 0.42 } as const
const BODY = { width: 0.72, height: 0.4, depth: 0.3 } as const
/** 윗판: 정면 쪽이 높게 기울어서 말하는 사람이 원고를 내려다본다. */
const DESK = { width: 0.9, thickness: 0.04, depth: 0.46, tilt: 0.3 } as const

const BODY_BOTTOM = DECK.height + PLINTH.height
const BODY_TOP = BODY_BOTTOM + BODY.height
const DESK_Y = BODY_TOP + 0.03

/**
 * 마이크 목이 윗판에서 솟는 자리(정면 쪽 끝)와 말하는 사람 쪽으로 눕는 각도 (라디안). 멀리서도 마이크로 보이게 크게 만들고, 많이 눕혀서
 * 머리가 입 높이를 넘지 않게 한다. 머리 끝은 연설대 가운데에서 0.2m 뒤라, 0.68m 뒤에 멈추는 사람의 몸에 닿지 않는다.
 */
const MIC_BASE_Z = 0.17
const MIC_TILT = 1.1
const MIC_NECK_LENGTH = 0.08
const MIC_HANDLE_LENGTH = 0.18
const MIC_HEAD_RADIUS = 0.095

/**
 * 연설 단상. 마루, 발판, 연설대(받침·몸통·기운 윗판·정면의 밝은 판), 윗판의 마이크, 그리고 연설대 앞의 참여자 방석 5개로 이루어진다.
 * 연설대만 아바타가 지나가지 못하고(islandLayout.ts의 BLOCKERS), 마루·발판·방석은 밟고 선다.
 * 회의 구도에서 발표자는 발판에, 참여자는 방석에 선다 (meeting.ts).
 */
export function Podium() {
  return (
    <>
      <PodiumStand />
      {/* 참여자 방석 5개를 한 번에 그린다 (인스턴싱). 자리가 섬 좌표라 연설대의 group 밖에 둔다. */}
      <Instances limit={MEETING_AUDIENCE_SEATS.length} receiveShadow>
        <cylinderGeometry args={[CUSHION_RADIUS, CUSHION_RADIUS, CUSHION_HEIGHT, 14]} />
        <meshStandardMaterial roughness={1} />
        {MEETING_AUDIENCE_SEATS.map((seat, index) => (
          <Instance
            key={index}
            position={[seat.x, CUSHION_HEIGHT / 2, seat.z]}
            color={CUSHIONS[index % CUSHIONS.length]}
          />
        ))}
      </Instances>
    </>
  )
}

function PodiumStand() {
  return (
    <group position={[PODIUM.x, 0, PODIUM.z]} rotation={[0, PODIUM.rotation, 0]}>
      <mesh position={[0, DECK.height / 4, DECK.centerZ]} receiveShadow>
        <boxGeometry
          args={[DECK.width + DECK_TRIM * 2, DECK.height / 2, DECK.depth + DECK_TRIM * 2]}
        />
        <meshStandardMaterial color={WOOD_DARK} roughness={0.9} />
      </mesh>
      <mesh position={[0, DECK.height / 2, DECK.centerZ]} castShadow receiveShadow>
        <boxGeometry args={[DECK.width, DECK.height, DECK.depth]} />
        <meshStandardMaterial color={DECK_WOOD} roughness={0.9} />
      </mesh>
      <mesh position={[0, DECK.height + 0.006, MAT_Z]} receiveShadow>
        <cylinderGeometry args={[MAT_RADIUS, MAT_RADIUS, 0.012, 24]} />
        <meshStandardMaterial color={MAT} roughness={0.9} />
      </mesh>

      <mesh position={[0, DECK.height + PLINTH.height / 2, 0]} castShadow receiveShadow>
        <boxGeometry args={[PLINTH.width, PLINTH.height, PLINTH.depth]} />
        <meshStandardMaterial color={WOOD_DARK} roughness={0.9} />
      </mesh>
      <mesh position={[0, BODY_BOTTOM + BODY.height / 2, 0.02]} castShadow receiveShadow>
        <boxGeometry args={[BODY.width, BODY.height, BODY.depth]} />
        <meshStandardMaterial color={WOOD_DARK} roughness={0.9} />
      </mesh>
      {/* 정면의 밝은 판: 몸통 앞면보다 살짝 앞에 둬서 겹쳐 깜빡이지 않게 한다. */}
      <mesh
        position={[0, BODY_BOTTOM + BODY.height / 2, 0.02 + BODY.depth / 2 + 0.006]}
        receiveShadow
      >
        <boxGeometry args={[BODY.width - 0.2, BODY.height - 0.14, 0.012]} />
        <meshStandardMaterial color={PANEL} roughness={0.9} />
      </mesh>
      <mesh position={[0, DESK_Y, -0.02]} rotation={[-DESK.tilt, 0, 0]} castShadow receiveShadow>
        <boxGeometry args={[DESK.width, DESK.thickness, DESK.depth]} />
        <meshStandardMaterial color={WOOD} roughness={0.9} />
      </mesh>

      {/* 마이크: 윗판 정면 쪽에서 솟아 말하는 사람(−z) 쪽으로 눕는다. 머리가 입 높이(약 0.7m)에 온다. */}
      <group position={[0, DESK_Y + 0.06, MIC_BASE_Z]} rotation={[-MIC_TILT, 0, 0]}>
        <mesh position={[0, MIC_NECK_LENGTH / 2, 0]} castShadow>
          <cylinderGeometry args={[0.02, 0.02, MIC_NECK_LENGTH, 8]} />
          <meshStandardMaterial color={METAL} roughness={0.5} />
        </mesh>
        <mesh position={[0, MIC_NECK_LENGTH + MIC_HANDLE_LENGTH / 2, 0]} castShadow>
          <cylinderGeometry args={[0.055, 0.042, MIC_HANDLE_LENGTH, 10]} />
          <meshStandardMaterial color={METAL} roughness={0.5} />
        </mesh>
        <mesh
          position={[0, MIC_NECK_LENGTH + MIC_HANDLE_LENGTH + MIC_HEAD_RADIUS * 0.7, 0]}
          castShadow
        >
          <sphereGeometry args={[MIC_HEAD_RADIUS, 12, 10]} />
          <meshStandardMaterial color={METAL_LIGHT} roughness={0.4} metalness={0.3} />
        </mesh>
      </group>
    </group>
  )
}
