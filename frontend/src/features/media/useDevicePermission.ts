import { useEffect, useState } from 'react'
import { useMediaStore } from './room'

/**
 * 브라우저의 마이크·카메라 권한. 묻지 않고 지금 상태만 읽고, 사용자가 브라우저 설정에서 바꾸면 따라 바뀐다.
 *
 * @returns granted: 허용함, prompt: 아직 묻지 않음, denied: 막음, null: 아직 모르거나 브라우저가 알려 주지 않음 (이때는 켜다가 막힌
 *   뒤에야 안다: room.ts의 blocked)
 */
export function useDevicePermission(device: 'microphone' | 'camera'): PermissionState | null {
  const [state, setState] = useState<PermissionState | null>(null)

  useEffect(() => {
    let status: PermissionStatus | null = null
    let left = false
    const update = () => {
      if (!status) return
      setState(status.state)
      // 켜다가 막힌 뒤 브라우저 설정에서 허용하면, 다시 누르지 않아도 막혔다는 안내를 치운다.
      const { blocked } = useMediaStore.getState()
      if (status.state === 'granted' && blocked[device]) {
        useMediaStore.setState({ blocked: { ...blocked, [device]: false }, notice: null })
      }
    }
    // https가 아니면 permissions가 없고, 이 이름을 모르는 브라우저는 거절한다.
    navigator.permissions
      ?.query({ name: device as PermissionName })
      .then((result) => {
        if (left) return
        status = result
        update()
        status.addEventListener('change', update)
      })
      .catch(() => {})
    return () => {
      left = true
      status?.removeEventListener('change', update)
    }
  }, [device])

  return state
}
