/**
 * 날짜를 'YYYY-MM-DD' 문자열로 바꾼다 (브라우저 현지 날짜 기준).
 *
 * 종일 일정·하루 기록처럼 "날짜"를 서버에 보낼 때 쓴다. date.toISOString()은 UTC 날짜를 돌려줘서,
 * 한국 시간 오전 9시 전에는 하루 전 날짜가 되므로 날짜에 쓰지 않는다. 시각을 보낼 때는 toISOString()을 써도 된다.
 */
export function toDateString(date: Date): string {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}
