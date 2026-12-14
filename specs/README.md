# 기능 명세

기능마다 무엇을 만들어야 하는지 적은 문서입니다: 규칙, 테이블, API, 에러 코드, 다른 기능과 맞물리는 곳. 팀장의 설계에서 기능별로 옮겼습니다.

- 코드를 어떻게 써야 하는지는 [CONVENTIONS.md](../CONVENTIONS.md), 누가 무엇을 맡는지는 [CONVENTIONS.md의 역할 분담](../CONVENTIONS.md#roles)에 있습니다.
- **명세와 다르게 만들어야 하면 혼자 바꾸지 말고** 팀장과 상의한 뒤, 코드와 함께 이 폴더의 파일도 PR로 고칩니다. 명세와 코드가 달라지면 그 API를 쓰는 다른 담당이 틀린 정보로 개발하게 됩니다.
- "예:"라고 적힌 숫자(호출 제한 횟수 등)는 시작값입니다. 구현하면서 조정해도 됩니다.
- 문서 안의 "①", "⑥" 같은 번호는 아래 표의 번호입니다.

## 내가 읽을 문서

| 담당 | 내 기능 | 함께 읽을 것 |
|---|---|---|
| 팀장 (hodogu-021025) | [회원가입·로그인](auth.md), 3D 장면, 배포 | 전부 |
| donggu1121 | [⑥ 섬과 멤버](island.md), [호출 횟수 제한](rate-limit.md) | [②의 섬 입장·퇴장](world.md), [⑦의 섬 테마](shop.md) |
| kpj9218 | [② 이동 동기화와 WebSocket 연결](world.md), [⑤ 근접 음성/화상](media.md) | [⑥의 섬 입장](island.md#island-enter), [⑧의 강제 접속 종료](admin.md#force-logout) |
| weenybeeny03 | [③ 실시간 채팅](chat.md), [⑧ 관리자](admin.md) 중 신고·경고·채팅 관리 | [②의 WebSocket 연결](world.md), [호출 횟수 제한](rate-limit.md) |
| fhxjzk | [④ 공유 캘린더](calendar.md), [⑩ 하루 기록](record.md), [⑪ 여행 계획](trip.md) | [⑨의 일정 조회](ai.md#ai-query) (AI가 일정 조회를 가져다 씀) |
| DOHYEON0330 | [⑨ AI 섬지기](ai.md), [⑧ 관리자](admin.md) 중 화면 틀·대시보드·회원 정지·조치 이력 | [④의 일정 API](calendar.md), [호출 횟수 제한](rate-limit.md) |
| Leedong77 | [⑦ 결제와 상점](shop.md), [⑧ 관리자](admin.md) 중 문의·공지와 결제·재화 관리 | [⑥의 섬 테마 적용](island.md) |

## 모두 읽을 문서

| 문서 | 내용 |
|---|---|
| [에러 코드](errors.md) | 기능별 에러 코드 표. **새 코드를 만들면 여기에 추가합니다** |
| [보안 정리](security.md) | 무엇을 서버가 판단해야 하는지. 프론트에서 숨기는 것은 권한이 아닙니다 |
| [회원](users.md) | 다른 기능에서 회원을 가리키는 법(외래 키, 엔티티 참조)과 이름을 보여 주는 법(`displayName()`) |
| [회원가입·로그인](auth.md) | 컨트롤러에서 로그인한 사용자 꺼내기(`AuthUser`), 테스트의 `@WithAuthUser`, 가입·로그인 API |

## 전체 목록

| 번호 | 문서 | 담당 |
|---|---|---|
| ② | [멀티플레이 이동 동기화와 WebSocket 연결](world.md) | kpj9218 |
| ③ | [실시간 채팅](chat.md) | weenybeeny03 |
| ④ | [공유 캘린더](calendar.md) | fhxjzk |
| ⑤ | [근접 음성/화상](media.md) | kpj9218 |
| ⑥ | [섬과 멤버](island.md) | donggu1121 |
| ⑦ | [결제와 상점](shop.md) | Leedong77 |
| ⑧ | [관리자](admin.md) | DOHYEON0330, weenybeeny03, Leedong77 |
| ⑨ | [AI 섬지기](ai.md) | DOHYEON0330 |
| ⑩ | [하루 기록](record.md) | fhxjzk |
| ⑪ | [여행 계획](trip.md) | fhxjzk |
| - | [호출 횟수 제한 공통 기능](rate-limit.md) | donggu1121 |
| - | [회원](users.md), [회원가입·로그인](auth.md) | 팀장 |
| - | [에러 코드](errors.md), [보안 정리](security.md) | 모두 |

①(아바타 이동·충돌·센서 같은 3D 장면)은 팀장이 맡아서 이 폴더에 없습니다.
