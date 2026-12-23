import { useId, type ComponentType } from 'react'

/**
 * 명패 그림 (IslandSign). 좌표는 판의 왼쪽 끝이 0, 화면 맨 위가 0이고 판은 세로 40~104에 있다.
 * 너비 280을 기준으로 그리고, 판이 더 넓거나 좁으면 가운데 부분만 늘리거나 줄인다 (stretch).
 */
export type SignDesign = 'log' | 'plank' | 'flower' | 'lowpoly'

const BASE_WIDTH = 280
/** 이 사이만 늘어난다. 양 끝의 모서리는 모양 그대로 옆으로 밀린다. */
const STRETCH_FROM = 90
const STRETCH_TO = 190

const LEAF = '#58a85a'
const LIGHT_LEAF = '#78bf69'
const LEAF_VEIN = '#3c8244'

type Stretch = (x: number) => number

function stretchFor(width: number): Stretch {
  // 이름이 아주 짧아도 가운데가 뒤집히지 않게 한다.
  const extra = Math.max(width - BASE_WIDTH, STRETCH_FROM - STRETCH_TO)
  return (x) => {
    const share = (x - STRETCH_FROM) / (STRETCH_TO - STRETCH_FROM)
    return x + extra * Math.min(Math.max(share, 0), 1)
  }
}

/** "x y" 좌표 쌍의 x만 늘린다. 경로는 절대 좌표이고 쌍으로만 이뤄져 있어야 한다 (H, V, A는 쓰지 않음). */
function stretchPairs(pairs: string, sx: Stretch): string {
  return pairs.replace(
    /(-?[\d.]+)[ ,](-?[\d.]+)/g,
    (_, x: string, y: string) => `${sx(Number(x)).toFixed(1)} ${y}`,
  )
}

function Leaf({
  x,
  y,
  turn,
  length = 13,
  color = LEAF,
}: {
  x: number
  y: number
  turn: number
  length?: number
  color?: string
}) {
  const half = length * 0.45
  return (
    <g transform={`translate(${x} ${y}) rotate(${turn})`}>
      <path
        d={`M0 0C${length * 0.25} ${-half} ${length * 0.75} ${-half * 0.8} ${length} 0C${length * 0.75} ${half * 0.8} ${length * 0.25} ${half} 0 0Z`}
        fill={color}
      />
      <path d={`M1 0H${length * 0.75}`} stroke={LEAF_VEIN} strokeWidth={0.9} />
    </g>
  )
}

function Vine({ d, thickness = 5 }: { d: string; thickness?: number }) {
  return (
    <g fill="none" strokeLinecap="round">
      <path d={d} stroke="#2f7040" strokeWidth={thickness} />
      <path d={d} stroke="#5fae5c" strokeWidth={thickness / 2} transform="translate(-0.7 -0.3)" />
    </g>
  )
}

/** 화면 위에서 판까지 내려오는 덩굴 두 가닥의 자리와 방향 (오른쪽 것은 거울처럼 뒤집는다). */
function vinesAt(left: number, right: number, sx: Stretch) {
  return [
    { x: sx(left), flip: '' },
    { x: sx(right), flip: ' scale(-1 1)' },
  ]
}

const LOG_FRAME =
  'M22 40Q140 36.5 258 40Q266 41 271 48Q285 72 271 96Q266 103 258 104Q140 107.5 22 104Q14 103 9 96Q-5 72 9 48Q14 41 22 40Z'

/** 1. 통나무 테두리: 둥근 통나무 테두리를 덩굴이 두 번 감고 있다. */
function LogSign({ width }: { width: number }) {
  const sx = stretchFor(width)
  const frame = stretchPairs(LOG_FRAME, sx)
  return (
    <>
      <g strokeLinejoin="round">
        <path d={frame} fill="#fff6e2" stroke="#6d3d20" strokeWidth={13} />
        <g fill="none">
          <path d={frame} stroke="#a8643a" strokeWidth={10} />
          <path
            d={frame}
            stroke="#c98a58"
            strokeWidth={2.6}
            strokeDasharray="58 9 26 13 80 11"
            transform="translate(0 -2.6)"
          />
          <path
            d={frame}
            stroke="#85492a"
            strokeWidth={1.3}
            strokeDasharray="36 22 70 16"
            transform="translate(0 2)"
          />
        </g>
      </g>
      {vinesAt(66, 214, sx).map(({ x, flip }) => (
        <g key={flip} transform={`translate(${x} 0)${flip}`}>
          <Vine d="M-3 -6C5 8 -6 20 0 33" />
          <Vine d="M-9 33C-6 38 -1 41 0 47" thickness={4.4} />
          <Vine d="M-1 32.5C2 38 7 41 8 47" thickness={4.4} />
          <Leaf x={0} y={14} turn={-28} />
          <Leaf x={-1} y={24} turn={160} length={11} color={LIGHT_LEAF} />
          <Leaf x={8} y={47} turn={25} length={12} />
          <Leaf x={-1} y={47} turn={150} length={9} color={LIGHT_LEAF} />
        </g>
      ))}
    </>
  )
}

