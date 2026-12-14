import { Instance, Instances, Text } from '@react-three/drei'
import { Suspense } from 'react'
import { FONT_URL } from '../assets'
import { NOTICE_BOARD } from './islandLayout'

/*
 * 캘린더 게시판 (specs/calendar.md). 지형 키트에 게시판 모델이 없어서 기둥·판·종이를 상자로 만든다.
 * 나무 색은 키트의 표지판(sign)에, 머리띠의 초록과 종이의 흰색은 캘린더 창(CalendarModal.module.css)에 맞춘다.
 * 크기는 m 단위이고, 정면은 카메라 쪽(+z)이다.
 */

const WOOD = '#b8673f'
const WOOD_DARK = '#8f4b2c'
const PAPER = '#fffdf9'
const HEADER = '#3d7a52'
const CELL = '#ebe5d9'
const CELL_MARKED = '#e7a65a'

/** 위에서 내려다보는 카메라(약 18m)에서도 게시판이 눈에 띄게 아래 치수(사람 키 정도)를 이만큼 키운다. */
const BOARD_SCALE = 1.4
const POST_HEIGHT = 1.9
const BOARD_WIDTH = 1.9
const BOARD_HEIGHT = 1.2
const BOARD_Y = 1.3
const PAPER_WIDTH = 1.62
const PAPER_HEIGHT = 0.96

/** 날짜 칸: 7열 × 3줄. 몇 칸은 일정이 있는 것처럼 색을 칠한다. */
const COLUMNS = 7
const ROWS = 3
const CELL_SIZE = 0.15
const CELL_GAP = 0.06
const MARKED = new Set([3, 9, 15])
const CELLS = Array.from({ length: COLUMNS * ROWS }, (_, index) => {
  const column = index % COLUMNS
  const row = Math.floor(index / COLUMNS)
  const step = CELL_SIZE + CELL_GAP
  return {
    key: index,
    x: (column - (COLUMNS - 1) / 2) * step,
    y: -0.12 - row * step,
    color: MARKED.has(index) ? CELL_MARKED : CELL,
  }
})

export function NoticeBoard() {
  const half = BOARD_WIDTH / 2 - 0.12
  return (
    <group position={[NOTICE_BOARD.x, 0, NOTICE_BOARD.z]} scale={BOARD_SCALE}>
      {[-half, half].map((x) => (
        <mesh key={x} position={[x, POST_HEIGHT / 2, -0.04]} castShadow receiveShadow>
          <boxGeometry args={[0.14, POST_HEIGHT, 0.14]} />
          <meshStandardMaterial color={WOOD_DARK} roughness={0.9} />
        </mesh>
      ))}
      {/* 위에서 45°로 내려다보는 카메라라서, 판을 뒤로 조금 눕혀 글자가 덜 납작하게 보이게 한다. */}
      <group position={[0, BOARD_Y, 0]} rotation={[-0.2, 0, 0]}>
        <mesh castShadow receiveShadow>
          <boxGeometry args={[BOARD_WIDTH, BOARD_HEIGHT, 0.1]} />
          <meshStandardMaterial color={WOOD} roughness={0.9} />
        </mesh>
        {/* 지붕처럼 얹은 위 테두리 */}
        <mesh position={[0, BOARD_HEIGHT / 2 + 0.05, 0.02]} castShadow>
          <boxGeometry args={[BOARD_WIDTH + 0.16, 0.1, 0.22]} />
          <meshStandardMaterial color={WOOD_DARK} roughness={0.9} />
        </mesh>
        <group position={[0, 0, 0.052]}>
          <mesh receiveShadow>
            <planeGeometry args={[PAPER_WIDTH, PAPER_HEIGHT]} />
            <meshStandardMaterial color={PAPER} roughness={1} />
          </mesh>
          <mesh position={[0, PAPER_HEIGHT / 2 - 0.13, 0.001]}>
            <planeGeometry args={[PAPER_WIDTH, 0.26]} />
            <meshStandardMaterial color={HEADER} roughness={1} />
          </mesh>
          {/* 날짜 칸 21개를 한 번에 그린다 (인스턴싱) */}
          <Instances limit={CELLS.length}>
            <planeGeometry args={[CELL_SIZE, CELL_SIZE]} />
            <meshStandardMaterial roughness={1} />
            {CELLS.map((cell) => (
              <Instance key={cell.key} position={[cell.x, cell.y, 0.001]} color={cell.color} />
            ))}
          </Instances>
          {/* 글꼴을 받는 동안 글자만 늦게 나오게 따로 기다린다 */}
          <Suspense fallback={null}>
            <Text
              font={FONT_URL}
              fontSize={0.17}
              color="#ffffff"
              position={[0, PAPER_HEIGHT / 2 - 0.13, 0.002]}
              anchorX="center"
              anchorY="middle"
            >
              캘린더
            </Text>
          </Suspense>
        </group>
      </group>
    </group>
  )
}
