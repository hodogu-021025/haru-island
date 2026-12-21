import { STAGE_MIC, STAGE_SCREEN } from './islandLayout'

/*
 * 발표 무대 (specs/world.md "발표 무대"): 섬 동쪽의 큰 스크린과 그 서북쪽의 스탠드 마이크. 지형 키트에 모델이 없어서 상자와 원기둥으로 만든다
 * (게시판·회의 탁자와 같은 방식). 나무 색은 게시판(NoticeBoard.tsx)과 맞춘다. 크기는 m 단위다.
 * 둘 다 아바타가 지나가지 못한다 (islandLayout.ts의 BLOCKERS).
 */

const WOOD = '#b8673f'
const WOOD_DARK = '#8f4b2c'
const SCREEN_FRAME = '#2f343b'
const SCREEN_SURFACE = '#f7f7f2'
const METAL = '#2b2d31'
const METAL_LIGHT = '#8a9099'

/** 스크린 아래 끝의 높이. 앞에 선 사람(약 1.8m)의 머리 위로 화면이 넉넉히 보인다. */
const SCREEN_BOTTOM = 0.9
const FRAME_DEPTH = 0.12
/** 화면 둘레에 보이는 테의 너비. */
const FRAME_BORDER = 0.14
const POST_SIZE = 0.18
/** 기둥이 스크린 위로 솟는 높이. */
const POST_ABOVE = 0.15
const FOOT_LENGTH = 1.1
const FOOT_HEIGHT = 0.1

/**
 * 큰 스크린. 두 기둥과 발, 어두운 테, 밝은 화면으로 이루어진다. 정면(+z)이 섬 가운데 쪽(서쪽)을 보게 돌려 세운다.
 * 지금은 빈 화면이다 (무엇을 비출지는 아직 정하지 않음).
 */
export function StageScreen() {
  const { width, height } = STAGE_SCREEN
  const centerY = SCREEN_BOTTOM + height / 2
  const postHeight = SCREEN_BOTTOM + height + POST_ABOVE
  const postX = width / 2 + POST_SIZE / 2
  return (
    <group position={[STAGE_SCREEN.x, 0, STAGE_SCREEN.z]} rotation={[0, STAGE_SCREEN.rotation, 0]}>
      {[-postX, postX].map((x) => (
        <group key={x} position={[x, 0, 0]}>
          <mesh position={[0, postHeight / 2, 0]} castShadow receiveShadow>
            <boxGeometry args={[POST_SIZE, postHeight, POST_SIZE]} />
            <meshStandardMaterial color={WOOD_DARK} roughness={0.9} />
          </mesh>
          {/* 넘어지지 않게 앞뒤로 뻗은 발 */}
          <mesh position={[0, FOOT_HEIGHT / 2, 0]} castShadow receiveShadow>
            <boxGeometry args={[POST_SIZE + 0.08, FOOT_HEIGHT, FOOT_LENGTH]} />
            <meshStandardMaterial color={WOOD} roughness={0.9} />
          </mesh>
        </group>
      ))}
      <mesh position={[0, centerY, 0]} castShadow receiveShadow>
        <boxGeometry args={[width, height, FRAME_DEPTH]} />
        <meshStandardMaterial color={SCREEN_FRAME} roughness={0.8} />
      </mesh>
      {/* 화면: 테 앞면보다 살짝 앞에 둬서 겹쳐 깜빡이지 않게 한다. 조명이 어두운 테마(밤바다)에서도 화면으로 보이게 조금 빛을 낸다. */}
      <mesh position={[0, centerY, FRAME_DEPTH / 2 + 0.005]} receiveShadow>
        <planeGeometry args={[width - FRAME_BORDER * 2, height - FRAME_BORDER * 2]} />
        <meshStandardMaterial
          color={SCREEN_SURFACE}
          roughness={0.7}
          emissive={SCREEN_SURFACE}
          emissiveIntensity={0.18}
        />
      </mesh>
    </group>
  )
}

const MIC_BASE_RADIUS = 0.24
const MIC_BASE_HEIGHT = 0.05
const MIC_POLE_RADIUS = 0.028
/** 기둥의 높이. 마이크 머리는 이보다 0.16m쯤 위(약 0.7m)에 온다. 캐릭터는 머리가 커서 입이 키의 3분의 1쯤(약 0.65m)에 있다. */
const MIC_HEIGHT = 0.55
const MIC_HANDLE_LENGTH = 0.24
const MIC_HEAD_RADIUS = 0.085
/** 마이크 머리를 말하는 사람 쪽으로 눕히는 각도 (라디안). */
const MIC_TILT = 0.55
const SEGMENTS = 14

/**
 * 스탠드 마이크. 둥근 받침, 가는 기둥, 비스듬히 누운 마이크 머리. 머리는 스크린 쪽(동쪽)으로 기울어서, 마이크 동쪽에 선 사람의 입을 향한다.
 */
export function StageMicrophone() {
  return (
    <group position={[STAGE_MIC.x, 0, STAGE_MIC.z]} rotation={[0, STAGE_MIC.rotation, 0]}>
      <mesh position={[0, MIC_BASE_HEIGHT / 2, 0]} castShadow receiveShadow>
        <cylinderGeometry args={[MIC_BASE_RADIUS, MIC_BASE_RADIUS, MIC_BASE_HEIGHT, SEGMENTS]} />
        <meshStandardMaterial color={METAL} roughness={0.6} />
      </mesh>
      <mesh position={[0, MIC_HEIGHT / 2, 0]} castShadow>
        <cylinderGeometry args={[MIC_POLE_RADIUS, MIC_POLE_RADIUS, MIC_HEIGHT, 8]} />
        <meshStandardMaterial color={METAL} roughness={0.5} />
      </mesh>
      {/* 기둥 끝에서 정면(+z, 말하는 사람 쪽)으로 눕힌 손잡이와 둥근 머리 */}
      <group position={[0, MIC_HEIGHT, 0]} rotation={[Math.PI / 2 - MIC_TILT, 0, 0]}>
        <mesh position={[0, MIC_HANDLE_LENGTH / 2, 0]} castShadow>
          <cylinderGeometry args={[0.05, 0.04, MIC_HANDLE_LENGTH, 10]} />
          <meshStandardMaterial color={METAL} roughness={0.5} />
        </mesh>
        <mesh position={[0, MIC_HANDLE_LENGTH + MIC_HEAD_RADIUS * 0.7, 0]} castShadow>
          <sphereGeometry args={[MIC_HEAD_RADIUS, 12, 10]} />
          <meshStandardMaterial color={METAL_LIGHT} roughness={0.4} metalness={0.3} />
        </mesh>
      </group>
    </group>
  )
}