const PLANK =
  'M4 45Q8 40 16 41L130 39L262 42Q272 41 275 47L273 58L278 70L274 84L276 97Q274 104 264 103L150 105L18 103Q7 105 5 97L7 86L2 73L6 58Z'
const PLANK_GRAIN = [
  'M10 56C60 52 90 58 138 55C186 52 230 52 272 57',
  'M8 90C50 94 110 88 160 92C210 96 250 93 274 89',
  'M6 72C14 70 20 74 28 72',
  'M256 74C264 71 268 75 276 73',
]

/** 2. 나무 널빤지: 구멍에 덩굴을 꿴 널빤지. 글자는 밝게 새긴다 (IslandSign.module.css의 .carved). */
function PlankSign({ width }: { width: number }) {
  const clipId = useId()
  const sx = stretchFor(width)
  const board = stretchPairs(PLANK, sx)
  return (
    <>
      <path d={board} fill="#a9653b" stroke="#6b3b1f" strokeWidth={3} strokeLinejoin="round" />
      <clipPath id={clipId}>
        <path d={board} />
      </clipPath>
      <g clipPath={`url(#${clipId})`}>
        <rect y={39} width={width} height={7} fill="#cf935f" />
        <rect y={98} width={width} height={9} fill="#8a4d2b" />
        <g fill="none" stroke="#8d5130" strokeWidth={1.6} strokeLinecap="round">
          {PLANK_GRAIN.map((grain) => (
            <path key={grain} d={stretchPairs(grain, sx)} />
          ))}
          <ellipse cx={sx(257)} cy={65} rx={8} ry={4.5} />
          <ellipse cx={sx(257)} cy={65} rx={3.4} ry={1.8} />
        </g>
      </g>
      {vinesAt(56, 224, sx).map(({ x, flip }) => (
        <g key={flip} transform={`translate(${x} 0)${flip}`}>
          <circle cy={51} r={5.5} fill="#5a3019" />
          <Vine d="M-2 -6C4 8 -4 18 -3 30C0 38 1 44 0 51" />
          <Leaf x={-1} y={16} turn={-24} />
          <Leaf x={0} y={28} turn={158} length={12} color={LIGHT_LEAF} />
          <Leaf x={-1} y={51} turn={165} length={12} />
        </g>
      ))}
    </>
  )
}

function Flower({
  x,
  y,
  radius,
  color,
  center = '#ffd75e',
}: {
  x: number
  y: number
  radius: number
  color: string
  center?: string
}) {
  return (
    <g transform={`translate(${x} ${y})`}>
      {[0, 72, 144, 216, 288].map((turn) => (
        <circle
          key={turn}
          cy={-radius * 0.72}
          r={radius * 0.52}
          fill={color}
          transform={`rotate(${turn})`}
        />
      ))}
      <circle r={radius * 0.4} fill={center} />
    </g>
  )
}

const FLOWER_FRAME = 'M22 42L258 42Q280 42 280 73Q280 104 258 104L22 104Q0 104 0 73Q0 42 22 42Z'
const GARLAND =
  'M2 62C4 46 16 44 30 41C60 37 80 47 110 42C140 37 170 38 200 43C230 48 260 38 276 56C280 64 280 74 276 82'
const FLOWER_RED = '#ef6a4c'
const FLOWER_BLUE = '#6f86dc'
/** 위쪽 테두리를 따라가는 잎의 간격 */
const GARLAND_LEAF_GAP = 15

/** 3. 꽃 덩굴: 덩굴이 위쪽 테두리를 따라 뻗고, 섬에 핀 것과 같은 빨간 꽃과 파란 꽃이 달려 있다. */
function FlowerSign({ width }: { width: number }) {
  const sx = stretchFor(width)
  const right = sx(BASE_WIDTH)
  const frame = stretchPairs(FLOWER_FRAME, sx)
  const leafCount = Math.max(Math.floor((right - 40) / GARLAND_LEAF_GAP) + 1, 1)
  return (
    <>
      {vinesAt(64, 216, sx).map(({ x, flip }) => (
        <g key={flip} transform={`translate(${x} 0)${flip}`}>
          <Vine d="M0 -6C7 10 -7 24 0 42" thickness={4.6} />
          <Leaf x={2} y={12} turn={-20} />
          <Leaf x={-1} y={25} turn={155} length={11} color={LIGHT_LEAF} />
        </g>
      ))}
      <path d={frame} fill="#fffaf0" stroke="#7a4626" strokeWidth={8} />
      <path d={frame} fill="none" stroke="#b87647" strokeWidth={5} />
      <Vine d={stretchPairs(GARLAND, sx)} thickness={3.6} />
      {Array.from({ length: leafCount }, (_, i) => (
        <Leaf
          key={i}
          x={20 + i * GARLAND_LEAF_GAP}
          y={42 + Math.sin(i * 1.25) * 3}
          turn={(i % 2 === 0 ? 38 : -52) + ((i * 37) % 22)}
          length={11.5}
          color={i % 3 === 0 ? LIGHT_LEAF : LEAF}
        />
      ))}
      <Leaf x={3} y={58} turn={120} length={11} />
      <Leaf x={1} y={66} turn={60} length={10} color={LIGHT_LEAF} />
      <Leaf x={right - 2} y={64} turn={70} length={11} />
      <Leaf x={right - 3} y={80} turn={115} length={11} color={LIGHT_LEAF} />
      <Flower x={32} y={42} radius={9} color={FLOWER_RED} />
      <Flower x={16} y={51} radius={6.5} color={FLOWER_BLUE} />
      <Flower x={right - 32} y={42} radius={9} color={FLOWER_BLUE} />
      <Flower x={right - 16} y={50} radius={6.5} color={FLOWER_RED} />
      <Flower x={right / 2} y={41} radius={6.5} color="#fff" center="#f5b93f" />
    </>
  )
}

