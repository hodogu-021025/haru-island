import {
  DisconnectReason,
  type LocalVideoTrack,
  type Participant,
  type RemoteParticipant,
  type RemoteTrack,
  type RemoteVideoTrack,
  Room,
  RoomEvent,
  Track,
} from 'livekit-client'
import { create } from 'zustand'
import { getApiError } from '@/shared/api'
import { useStompStatus } from '@/shared/ws'
import { fetchIslandMediaToken } from './api'
import {
  decideProximity,
  groundDistance,
  type GroundPoint,
  type ProximityDecision,
} from './proximity'
import { createSpeakingMeter } from './speaking'

/**
 * 섬 열린 공간의 LiveKit 방 (specs/media.md "열린 공간: 거리 기반 연결").
 *
 * - 한 번에 한 방에만 들어간다. 섬을 옮기면 앞 방에서 나온 뒤 새 방에 들어간다.
 * - autoSubscribe를 끄고 들어가서 처음에는 아무것도 받지 않는다. 누구를 들을지는 updateProximity가 정한다.
 * - 마이크·카메라는 꺼진 채로 들어간다. 사용자가 버튼을 눌러야 켠다.
 */

export type MediaStatus =
  /** 섬에 들어가지 않았다 */
  | 'idle'
  | 'connecting'
  | 'connected'
  /** 서버에 설정이 없거나 LiveKit이 받아 주지 않는다. 버튼만 끄고 섬은 그대로 쓴다 */
  | 'unavailable'
  /** 들어갔다가 끊겼다 (방에서 내보내짐, 네트워크). 같은 섬에 다시 들어가면 새로 잇는다 */
  | 'disconnected'

/** 음성·화상을 쓰지 못하는 까닭. 문구는 마이크·카메라 버튼이 각자 정한다 (DeviceButtons의 outText) */
export type OutReason =
  | 'unavailable'
  | 'notMember'
  /** 섬 연결(STOMP)이 끊겨 스스로 나왔다 */
  | 'islandLost'
  /** 섬에서 나가 서버가 내보냈다 */
  | 'removed'
  | 'disconnected'

type MediaState = {
  status: MediaStatus
  /** 들어가지 못했거나(unavailable) 끊긴(disconnected) 까닭. 그 밖에는 null */
  outReason: OutReason | null
  /** 쓰는 동안의 권한·장치 안내. 없으면 null */
  notice: string | null
  micOn: boolean
  cameraOn: boolean
  /** 켜려다 권한이 없어 막혔는지. 켜는 데 성공하거나 권한이 바뀌면 푼다 */
  blocked: { microphone: boolean; camera: boolean }
  /** 이 화면에서 한 번이라도 켰는지. 허용한 뒤에도 권한을 "아직 묻지 않음"으로 알려 주는 브라우저에서 권한 안내를 다시 띄우지 않는 데 쓴다 */
  allowed: { microphone: boolean; camera: boolean }
  /** 브라우저가 자동 재생을 막아 소리가 나지 않는다. 사용자가 한 번 눌러야 풀린다 (startAudio) */
  audioBlocked: boolean
  /** 받는 영상. 가까운 순서. 화면은 이 순서로 그린다 */
  videos: { userId: number; track: RemoteVideoTrack }[]
  /** 내 카메라 미리 보기 */
  myVideo: LocalVideoTrack | null
  /** 지금 말하는 사람들. 나는 'me'. 소리를 받고 있는 사람과 나만 들어간다 */
  speaking: ReadonlySet<number | 'me'>
}

const NOBODY: ReadonlySet<number | 'me'> = new Set()

/** 방에 들어가고 나올 때 되돌리는 값. allowed는 방과 상관없어서 넣지 않는다 (그대로 남는다). */
const INITIAL: Omit<MediaState, 'allowed'> = {
  status: 'idle',
  outReason: null,
  notice: null,
  micOn: false,
  cameraOn: false,
  blocked: { microphone: false, camera: false },
  audioBlocked: false,
  videos: [],
  myVideo: null,
  speaking: NOBODY,
}

/** 음성·화상 상태. 화면은 읽기만 하고, 바꾸는 것은 이 파일의 함수다. */
export const useMediaStore = create<MediaState>(() => ({
  ...INITIAL,
  allowed: { microphone: false, camera: false },
}))

