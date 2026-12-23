/**
 * 누가 말하는지 브라우저가 소리의 크기로 정한다 (specs/media.md "말하는 사람"). LiveKit을 모르고, 트랙만 받는다.
 *
 * LiveKit 서버도 말하는 사람을 알려 주지만 기준이 높아(약 -35dB) 보통 목소리로 말하면 빠지는 일이 잦고, 클라이언트가 바꿀 수 없다.
 * 그래서 내 마이크와 받고 있는 소리를 여기서 직접 잰다. 모두 같은 기준으로 재므로 내 화면과 상대 화면이 어긋나지 않는다.
 */

/** 이보다 크면 말하는 것으로 본다 (dB, 가장 큰 소리가 0) */
const SPEAKING_ON_DB = -50
/** 말하는 중에는 이보다 작아져야 멈춘 것으로 본다. 켜는 기준과 벌려 두어 경계에서 깜빡이지 않게 한다 */
const SPEAKING_OFF_DB = -56
/** 멈춘 뒤에도 이만큼 잴 때까지는 말하는 중으로 둔다 (0.8초). 문장 사이에 숨을 쉴 때마다 꺼지지 않게 한다 */
const HOLD_COUNT = 8
/** 소리를 재는 간격 */
const MEASURE_INTERVAL_MS = 100
/** 한 번에 재는 길이. 48kHz에서 약 85ms라 간격(100ms)을 거의 채운다 */
const SAMPLES = 4096
/** 한 번 잰 것을 나누는 조각 수 (하나가 약 21ms) */
const PARTS = 4

/**
 * 말하는 중으로 볼 남은 횟수. 0이면 말하지 않는 것이다.
 *
 * @param left 앞에서 정한 남은 횟수
 * @param db 방금 잰 크기
 */
export function nextHold(left: number, db: number): number {
  if (db > (left > 0 ? SPEAKING_OFF_DB : SPEAKING_ON_DB)) return HOLD_COUNT
  return Math.max(left - 1, 0)
}

/**
 * 소리의 크기 (dB). 소리가 전혀 없으면 -Infinity. 전체의 평균이 아니라, 넷으로 나눈 조각 중 두 번째로 조용한 것의 크기다:
 * 목소리처럼 이어지는 소리만 크게 나오고, 키보드나 책상을 치는 짧은 소리는 한두 조각에만 있어 작게 나온다.
 */
export function loudness(samples: Float32Array): number {
  const length = Math.floor(samples.length / PARTS)
  const powers = Array.from({ length: PARTS }, (_, part) => {
    let sum = 0
    for (const sample of samples.subarray(part * length, (part + 1) * length)) sum += sample ** 2
    return sum / length
  }).sort((a, b) => a - b)
  return 10 * Math.log10(powers[1] ?? 0)
}

type Meter = {
  track: MediaStreamTrack
  source: MediaStreamAudioSourceNode
  analyser: AnalyserNode
  /** 말하는 중으로 볼 남은 횟수 (nextHold) */
  hold: number
}

/**
 * 여러 사람의 소리를 MEASURE_INTERVAL_MS마다 재는 것. 누구의 어떤 트랙을 잴지는 잴 때마다 물어본다: 마이크를 바꾸거나 다시 켜면
 * 트랙이 바뀌는데, 바뀌는 때를 하나하나 따라가지 않아도 된다.
 *
 * 재기만 하고 소리를 내지 않으므로(스피커에 잇지 않음) 듣는 소리와 볼륨은 그대로다.
 * 브라우저가 소리 처리를 허락하지 않은 동안(페이지를 아직 누르지 않음)에는 아무도 말하지 않는 것으로 나온다.
 *
 * @param targets 지금 잴 사람과 그 소리 트랙
 * @param onMeasured 잴 때마다 말하고 있는 사람들을 받는다
 */
export function createSpeakingMeter<Id>(
  targets: () => ReadonlyMap<Id, MediaStreamTrack>,
  onMeasured: (speaking: ReadonlySet<Id>) => void,
): { resume: () => void; stop: () => void } {
  let context: AudioContext | null = null
  const meters = new Map<Id, Meter>()
  /** 브라우저가 재지 못하게 한 트랙. 잴 때마다 다시 해 보지 않는다 */
  const refused = new WeakSet<MediaStreamTrack>()
  const samples = new Float32Array(SAMPLES)

  const remove = (id: Id, meter: Meter) => {
    meter.source.disconnect()
    meters.delete(id)
  }

  const add = (id: Id, track: MediaStreamTrack) => {
    context ??= new AudioContext()
    const source = context.createMediaStreamSource(new MediaStream([track]))
    const analyser = context.createAnalyser()
    analyser.fftSize = SAMPLES
    source.connect(analyser)
    meters.set(id, { track, source, analyser, hold: 0 })
  }

  const resume = () => {
    // 누른 순간이 아니라서 거절되면 다음에 다시 해 본다.
    if (context && context.state !== 'running') context.resume().catch(() => undefined)
  }

  const measure = () => {
    const wanted = targets()
    for (const [id, meter] of meters) {
      if (wanted.get(id) !== meter.track) remove(id, meter)
    }
    for (const [id, track] of wanted) {
      if (meters.has(id) || refused.has(track)) continue
      try {
        add(id, track)
      } catch {
        // 파이어폭스는 마이크와 스피커의 샘플 속도가 다르면 거절한다. 이 사람은 재지 않는다.
        refused.add(track)
      }
    }
    // 허락 전에 부르면 크롬이 끝나지 않는 약속을 준다. 한 번이라도 누른 뒤에만 다시 켜 본다.
    if (navigator.userActivation?.hasBeenActive) resume()

    const speaking = new Set<Id>()
    for (const [id, meter] of meters) {
      if (context?.state === 'running') {
        meter.analyser.getFloatTimeDomainData(samples)
        meter.hold = nextHold(meter.hold, loudness(samples))
      } else {
        meter.hold = 0
      }
      if (meter.hold > 0) speaking.add(id)
    }
    onMeasured(speaking)
  }

  const timer = window.setInterval(measure, MEASURE_INTERVAL_MS)
  return {
    resume,
    stop: () => {
      window.clearInterval(timer)
      for (const [id, meter] of meters) remove(id, meter)
      void context?.close()
      context = null
    },
  }
}
