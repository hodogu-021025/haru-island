import { useCallback, useEffect, useRef, useState } from 'react'

/*
 * 브라우저 내장 Web Speech API(SpeechRecognition)로 말을 글자로 바꾼다.
 * Chrome·Edge·Safari는 지원하고 Firefox는 지원하지 않는다. TypeScript 기본 타입에 없어서 쓰는 부분만 직접 적는다.
 */
type RecognitionAlternative = { transcript: string }
type RecognitionResult = { isFinal: boolean; 0: RecognitionAlternative }
type RecognitionEvent = { resultIndex: number; results: ArrayLike<RecognitionResult> }
type RecognitionErrorEvent = { error: string }

type Recognition = {
  lang: string
  interimResults: boolean
  continuous: boolean
  maxAlternatives: number
  start: () => void
  stop: () => void
  abort: () => void
  onstart: (() => void) | null
  onresult: ((event: RecognitionEvent) => void) | null
  onerror: ((event: RecognitionErrorEvent) => void) | null
  onend: (() => void) | null
}

type RecognitionConstructor = new () => Recognition

function getRecognitionConstructor(): RecognitionConstructor | undefined {
  if (typeof window === 'undefined') return undefined
  const w = window as unknown as {
    SpeechRecognition?: RecognitionConstructor
    webkitSpeechRecognition?: RecognitionConstructor
  }
  return w.SpeechRecognition ?? w.webkitSpeechRecognition
}

/** 인식 오류 코드를 사용자에게 보여 줄 문구로 바꾼다. 사용자가 멈춘 경우(aborted)는 안내하지 않는다. */
function toErrorMessage(code: string): string | null {
  switch (code) {
    case 'aborted':
      return null
    case 'not-allowed':
    case 'service-not-allowed':
      return '마이크 권한이 꺼져 있어요. 주소창 옆 아이콘에서 마이크를 허용하거나, 아래에 직접 입력해 주세요.'
    case 'no-speech':
      return '말소리가 들리지 않았어요. 마이크 버튼을 눌러 다시 말하거나 직접 입력해 주세요.'
    case 'audio-capture':
      return '마이크를 찾지 못했어요. 마이크 연결을 확인하거나 직접 입력해 주세요.'
    case 'network':
      return '음성 인식 서버에 연결하지 못했어요. 직접 입력해 주세요.'
    default:
      return '음성 인식이 끊겼어요. 다시 말하거나 직접 입력해 주세요.'
  }
}

/** 인식을 멈추고, 멈춘 뒤에 도착하는 이벤트가 화면 상태를 바꾸지 못하게 핸들러를 모두 뗀다. */
function detachAndAbort(recognition: Recognition | null) {
  if (!recognition) return
  recognition.onstart = null
  recognition.onresult = null
  recognition.onerror = null
  recognition.onend = null
  recognition.abort()
}

type Options = {
  /** 확정된 문장. 입력창 뒤에 이어 붙인다. */
  onFinal: (text: string) => void
}

export function useSpeechRecognition({ onFinal }: Options) {
  const [supported] = useState(() => getRecognitionConstructor() !== undefined)
  const [listening, setListening] = useState(false)
  // 아직 확정되지 않은 중간 결과. 말하는 동안 흐리게 보여 주기만 한다.
  const [interim, setInterim] = useState('')
  const [error, setError] = useState<string | null>(null)

  const recognitionRef = useRef<Recognition | null>(null)
  const onFinalRef = useRef(onFinal)
  useEffect(() => {
    onFinalRef.current = onFinal
  }, [onFinal])

  const stop = useCallback(() => {
    recognitionRef.current?.stop()
  }, [])

  const start = useCallback(() => {
    const Ctor = getRecognitionConstructor()
    if (!Ctor) return
    // 앞의 인식이 늦게 보내는 onend가 새 인식의 "듣는 중" 상태를 끄지 않게 핸들러를 먼저 뗀다.
    detachAndAbort(recognitionRef.current)

    const recognition = new Ctor()
    recognition.lang = 'ko-KR'
    recognition.interimResults = true
    // 한 문장을 말하고 멈추면 끝난다. iOS Safari는 continuous를 제대로 지원하지 않는다.
    recognition.continuous = false
    recognition.maxAlternatives = 1

    recognition.onstart = () => {
      setError(null)
      setListening(true)
    }
    recognition.onresult = (event) => {
      let finalText = ''
      let interimText = ''
      for (let i = event.resultIndex; i < event.results.length; i += 1) {
        const result = event.results[i]
        if (!result) continue
        if (result.isFinal) finalText += result[0].transcript
        else interimText += result[0].transcript
      }
      setInterim(interimText)
      if (finalText.trim()) onFinalRef.current(finalText.trim())
    }
    recognition.onerror = (event) => {
      setError(toErrorMessage(event.error))
    }
    recognition.onend = () => {
      setListening(false)
      setInterim('')
      if (recognitionRef.current === recognition) recognitionRef.current = null
    }

    recognitionRef.current = recognition
    try {
      recognition.start()
    } catch {
      // 새로 만든 인식이 시작하지 못하면(드묾) 듣지 않는 상태로 되돌린다.
      recognitionRef.current = null
      setListening(false)
      setInterim('')
    }
  }, [])

  // 창이 닫히면(컴포넌트가 사라지면) 마이크를 끈다.
  useEffect(() => {
    return () => {
      detachAndAbort(recognitionRef.current)
      recognitionRef.current = null
    }
  }, [])

  return { supported, listening, interim, error, start, stop }
}
