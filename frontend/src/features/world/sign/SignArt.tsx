/**
 * 명패 그림 (IslandSign). 좌표는 판의 왼쪽 끝이 0, 화면 맨 위가 0이고 판은 세로 40~104에 있다.
 * 너비 280을 기준으로 그리고, 판이 더 넓거나 좁으면 가운데 부분만 늘리거나 줄인다 (stretchFor).
 */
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

const LOG_FRAME =
  'M22 40Q140 36.5 258 40Q266 41 271 48Q285 72 271 96Q266 103 258 104Q140 107.5 22 104Q14 103 9 96Q-5 72 9 48Q14 41 22 40Z'

/** 둥근 통나무 테두리를 덩굴이 두 번 감고 있다. */
export function SignArt({ width }: { width: number }) {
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
      {/* 오른쪽 덩굴은 왼쪽 것을 거울처럼 뒤집는다. */}
      {[`translate(${sx(66)} 0)`, `translate(${sx(214)} 0) scale(-1 1)`].map((place) => (
        <g key={place} transform={place}>
          {/* 명패가 살짝 더 내려왔다 올라갈 때 끝이 보이지 않게 화면 위쪽으로 길게 뺀다. */}
          <Vine d="M-4 -40C-8 -28 -9 -16 -3 -6C5 8 -6 20 0 33" />
          <Vine d="M-9 33C-6 38 -1 41 0 47" thickness={4.4} />
          <Vine d="M-1 32.5C2 38 7 41 8 47" thickness={4.4} />
          <Leaf x={0} y={14} turn={-28} />
          <Leaf x={-1} y={24} turn={160} length={11} color={LIGHT_LEAF} />
          <Leaf x={8} y={46} turn={-4} length={11} />
          <Leaf x={-1} y={46} turn={172} length={9} color={LIGHT_LEAF} />
        </g>
      ))}
    </>
  )
}
