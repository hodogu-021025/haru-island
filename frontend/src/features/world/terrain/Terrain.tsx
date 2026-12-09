import { Clone, Instance, Instances } from '@react-three/drei'
import { MODEL_SCALE, useModel } from '../assets'
import {
  GRASS_TOP_COLOR,
  INNER_CORNERS,
  ISLAND_TILES,
  PROPS,
  TILE_HEIGHT,
  TILE_SIZE,
} from './islandLayout'

/** 꼭짓점 구멍을 메우는 판의 한 변 (m). */
const CORNER_PATCH_SIZE = 1.6

/** 섬의 땅. 큰 풀 블록을 격자에 깔고, 윗면이 y = 0이 되게 내려 놓는다. */
export function Ground() {
  const { scene } = useModel('blockGrassLarge')
  return (
    <group>
      {ISLAND_TILES.map(([i, j]) => (
        <Clone
          key={`${i},${j}`}
          object={scene}
          position={[i * TILE_SIZE, -TILE_HEIGHT, j * TILE_SIZE]}
          scale={MODEL_SCALE}
          receiveShadow
        />
      ))}
      {/* 판 수십 장을 한 번에 그린다 (인스턴싱). 따로 그리면 판마다 지오메트리·머티리얼·드로우콜이 하나씩 생긴다. */}
      <Instances limit={INNER_CORNERS.length} receiveShadow>
        <planeGeometry args={[CORNER_PATCH_SIZE, CORNER_PATCH_SIZE]} />
        <meshStandardMaterial color={GRASS_TOP_COLOR} roughness={1} />
        {INNER_CORNERS.map(([x, z]) => (
          // 윗면보다 살짝 아래에 둬서 블록 윗면과 겹쳐 깜빡이지 않게 한다.
          <Instance key={`${x},${z}`} position={[x, -0.02, z]} rotation={[-Math.PI / 2, 0, 0]} />
        ))}
      </Instances>
    </group>
  )
}

/** 나무·꽃·울타리 같은 소품. 위치는 islandLayout.ts의 PROPS. */
export function Props() {
  return (
    <group>
      {PROPS.map((prop, index) => (
        <Prop key={index} {...prop} />
      ))}
    </group>
  )
}

function Prop({ model, x, z, rotation = 0 }: (typeof PROPS)[number]) {
  const { scene } = useModel(model)
  return (
    <Clone
      object={scene}
      position={[x, 0, z]}
      rotation={[0, rotation, 0]}
      scale={MODEL_SCALE}
      castShadow
      receiveShadow
    />
  )
}

/**
 * 섬을 둘러싼 바다. 땅 블록(높이 TILE_HEIGHT)의 아래쪽 절반이 잠긴다.
 * @param color 바다 색 (섬 테마)
 */
export function Sea({ color }: { color: string }) {
  return (
    <mesh rotation={[-Math.PI / 2, 0, 0]} position={[0, -TILE_HEIGHT / 2, 0]} receiveShadow>
      <planeGeometry args={[400, 400]} />
      <meshStandardMaterial color={color} roughness={0.6} />
    </mesh>
  )
}
