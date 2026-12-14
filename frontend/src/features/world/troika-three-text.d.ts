/**
 * troika-three-text(drei `<Text>`가 쓰는 글자 그리기)에는 타입 정의가 없다. 장면 글꼴 설정(assets.ts)이 쓰는 함수만 적는다.
 */
declare module 'troika-three-text' {
  /**
   * 모든 Text가 함께 쓰는 설정. 첫 글자를 그리기 전에 불러야 한다.
   * defaultFontURL: 각 Text의 font에 없는 글자를 찾을 글꼴. 그런 글자가 나올 때 처음 받는다.
   */
  export function configureTextBuilder(config: { defaultFontURL?: string | null }): void
}