/**
 * 그 사람의 영상을 지금 받고 있는지 ('me'면 내 카메라가 켜져 있는지). MemberVideo가 영상을 그릴지와 같은 기준이다.
 * 화면이 영상 자리를 만들지 말지 미리 정할 때 쓴다 (회의 구도에서 영상이 있는 아바타에만 붙이기).
 */
export function useHasVideo(userId: number | 'me'): boolean {
  return useMediaStore((s) =>
    userId === 'me' ? s.myVideo !== null : s.videos.some((video) => video.userId === userId),
  )
}

/**
 * 그 사람이 지금 말하고 있는지 ('me'면 나). 소리의 크기로 정하므로(speaking.ts) 말을 시작하고 조금 뒤에 켜지고 멈추면 꺼진다.
 * 마이크를 껐거나, 멀어서 소리를 받지 않거나, 음성·화상에 연결되지 않았으면 false.
 */
export function useIsSpeaking(userId: number | 'me'): boolean {
  return useMediaStore((s) => s.speaking.has(userId))
}

let room: Room | null = null
/** 들어가기·나오기를 부를 때마다 1씩 는다. 토큰을 기다리는 사이 섬을 옮겼으면 앞의 들어가기를 버린다. */
let generation = 0
/** 지금 들어가 있어야 하는 섬 (useIslandMedia가 준 번호). 나오면 null. [다시 연결]이 이 섬으로 다시 들어간다 */
let joinedIsland: number | null = null
/** 마지막으로 정한 "듣는 사람". 5m와 6m 사이에서 앞 상태를 이어 가는 데 쓴다 */
let hearing: ReadonlySet<number> = new Set()
/** 마지막으로 정한 영상 순서와 볼륨. 새 사람이 트랙을 올리면 이 결정대로 바로 맞춘다 */
let videoOrder: number[] = []
let volumes: ReadonlyMap<number, number> = new Map()
/** 카메라가 켜져 있기를 바라는지. 권한 창을 기다리는 사이 releaseCamera가 불렸으면, 늦게 켜진 카메라를 바로 끄는 데 쓴다 */
let cameraWanted = false
/** 카메라 때문에 띄운 안내. 카메라 버튼이 사라질 때 이 안내만 지운다 */
let cameraNotice: string | null = null
/** 받는 소리를 재생하는 <audio>를 넣어 두는 곳. 화면에는 보이지 않는다 */
let audioHolder: HTMLElement | null = null
/** 소리 트랙마다 붙인 <audio>. 구독을 끊을 때 이것을 지운다 */
const audioElements = new Map<RemoteTrack, HTMLMediaElement>()
/** 방에 있는 동안 소리의 크기를 재는 것 */
let speakingMeter: ReturnType<typeof createSpeakingMeter<number | 'me'>> | null = null
/** 브라우저가 재서 정한 말하는 사람들 */
let measuredSpeakers: ReadonlySet<number | 'me'> = NOBODY
/** LiveKit이 알려 준 말하는 사람들. 브라우저가 소리를 재지 못하는 동안(페이지를 아직 누르지 않음)에도 큰 목소리는 보이게 함께 쓴다 */
let reportedSpeakers: ReadonlySet<number | 'me'> = NOBODY

/** 이 섬의 방에 들어간다. 들어가 있던 방이 있으면 나온 뒤 들어간다. */
export async function joinIslandMedia(islandId: number): Promise<void> {
  const mine = ++generation
  joinedIsland = islandId
  await leaveRoom()
  if (mine !== generation) return
  useMediaStore.setState({ ...INITIAL, status: 'connecting' })

  let next: Room
  try {
    const { url, token } = await fetchIslandMediaToken(islandId)
    if (mine !== generation) return
    next = createRoom()
    room = next
    await next.connect(url, token, { autoSubscribe: false })
  } catch (error) {
    if (mine !== generation) return
    // 상태를 먼저 바꾸고 방을 정리한다. 정리를 기다린 뒤에 바꾸면, 그사이 새로 들어간 방의 상태를 덮는다.
    useMediaStore.setState({
      ...INITIAL,
      status: 'unavailable',
      outReason: joinFailedReason(error),
    })
    await leaveRoom()
    return
  }
  if (mine !== generation) {
    await next.disconnect()
    return
  }
  useMediaStore.setState({ status: 'connected', audioBlocked: !next.canPlaybackAudio })
  speakingMeter = createSpeakingMeter(audibleTracks, (speakers) => {
    measuredSpeakers = speakers
    syncSpeaking()
  })
}