/** 각진 나무 테두리의 면. 빛이 위에서 와서 위쪽 면이 밝고 아래쪽 면이 어둡다. */
const WOOD_FACES = [
  { points: '16,42 264,40 256,50 24,51', color: '#dc8a5b' },
  { points: '264,40 282,56 268,60 256,50', color: '#c9764a' },
  { points: '282,56 286,74 271,75 268,60', color: '#a95733' },
  { points: '286,74 276,96 266,88 271,75', color: '#8f4628' },
  { points: '276,96 260,106 256,96 266,88', color: '#7c3a20' },
  { points: '260,106 20,104 26,95 256,96', color: '#86401f' },
  { points: '20,104 2,94 13,87 26,95', color: '#8f4628' },
  { points: '2,94 -6,72 9,73 13,87', color: '#a95733' },
  { points: '-6,72 2,54 13,59 9,73', color: '#c06c42' },
  { points: '2,54 16,42 24,51 13,59', color: '#d17f51' },
]
const WOOD_OUTLINE = '16,42 264,40 282,56 286,74 276,96 260,106 20,104 2,94 -6,72 2,54'
const WOOD_PANEL = '24,51 256,50 268,60 271,75 266,88 256,96 26,95 13,87 9,73 13,59'
const WOOD_PANEL_LIGHT = '24,51 256,50 268,60 271,75 160,51'
const FACET_VINE: [number, number][] = [
  [-3, -6],
  [3, 10],
  [-2, 24],
  [1, 36],
  [0, 46],
]

function FacetLeaf({
  x,
  y,
  turn,
  scale = 1,
}: {
  x: number
  y: number
  turn: number
  scale?: number
}) {
  return (
    <g transform={`translate(${x} ${y}) rotate(${turn}) scale(${scale})`}>
      <polygon points="0,0 7,-6 16,0" fill="#6cbf7c" />
      <polygon points="0,0 7,6 16,0" fill="#2f8a55" />
    </g>
  )
}

/** 4. 각진 나무: 섬의 나무·탁자 같은 소품처럼 면이 각지고, 면마다 밝기가 다르다. */
function LowPolySign({ width }: { width: number }) {
  const sx = stretchFor(width)
  return (
    <>
      {/* 면과 면 사이로 배경이 비치지 않게 밑에 한 번 깐다. */}
      <polygon points={stretchPairs(WOOD_OUTLINE, sx)} fill="#b5613a" />
      {WOOD_FACES.map((face) => (
        <polygon key={face.points} points={stretchPairs(face.points, sx)} fill={face.color} />
      ))}
      <polygon points={stretchPairs(WOOD_PANEL, sx)} fill="#fbe9c9" />
      <polygon points={stretchPairs(WOOD_PANEL_LIGHT, sx)} fill="#fff4dd" />
      {vinesAt(60, 220, sx).map(({ x, flip }) => (
        <g key={flip} transform={`translate(${x} 0)${flip}`}>
          {FACET_VINE.slice(1).map(([toX, toY], i) => {
            const [fromX, fromY] = FACET_VINE[i] ?? [toX, toY]
            return (
              <g key={toY}>
                <polygon
                  points={`${fromX - 3.4},${fromY} ${fromX},${fromY + 1} ${toX},${toY + 1} ${toX - 3.4},${toY}`}
                  fill={i % 2 === 0 ? '#63b978' : '#55ad6b'}
                />
                <polygon
                  points={`${fromX},${fromY + 1} ${fromX + 3.4},${fromY} ${toX + 3.4},${toY} ${toX},${toY + 1}`}
                  fill={i % 2 === 0 ? '#2b8252' : '#23764a'}
                />
              </g>
            )
          })}
          <FacetLeaf x={2} y={10} turn={-25} />
          <FacetLeaf x={-2} y={25} turn={155} scale={0.85} />
          <FacetLeaf x={1} y={45} turn={20} scale={0.9} />
          <FacetLeaf x={-1} y={44} turn={155} scale={0.7} />
        </g>
      ))}
    </>
  )
}

export const SIGN_ART: Record<SignDesign, ComponentType<{ width: number }>> = {
  log: LogSign,
  plank: PlankSign,
  flower: FlowerSign,
  lowpoly: LowPolySign,
}
