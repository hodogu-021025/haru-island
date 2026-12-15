# ③ 실시간 채팅

> **담당: weenybeeny03** · 팀장의 설계에서 이 기능 부분을 옮긴 문서입니다. 설계를 바꿔야 하면 팀장과 상의한 뒤 이 파일을 PR로 고칩니다. 코드 규칙은 [CONVENTIONS.md](../CONVENTIONS.md)에 있습니다.

| 종류 | 보내는 곳 | 받는 곳 | 저장 |
|---|---|---|---|
| 전체 채팅 | `/app/island/{islandId}/chat` | `/topic/island/{islandId}/chat` | DB 저장 (최근 내역은 입장 시 REST로 조회, [아래](#chat-history)) |
| 근접 말풍선 | `/app/island/{islandId}/chat/local` | `/user/queue/chat/local` | **저장 안 함** |
| 귓속말 | `/app/island/{islandId}/whisper` (`toUserId` 포함) | `/user/queue/whisper` | **저장 안 함**. 브라우저에 떠 있는 동안만 유지 |

근접 말풍선과 귓속말은 **저장하지 않습니다.** DB 쓰기가 줄고, 사적인 대화를 서버에 남기지 않아 개인정보 관리 부담도 없습니다. 그래서 신고 대상도 저장되는 전체 채팅으로 한정했습니다 ([⑧ 관리자](admin.md#admin)).

<a id="chat-history"></a>
## 전체 채팅 저장과 기록 조회
- 서버는 전체 채팅을 **DB에 먼저 저장한 뒤** 저장된 `id`를 붙여 발행합니다. 신고(`CHAT_MESSAGE`)와 관리자의 메시지 가리기가 이 `id`로 메시지를 가리킵니다.
  ```json
  // /topic/island/{islandId}/chat
  { "type": "MESSAGE", "id": 99, "userId": 7, "nickname": "민수", "content": "안녕", "sentAt": "2026-12-03T11:15:00Z" }
  ```
- 섬에 들어오면 `GET /api/islands/{islandId}/chat-messages?before={id}&size=50`으로 최근 기록을 받고, 위로 스크롤하면 `before`로 더 받습니다 (id 기준 페이지네이션). 섬 멤버만 조회할 수 있습니다 (`403 NOT_ISLAND_MEMBER`).
- 데이터: `chat_messages` (`island_id`, `sender_id`, `content`, `blinded`, `sent_at`), `(island_id, id)` 인덱스. 가린 메시지는 내용 대신 "관리자가 가린 메시지입니다"를 돌려줍니다. 보낸 사람이 탈퇴했으면 닉네임 자리에 "탈퇴한 사용자"를 넣습니다.
- 섬이 삭제되면(섬장 탈퇴) 그 섬의 기록도 함께 지웁니다. 신고에는 원문을 복사해 두었으므로 처리에 문제가 없고, 그래서 `reports.target_id`에는 FK를 걸지 않습니다.

## 근접 말풍선은 서버가 대상을 고릅니다
- 모든 사람에게 보내고 프론트에서 거리로 걸러내면, 실제로는 **모두가 메시지를 받습니다.** 개발자 도구만 열어도 다른 사람의 근접 대화가 보입니다.
- 그래서 서버가 메모리의 좌표로 **반경 안에 있는 사람을 골라 각자의 개인 큐(`/user/queue/...`)로만** 보냅니다.
- 받은 메시지는 drei의 `<Html>`로 보낸 사람의 아바타 머리 위에 말풍선으로 몇 초간 띄웁니다.
- 받을 사람은 `WorldFacade.nearbyUsers(userId, islandId)`로 고릅니다 (8m 안, [world.md 근접 대상](world.md#근접-대상)). 가까이에 아무도 없으면 아무에게도 보내지 않고, 오류도 아닙니다
- 받는 사람에게만 보내고 **보낸 사람에게는 돌려주지 않습니다.** 저장하지 않으므로 화면이 자기가 친 글을 자기 아바타 위에 그대로 띄웁니다 (귓속말과 같은 방식)
- 한 사람에게 보내기가 실패해도 나머지에게는 보냅니다
- 저장하지 않아 `id`가 없고, 이 주소로는 근접 말풍선만 오므로 `type`도 없습니다

  ```json
  // /user/queue/chat/local
  { "fromUserId": 7, "fromNickname": "민수", "content": "안녕", "sentAt": "2026-12-15T05:15:00Z" }
  ```

## 말풍선·이름표 렌더링 성능
- `<Html>`은 매 프레임 3D 좌표를 화면 좌표로 바꿔 DOM을 움직이기 때문에, 개수가 늘면 프레임이 떨어집니다.
- **말풍선**: 메시지가 없을 때는 `<Html>`을 아예 렌더링하지 않고, 메시지가 오면 **약 4초 동안만 마운트**했다가 언마운트합니다.
- **이름표**: 항상 떠 있어야 하므로 `<Html>` 대신 drei의 `<Text>` + `<Billboard>`(WebGL로 그리는 글자)를 씁니다. DOM을 쓰지 않아 접속자가 많아도 부담이 작습니다.
  - 모양은 흰색 92% 알약 위에 진한 글자(`#1f2933`)이고, 머리 꼭대기 바로 위에 둡니다. 캐릭터마다 키가 달라서 높이는 모델에서 잽니다. 말풍선은 이름표 위에 띄웁니다.
  - 글꼴은 Pretendard Medium에서 글자를 나눈 판(`frontend/public/fonts/nameplate-*.woff`)입니다. 자주 쓰는 한글 2,350자와 영문은 처음에 받고, 나머지 한글은 그런 글자가 든 닉네임이 나올 때 받습니다 ([ASSETS.md](../frontend/ASSETS.md)). drei `<Text>`의 기본 글꼴에는 한글이 없습니다.
  - 나무·울타리 뒤에서도 가리지 않게 깊이 검사를 끄고 다른 물체보다 나중에 그립니다.
- 말풍선 내용이 바뀔 때 3D 씬 전체가 다시 렌더링되지 않도록, 말풍선 상태는 아바타별로 Zustand selector로 구독합니다.

## 공통 규칙
- 메시지 길이 제한 (예: 200자), 너무 빠른 연속 전송 제한. 걸리면 연결을 끊지 않고 `/user/queue/errors`로 `INVALID_INPUT` / `TOO_MANY_REQUESTS`를 보냅니다 ([에러 응답](errors.md#errors))
- 메시지는 HTML이 아니라 **텍스트로만** 렌더링 (스크립트 삽입 방지)
- 보낼 때 금칙어를 `***`로 바꾸고, 관리자가 가린 전체 채팅은 `BLINDED` 이벤트로 화면에서도 가립니다 ([⑧ 관리자](admin.md#admin))
- `/user/queue/...`가 동작하려면 STOMP CONNECT 때 JWT로 사용자를 인증해 두어야 합니다 ([WebSocket 연결 인증](world.md) 참고)
- `/topic/island/{islandId}/...`를 구독할 때 **그 섬의 멤버인지** 서버에서 확인합니다. 멤버가 아니면 `NOT_ISLAND_MEMBER`로 거부합니다
- **보내는 것도 확인합니다.** 구독만 막으면 멤버가 아닌 사람이 `/app/island/{islandId}/chat`으로 남의 섬에 메시지를 보낼 수 있습니다. 서버는 `/app/island/{islandId}/...`로 온 메시지의 섬이 **보낸 사람이 지금 들어가 있는 섬**인지 확인하고, 아니면 `NOT_ISLAND_MEMBER`로 거부합니다 (구독 거부와 달리 **연결은 끊지 않고** `/user/queue/errors`로 보냅니다)
- 귓속말은 **같은 섬에 접속 중인 사람에게만** 보낼 수 있습니다. `toUserId`만 알면 아무에게나 보낼 수 있게 두면 폐쇄형이 깨집니다. 주소가 `/app/island/{islandId}/whisper`라서 바로 위의 "보낸 사람이 지금 들어가 있는 섬인지" 확인이 그대로 걸리고, 받는 사람도 같은 섬에 있는지 함께 확인합니다 (서버는 한 사람을 한 섬에만 두므로, 둘 다 그 섬에 있다는 것이 "같은 섬에 있다"와 같은 뜻입니다)
  - 받는 사람이 그 섬에 없으면 `NOT_FOUND`입니다. **없는 회원일 때도 같습니다.** 나누어 답하면 `toUserId`를 하나씩 넣어 보며 누가 어느 섬에 있는지 알아낼 수 있습니다
  - 자기 자신에게는 보낼 수 없습니다 (`INVALID_INPUT`)
  - 받는 사람에게만 보내고 **보낸 사람에게는 돌려주지 않습니다.** 저장하지 않으므로 화면이 자기가 친 글을 그대로 띄웁니다
  - 저장하지 않아 `id`가 없고, 이 주소로는 귓속말만 오므로 `type`도 없습니다 (전체 채팅은 한 주소로 `MESSAGE`와 `BLINDED`가 같이 와서 `type`으로 구분합니다)

    ```json
    // /user/queue/whisper
    { "fromUserId": 7, "fromNickname": "민수", "content": "안녕", "sentAt": "2026-12-15T11:15:00Z" }
    ```

**다른 기능이 쓰는 `ChatFacade` 메서드**: `countOpenReports()`(아직 처리하지 않은 신고 수. 섬을 가리지 않는 전체 수. 관리자 대시보드), `countWarnings(userId)`(그 회원이 받은 경고 수. 확인했는지와 상관없이 전부 세고, 경고가 없거나 없는 회원이면 `0`. 관리자 회원 상세), `containsBannedWord(text)`(글에 금칙어가 들어 있는지. 대소문자를 구분하지 않고 낱말 안에 끼어 있어도 찾음. 메모리의 목록을 봐서 DB를 읽지 않음. 가입할 때 닉네임 거부 — [⑧ 관리자](admin.md#admin) "금칙어").