/** 방에서 나온다 (섬에서 나갈 때, 화면이 사라질 때). 마이크·카메라도 끈다. */
export async function leaveIslandMedia(): Promise<void> {
  generation++
  joinedIsland = null
  // 상태를 먼저 비우고 방을 끊는다. 섬을 옮기면 바로 다음 섬의 들어가기가 불리는데, 끊기를 기다린 뒤에 비우면
  // 앞 방이 늦게 끊길 때 이미 connected가 된 새 방의 상태를 idle로 덮는다.
  useMediaStore.setState(INITIAL)
  await leaveRoom()
}

/**
 * 섬 연결(STOMP)이 끊겨 방에서 나온다 (useIslandMedia가 부름). 마이크·카메라도 끈다.
 *
 * 서버가 살아 있으면 퇴장을 확정하고 LiveKit 방에서도 내보내지만, 서버가 꺼졌거나 닿지 않으면 아무도 내보내지 않는다. 음성은
 * 브라우저와 LiveKit이 바로 이어져 있어서, 그대로 두면 섬 화면은 끊겼는데 목소리만 오간다. 그래서 브라우저가 스스로 나온다.
 *
 * 들어가 있던 섬은 기억해 두어 [다시 연결]이 그 섬으로 다시 들어간다. 자동으로 다시 들어가지는 않는다 (specs/media.md).
 * 방에 없거나(idle, unavailable) 이미 끊겼으면(disconnected, 서버가 먼저 내보낸 안내를 덮지 않음) 아무것도 하지 않는다.
 */
export async function leaveIslandMediaOnLostConnection(): Promise<void> {
  const { status } = useMediaStore.getState()
  if (joinedIsland === null || (status !== 'connecting' && status !== 'connected')) return
  // 토큰을 기다리던 들어가기는 버린다.
  generation++
  useMediaStore.setState({ ...INITIAL, status: 'disconnected', outReason: 'islandLost' })
  await leaveRoom()
}

/**
 * 들어가지 못했거나(unavailable) 끊긴(disconnected) 방에 다시 들어간다 ([다시 연결]). 잠깐의 네트워크 문제로 실패해도
 * 섬을 옮기지 않고 다시 해 볼 수 있다. 섬에 들어가 있지 않거나, 이미 연결 중이거나, 섬 연결(STOMP)이 아직 끊겨 있으면
 * 아무것도 하지 않는다 (끊긴 동안 서버는 이미 퇴장을 확정해 토큰을 주지 않는다).
 */
export function retryIslandMedia(): void {
  const { status } = useMediaStore.getState()
  if (joinedIsland === null || (status !== 'unavailable' && status !== 'disconnected')) return
  if (useStompStatus.getState().status !== 'connected') return
  void joinIslandMedia(joinedIsland)
}

/**
 * 거리를 보고 누구를 듣고 볼지 맞춘다. 섬 화면이 0.3초마다(PROXIMITY_INTERVAL_MS) 부른다.
 *
 * @param me 내 아바타 위치
 * @param others userId → 그 사람의 위치. 위치를 모르는 사람은 넣지 않는다 (듣지 않음)
 * @returns 정한 결과. 방에 들어가 있지 않아도 계산해 둔다 (들어가면 그대로 맞춤). 화면에 쓸 일은 없고 개발 화면이 보여 준다
 */
export function updateProximity(
  me: GroundPoint,
  others: ReadonlyMap<number, GroundPoint>,
): ProximityDecision {
  const distances = new Map<number, number>()
  for (const [userId, point] of others) distances.set(userId, groundDistance(me, point))
  const decision = decideProximity(hearing, distances)
  hearing = decision.hearing
  volumes = decision.volumes
  videoOrder = decision.videos
  if (room) {
    for (const participant of room.remoteParticipants.values()) applyTo(participant)
    syncVideos()
  }
  return decision
}

/** 거리를 다시 볼 간격. 매 프레임 하지 않는다 (specs/media.md) */
export const PROXIMITY_INTERVAL_MS = 300

