/**
 * 섬지기와 대화 중인지 (내 화면에서만). 섬지기에게 말을 걸어 AI 창을 연 동안 true다. 그동안 섬지기는 멈춰 나를 바라보고,
 * 창이 닫히면 계산된 자리로 돌아간다 (specs/ai.md). 오른쪽 아래의 토끼 버튼으로 연 AI 창은 대화로 치지 않는다.
 *
 * 섬지기는 매 프레임 이 값을 읽기만 하므로 React 상태가 아니라 모듈 변수로 둔다 (CONVENTIONS: 매 프레임 읽는 값은 구독하지 않음).
 */
let talking = false

export function startKeeperTalk(): void {
  talking = true
}

export function endKeeperTalk(): void {
  talking = false
}

export function isTalkingToKeeper(): boolean {
  return talking
}
