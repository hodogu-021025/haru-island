import { useFrame } from '@react-three/fiber'
import { useEffect, useMemo, useRef } from 'react'
import {
  AnimationMixer,
  Mesh,
  type AnimationAction,
  type AnimationClip,
  type Object3D,
} from 'three'
import { clone as cloneSkinned } from 'three/examples/jsm/utils/SkeletonUtils.js'

/** 동작이 바뀔 때 앞뒤 애니메이션을 섞는 시간 (초). */
const CROSSFADE_SECONDS = 0.2

/**
 * 받은 모델 하나를 복제하고, 동작 이름으로 애니메이션을 바꾸는 함수를 준다. 캐릭터와 펫이 함께 쓴다.
 *
 * 같은 scene을 여러 번 쓰면 한 곳에만 보이므로 부를 때마다 복제한다. 뼈대가 있는 모델(캐릭터)은 SkeletonUtils로 복제해야 뼈가
 * 따라오고, 뼈대가 없는 모델(펫)도 같은 함수로 복제된다.
 *
 * 애니메이션은 모델마다 믹서를 따로 만든다. drei의 useAnimations는 같은 컴포넌트에서 모델이 바뀌면(캐릭터·펫 바꾸기) 정리하는 중에
 * 이전 모델의 클립을 새 모델에 다시 묶어 두어서, 새 펫이 이전 펫의 동작을 틀고 이전 모델도 메모리에서 풀리지 않는다.
 *
 * @param animationByState 동작 → 모델에 들어 있는 애니메이션 이름
 * @param initialState 처음 틀 동작
 */
export function useAnimatedModel<State extends string>(
  scene: Object3D,
  animations: AnimationClip[],
  animationByState: Record<State, string>,
  initialState: State,
) {
  const model = useMemo(() => {
    const copy: Object3D = cloneSkinned(scene)
    copy.traverse((child) => {
      if (child instanceof Mesh) {
        child.castShadow = true
      }
    })
    return copy
  }, [scene])

  const { mixer, actions } = useMemo(() => {
    const modelMixer = new AnimationMixer(model)
    const byName = new Map<string, AnimationAction>()
    for (const clip of animations) byName.set(clip.name, modelMixer.clipAction(clip))
    return { mixer: modelMixer, actions: byName }
  }, [model, animations])

  // 모델을 바꾸거나 화면에서 빠지면 그 모델의 동작을 멈춘다. 믹서가 모델마다 따로라서, 이전 믹서·모델은 더 쓰지 않으면 함께
  // 메모리에서 풀린다 (drei처럼 믹서 하나를 돌려 쓰지 않으므로 uncacheRoot로 지울 것이 남지 않는다).
  // uncacheRoot는 부르지 않는다: 개발 모드(StrictMode)는 effect를 정리했다 다시 붙이는데, 그때 지워진 동작을 다시 틀면 three가 멈춘다.
  useEffect(
    () => () => {
      mixer.stopAllAction()
    },
    [mixer],
  )

  // 우선순위 0: 아바타(-1)와 펫(-0.5)이 이번 프레임의 동작을 고른 뒤에 애니메이션을 진행한다.
  useFrame((_, delta) => mixer.update(delta))

  const playingRef = useRef<State | null>(null)

  /**
   * 동작을 바꾼다. 같은 동작이면 재생 속도만 맞추므로 매 프레임 불러도 된다.
   * @param speed 재생 속도 (1이 원래 빠르기). 조이스틱으로 천천히 걸을 때 다리도 천천히 움직이게 한다
   */
  const play = useMemo(
    () =>
      (state: State, speed = 1) => {
        const next = actions.get(animationByState[state])
        if (next) next.timeScale = speed
        const playing = playingRef.current
        if (playing === state) return
        const previous = playing ? actions.get(animationByState[playing]) : undefined
        next?.reset().fadeIn(CROSSFADE_SECONDS).play()
        previous?.fadeOut(CROSSFADE_SECONDS)
        playingRef.current = state
      },
    [actions, animationByState],
  )

  useEffect(() => {
    play(initialState)
    return () => {
      playingRef.current = null
    }
  }, [play, initialState])

  return { model, play }
}