/** 마이크를 켜고 끈다. 사용자가 누른 순간이라 막혀 있던 소리 재생도 함께 푼다. */
export async function setMicrophone(on: boolean): Promise<void> {
  const current = room
  if (!current || useMediaStore.getState().status !== 'connected') return
  void unblockAudio()
  try {
    const publication = await current.localParticipant.setMicrophoneEnabled(on)
    // 켜기를 기다리는 중에 또 누르면 LiveKit이 앞의 것을 10초 기다리다 빈 값으로 끝낸다. 켜진 것이 아니므로 앞의 것에 맡긴다.
    if (current !== room || (on && !publication)) return
    useMediaStore.setState((s) => ({
      micOn: on,
      blocked: { ...s.blocked, microphone: false },
      allowed: { ...s.allowed, microphone: s.allowed.microphone || on },
      notice: null,
    }))
    if (!on) stopSpeaking('me')
  } catch (error) {
    if (current === room) {
      useMediaStore.setState((s) => ({
        micOn: false,
        blocked: { ...s.blocked, microphone: isPermissionError(error) },
        notice: deviceNotice(error, '마이크'),
      }))
    }
  }
}

/** 카메라를 켜고 끈다. */
export async function setCamera(on: boolean): Promise<void> {
  const current = room
  if (!current || useMediaStore.getState().status !== 'connected') return
  cameraWanted = on
  void unblockAudio()
  try {
    const publication = await current.localParticipant.setCameraEnabled(on)
    // 빈 값은 켜진 것이 아니다 (setMicrophone과 같음).
    if (current !== room || (on && !publication)) return
    if (on && !cameraWanted) {
      await current.localParticipant.setCameraEnabled(false)
      return
    }
    const track = on ? ((publication?.videoTrack as LocalVideoTrack | undefined) ?? null) : null
    useMediaStore.setState((s) => ({
      cameraOn: on,
      myVideo: track,
      blocked: { ...s.blocked, camera: false },
      allowed: { ...s.allowed, camera: s.allowed.camera || on },
      // 회의가 끝나 저절로 꺼질 때(releaseCamera) 마이크 안내까지 지우지 않게, 끌 때는 카메라 안내만 지운다.
      notice: on || s.notice === cameraNotice ? null : s.notice,
    }))
  } catch (error) {
    if (current === room) {
      // 버튼이 이미 사라졌으면(releaseCamera) 안내할 것이 없다.
      cameraNotice = on && !cameraWanted ? null : deviceNotice(error, '카메라')
      useMediaStore.setState((s) => ({
        cameraOn: false,
        myVideo: null,
        blocked: { ...s.blocked, camera: isPermissionError(error) },
        notice: cameraNotice ?? s.notice,
      }))
    }
  }
}

/**
 * 카메라 버튼이 화면에서 사라질 때 카메라를 끈다 (CameraButton이 부름). 끌 버튼이 없는데 켜져 있는 일이 없게 한다.
 * 권한 창을 기다리는 중이었으면, 나중에 허용해도 켜진 채로 두지 않는다 (setCamera).
 */
export async function releaseCamera(): Promise<void> {
  cameraWanted = false
  const { cameraOn, notice } = useMediaStore.getState()
  if (notice !== null && notice === cameraNotice) useMediaStore.setState({ notice: null })
  if (cameraOn) await setCamera(false)
}

/** 브라우저가 막은 소리 재생을 푼다. 사용자가 무언가를 누른 순간에만 성공한다. */
export async function unblockAudio(): Promise<void> {
  const current = room
  if (!current) return
  speakingMeter?.resume()
  try {
    await current.startAudio()
  } catch {
    // 누른 순간이 아니면 실패한다. 다음에 누를 때 다시 해 본다.
  }
  if (current === room) useMediaStore.setState({ audioBlocked: !current.canPlaybackAudio })
}

