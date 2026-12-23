/**
 * 근접 음성·화상.
 *
 * 다른 기능은 이 파일이 내보낸 것만 쓴다 (import ... from '@/features/media').
 * 이 폴더 안의 다른 파일을 밖에서 직접 가져오면 ESLint가 막는다.
 *
 * 섬 화면(3D 쪽)이 붙이는 법:
 * - world/sync의 useIslandVoice()를 한 번 부른다. 아래 두 가지(방에 들어가기, 0.3초마다 거리)를 대신 해 준다.
 *   - 섬 입장 스냅샷을 받은 섬 번호로 useIslandMedia(islandId)를 부른다. 나가면 null.
 *   - PROXIMITY_INTERVAL_MS(0.3초)마다 updateProximity(내 위치, userId → 위치)를 부른다. 좌표는 읽기만 한다.
 * - MicButton(못 쓸 때의 안내와 [다시 연결] 포함)·CameraButton(아이콘 버튼), MediaControls(권한·장치 안내와 [소리 켜기]), VideoGrid(가까운 사람 영상)를 원하는 자리에 둔다.
 *   카메라는 CameraButton이 화면에 있는 동안만 켤 수 있다. 버튼이 사라지면 꺼진다.
 * - 사람마다 자리를 따로 정하는 화면(회의 구도의 참석자 칸과 발표자 머리 위 영상)은 MemberVideo(한 사람의 영상)를 쓴다.
 *   영상이 있는 사람에게만 자리를 만들려면 useHasVideo로, 말하는 사람을 표시하려면 useIsSpeaking으로 묻는다.
 */
export { DevPage } from './DevPage'
export { CameraButton, MicButton } from './DeviceButtons'
export { MediaControls } from './MediaControls'
export { MemberVideo } from './MemberVideo'
export type { GroundPoint } from './proximity'
export { PROXIMITY_INTERVAL_MS, updateProximity, useHasVideo, useIsSpeaking } from './room'
export { useIslandMedia } from './useIslandMedia'
export { VideoGrid } from './VideoGrid'