function createRoom(): Room {
  // adaptiveStream: 화면에 작게 그리는 영상은 작은 해상도로 받는다. dynacast: 아무도 받지 않는 화질은 올리지 않는다.
  const next = new Room({ adaptiveStream: true, dynacast: true })
  next
    .on(RoomEvent.TrackPublished, (_publication, participant) => {
      if (next === room) applyTo(participant)
    })
    .on(RoomEvent.TrackMuted, (publication, participant) => {
      // 켜 둔 채 브라우저에서 권한을 막거나 장치를 빼면 LiveKit이 스스로 끈다. 버튼이 켜진 색으로 남지 않게 맞춘다.
      if (next !== room || !participant.isLocal) return
      if (publication.source === Track.Source.Microphone) {
        useMediaStore.setState({ micOn: false })
        stopSpeaking('me')
      } else if (publication.source === Track.Source.Camera) {
        useMediaStore.setState({ cameraOn: false, myVideo: null })
      }
    })
    .on(RoomEvent.TrackSubscribed, (track, _publication, participant) => {
      if (next === room) onSubscribed(track, participant)
    })
    .on(RoomEvent.TrackUnsubscribed, (track, _publication, participant) => {
      detachAudio(track)
      if (next !== room) return
      syncVideos()
      // 소리를 받지 않게 된 사람은 말을 멈췄다는 알림도 오지 않는다. 켜진 채로 남지 않게 여기서 끈다.
      if (track.kind === Track.Kind.Audio) stopSpeaking(Number(participant.identity))
    })
    .on(RoomEvent.ActiveSpeakersChanged, (speakers) => {
      // 지금 말하는 사람 전체가 온다 (바뀐 사람만이 아님).
      if (next !== room) return
      reportedSpeakers = new Set(speakers.map((p) => (p.isLocal ? 'me' : Number(p.identity))))
      syncSpeaking()
    })
    .on(RoomEvent.ParticipantDisconnected, () => {
      if (next === room) syncVideos()
    })
    .on(RoomEvent.AudioPlaybackStatusChanged, () => {
      if (next === room) useMediaStore.setState({ audioBlocked: !next.canPlaybackAudio })
    })
    .on(RoomEvent.Disconnected, (reason) => {
      if (next !== room) return
      room = null
      clearAudio()
      stopMeasuring()
      // 내가 나간 것(CLIENT_INITIATED)은 leaveIslandMedia가 상태를 정리한다.
      if (reason === DisconnectReason.CLIENT_INITIATED) return
      useMediaStore.setState({
        ...INITIAL,
        status: 'disconnected',
        outReason: disconnectedReason(reason),
      })
    })
  return next
}

/** 지금 소리를 잴 사람들: 마이크를 켠 나와, 내가 소리를 받고 있고 마이크를 켠 사람들. */
function audibleTracks(): ReadonlyMap<number | 'me', MediaStreamTrack> {
  const tracks = new Map<number | 'me', MediaStreamTrack>()
  if (!room) return tracks
  const add = (id: number | 'me', participant: Participant) => {
    const publication = participant.getTrackPublication(Track.Source.Microphone)
    const track = publication?.audioTrack?.mediaStreamTrack
    if (track && !publication.isMuted) tracks.set(id, track)
  }
  if (useMediaStore.getState().micOn) add('me', room.localParticipant)
  for (const participant of room.remoteParticipants.values()) {
    add(Number(participant.identity), participant)
  }
  return tracks
}

/** 잰 것과 LiveKit이 알려 준 것을 합쳐 화면 상태에 옮긴다. 0.1초마다 불리므로 바뀔 때만 옮긴다. */
function syncSpeaking(): void {
  const speaking = new Set([...measuredSpeakers, ...reportedSpeakers])
  const before = useMediaStore.getState().speaking
  if (before.size === speaking.size && [...speaking].every((id) => before.has(id))) return
  useMediaStore.setState({ speaking })
}

/** 말하는 사람들에서 뺀다. 다음에 재거나 알림이 오기를 기다리지 않고 바로 꺼야 할 때 쓴다 (마이크를 끔, 소리를 받지 않게 됨). */
function stopSpeaking(userId: number | 'me'): void {
  const without = (ids: ReadonlySet<number | 'me'>) =>
    new Set([...ids].filter((id) => id !== userId))
  measuredSpeakers = without(measuredSpeakers)
  reportedSpeakers = without(reportedSpeakers)
  syncSpeaking()
}

/** 방에서 나올 때 소리 재기를 멈춘다. 화면 상태는 부르는 쪽이 INITIAL로 비운다. */
function stopMeasuring(): void {
  speakingMeter?.stop()
  speakingMeter = null
  measuredSpeakers = NOBODY
  reportedSpeakers = NOBODY
}

/** 한 사람의 트랙을 지금 결정대로 받거나 끊고, 볼륨을 맞춘다. */
function applyTo(participant: RemoteParticipant): void {
  const userId = Number(participant.identity)
  const hear = hearing.has(userId)
  const see = videoOrder.includes(userId)
  for (const publication of participant.trackPublications.values()) {
    const want = publication.kind === Track.Kind.Audio ? hear : see
    // 같은 값을 다시 보내면 서버에 요청이 매번 간다. 바뀔 때만 보낸다.
    if (publication.isDesired !== want) publication.setSubscribed(want)
  }
  const volume = volumes.get(userId)
  if (hear && volume !== undefined) participant.setVolume(volume)
}

function onSubscribed(track: RemoteTrack, participant: RemoteParticipant): void {
  if (track.kind === Track.Kind.Audio) {
    // 소리는 <audio>에 붙여야 난다. 볼륨(setVolume)은 붙인 요소에 걸린다.
    const element = track.attach()
    audioElements.set(track, element)
    getAudioHolder().appendChild(element)
    const volume = volumes.get(Number(participant.identity))
    if (volume !== undefined) participant.setVolume(volume)
    return
  }
  syncVideos()
}

/** 받고 있는 영상을 가까운 순서로 화면 상태에 옮긴다. */
function syncVideos(): void {
  const current = room
  if (!current) return
  const videos: MediaState['videos'] = []
  for (const userId of videoOrder) {
    const participant = current.remoteParticipants.get(String(userId))
    const track = participant?.getTrackPublication(Track.Source.Camera)?.videoTrack
    if (track) videos.push({ userId, track: track as RemoteVideoTrack })
  }
  const before = useMediaStore.getState().videos
  const same =
    before.length === videos.length &&
    before.every((v, i) => v.userId === videos[i]?.userId && v.track === videos[i]?.track)
  if (!same) useMediaStore.setState({ videos })
}

async function leaveRoom(): Promise<void> {
  const current = room
  room = null
  hearing = new Set()
  videoOrder = []
  volumes = new Map()
  clearAudio()
  stopMeasuring()
  if (current) await current.disconnect()
}

function getAudioHolder(): HTMLElement {
  if (!audioHolder) {
    audioHolder = document.createElement('div')
    audioHolder.hidden = true
    document.body.appendChild(audioHolder)
  }
  return audioHolder
}

/**
 * 구독을 끊은 소리의 <audio>를 지운다. 라이브러리가 이 이벤트 전에 이미 떼어 두어서 track.detach()는 빈 목록을 준다.
 * 그래서 붙일 때 기억해 둔 요소를 지운다 (기억하지 않으면 다가갔다 멀어질 때마다 빈 <audio>가 쌓인다).
 */
function detachAudio(track: RemoteTrack): void {
  const element = audioElements.get(track)
  if (!element) return
  audioElements.delete(track)
  track.detach(element)
  element.remove()
}

function clearAudio(): void {
  for (const [track, element] of audioElements) track.detach(element)
  audioElements.clear()
  audioHolder?.replaceChildren()
}

function joinFailedReason(error: unknown): OutReason {
  // 나머지: 서버에 설정이 없음(503 MEDIA_UNAVAILABLE), 서버가 응답하지 않음, 토큰은 받았는데 LiveKit이 받아 주지 않음(무료 한도 초과 등)
  return getApiError(error)?.code === 'NOT_ISLAND_MEMBER' ? 'notMember' : 'unavailable'
}

function disconnectedReason(reason: DisconnectReason | undefined): OutReason {
  if (reason === DisconnectReason.PARTICIPANT_REMOVED) return 'removed'
  // 다른 탭에 밀려난 것(DUPLICATE_IDENTITY)도 여기다. 보통은 섬 연결이 먼저 멈춰(REPLACED) 섬 화면의 안내만 보이고 이 까닭은 보이지 않는다.
  return 'disconnected'
}

function isPermissionError(error: unknown): boolean {
  return error instanceof Error && error.name === 'NotAllowedError'
}

function deviceNotice(error: unknown, device: '마이크' | '카메라'): string {
  const name = error instanceof Error ? error.name : ''
  // 권한 창을 닫기만 했으면 다시 누를 때 또 묻지만, 막았으면 묻지 않는다. 둘을 구분할 수 없는 브라우저가 있어 두 방법을 함께 알려 준다.
  if (isPermissionError(error))
    return `${device} 권한이 없어요. 다시 눌러도 묻지 않으면 주소창 옆 아이콘에서 허용해 주세요`
  if (name === 'NotFoundError') return `${device}를 찾지 못했어요`
  if (name === 'NotReadableError') return `${device}를 다른 프로그램이 쓰고 있어요`
  return `${device}를 켜지 못했어요`
}
