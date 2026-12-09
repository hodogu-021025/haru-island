<a id="calendar"></a>
# ④ 공유 캘린더

> **담당: fhxjzk** · 팀장의 설계에서 이 기능 부분을 옮긴 문서입니다. 설계를 바꿔야 하면 팀장과 상의한 뒤 이 파일을 PR로 고칩니다. 코드 규칙은 [CONVENTIONS.md](../CONVENTIONS.md)에 있습니다.

## 3D 공간 연동
- 섬 중앙의 **게시판 오브젝트** 앞 센서에 들어가 `[F]`(모바일은 버튼)를 누르면 FullCalendar 모달이 열립니다.
- **화면 구석의 캘린더 바로가기 버튼**으로도 같은 모달을 엽니다. 일정을 자주 확인할 때마다 게시판까지 걸어가지 않아도 됩니다. 게시판은 3D 공간의 분위기를 살리는 입구로 남깁니다.
- AI 실패 때 여는 "일반 일정 추가 화면"([⑨](ai.md#ai))도 이 모달의 일정 추가 화면입니다.
- 캘린더는 3D 안에 그리지 않고 **3D 화면 위에 띄우는 2D UI**로 만듭니다.
- 내 [하루 기록](record.md#daily-record)도 이 모달의 날짜 칸에 이모지로 함께 보입니다 (나에게만).
- 같은 모달에 **여행 탭**이 있고, 달력에는 여행 기간이 여러 날에 걸친 띠로 보입니다 ([⑪ 여행 계획](trip.md#trip)).

<a id="schedule-permission"></a>
## 일정 권한
| 동작 | 누가 |
|---|---|
| 조회, 추가 | 섬원 모두 (섬장 포함) |
| 수정 | **작성자만** |
| 삭제 | **작성자 + 섬장** (섬장은 남의 일정을 고칠 수는 없고 지울 수만 있음) |

- 섬에서 나가거나 내보내진 사람의 일정은 **지우지 않고 남깁니다.** 작성자 이름은 "나간 섬원"으로 표시하고, 작성자가 더는 섬원이 아니므로 수정할 수 없으며 섬장만 지울 수 있습니다. 다시 초대받아 들어오면 원래대로 수정·삭제할 수 있습니다. 작성자가 탈퇴했으면 "탈퇴한 사용자"로 표시하고 섬장만 지울 수 있습니다.
- 권한은 서버가 판단합니다. 요청한 사람이 지금 그 섬의 멤버인지, 작성자 또는 섬장인지 확인하고 아니면 `403 SCHEDULE_FORBIDDEN`을 줍니다. 프론트는 권한이 없는 일정에 수정·삭제 버튼을 보여주지 않습니다.
- 데이터: `schedules` (`island_id`, `author_id`, 제목, `all_day`, 만든·고친 시각, 그리고 시간 일정은 `start_at`·`end_at`(`timestamptz`), 종일 일정은 `start_date`·`end_date`(`date`, 끝 날짜는 포함하지 않음)). 종일 여부에 따라 한쪽 쌍만 채우도록 `CHECK` 제약을 둡니다. 제목은 앞뒤 공백을 뺀 **1~50자**이고 줄바꿈(`\n`·`\r`과 U+0085·U+2028·U+2029)은 넣을 수 없습니다 (AI 일정 초안도 50자로 자름). 시간 규칙은 [공통 코드 규칙](../CONVENTIONS.md#code-rules)을 따릅니다.

## API
| 메서드 | 경로 | 하는 일 |
|---|---|---|
| GET | `/api/islands/{islandId}/schedules?from=&to=` | 기간 안의 섬 일정 (캘린더 한 화면 범위, 최대 62일). `from`·`to`는 날짜(`2026-12-01`)이고 `to`는 포함하지 않음. 섬 멤버만 |
| POST | `/api/islands/{islandId}/schedules` | 일정 추가 (섬원 모두. AI 초안 등록도 이 API) |
| PATCH | `/api/islands/{islandId}/schedules/{scheduleId}` | 일정 수정 (작성자만) |
| DELETE | `/api/islands/{islandId}/schedules/{scheduleId}` | 일정 삭제 (작성자 + 섬장) |

<a id="schedule-request"></a>
### 요청 (추가·수정)
수정도 **모든 값을 다시 보냅니다.** 시간 일정 ↔ 종일 일정을 바꿀 때 한쪽 쌍을 비워야 해서, 일부만 보내는 방식을 쓰지 않습니다. AI 일정 초안([⑨](ai.md#ai)) 응답도 같은 모양이라 확인 화면에서 그대로 보낼 수 있습니다.

```json
{ "title": "회의", "allDay": false, "startAt": "2026-12-03T01:00:00Z", "endAt": "2026-12-03T02:00:00Z" }
{ "title": "생일", "allDay": true, "startDate": "2026-12-05", "endDate": "2026-12-06" }
```

| 값 | 규칙 |
|---|---|
| `title` | 필수. 앞뒤 공백을 뺀 1~50자 (이모지도 한 글자). 저장할 때 앞뒤 공백을 뺍니다 |
| `allDay` | 필수 |
| `startAt`, `endAt` | 시간 일정만. 시간대가 있는 시각(`Z` 또는 `+09:00`). `endAt`은 포함하지 않음 |
| `startDate`, `endDate` | 종일 일정만. 날짜. `endDate`는 포함하지 않으므로 12월 5일 하루는 `2026-12-05`~`2026-12-06` |

- 종일 여부와 맞지 않는 쌍을 보내거나, 끝이 시작보다 늦지 않으면 `400 INVALID_INPUT`입니다.
- 제목이 비었거나 길거나 줄바꿈이 있으면 `400 INVALID_INPUT`이고 `fieldErrors[0].field`가 `title`입니다.

<a id="schedule-response"></a>
### 응답
추가·수정은 일정 하나(추가는 `201`), 목록은 `{ "items": [...] }`, 삭제는 `204`(본문 없음)입니다. 목록은 시작 순서이고, 종일 일정은 그 날 0시(한국 시간)에 시작하는 것으로 보고 정렬합니다.

```json
{
  "id": 42, "title": "생일", "allDay": true,
  "startAt": null, "endAt": null, "startDate": "2026-12-05", "endDate": "2026-12-06",
  "authorId": 7, "authorName": "하루", "editable": true, "deletable": true
}
```

| 값 | 뜻 |
|---|---|
| `startAt`·`endAt` / `startDate`·`endDate` | 종일 여부에 따라 한쪽 쌍만 채우고 다른 쪽은 `null` |
| `authorName` | 작성자 닉네임. 섬을 나갔으면 "나간 섬원", 탈퇴했으면 "탈퇴한 사용자" ([일정 권한](#schedule-permission)) |
| `editable` | 요청한 사람이 고칠 수 있는지 (작성자만). `false`면 수정 버튼을 숨깁니다 |
| `deletable` | 요청한 사람이 지울 수 있는지 (작성자 + 섬장). `false`면 삭제 버튼을 숨깁니다 |

- 다른 섬의 일정 번호로 수정·삭제하면 `404 NOT_FOUND`, 그 섬의 멤버가 아니면 `403 NOT_ISLAND_MEMBER`입니다.
- 조회 기간은 `to`가 `from`보다 늦고 62일 이하여야 하며, 아니면 `400 INVALID_INPUT`입니다.

## 실시간 갱신
1. 누군가 일정을 추가/수정/삭제 → REST `POST / PATCH / DELETE /api/islands/{islandId}/schedules`
2. 서버가 DB에 저장한 뒤 `/topic/island/{islandId}/calendar`로 변경 알림 발행
   ```json
   { "type": "UPDATED", "scheduleId": 42 }
   ```
3. 구독 중인 다른 사람의 프론트는 `queryClient.invalidateQueries({ queryKey: ['schedules', islandId] })`로 다시 불러옵니다.
   - 여행도 같은 방식입니다: `/topic/island/{islandId}/trips` → `['trips', islandId]` ([trip.md](trip.md)). 캘린더 모달이 열려 있는 동안 두 주소를 구독합니다. 닫혀 있는 동안 온 알림은 받지 못하므로, 모달을 열 때 일정·여행을 한 번 다시 불러옵니다.
   - 내 수정 요청이 끝나기 전에 온 알림은 끝난 뒤로 미룹니다. 먼저 다시 불러오면 저장 전 서버 값이 화면에 먼저 그린 내 변경(순서 바꾸기)을 잠깐 덮기 때문입니다.
   - 끊겼다 다시 연결되면 그사이 알림을 놓쳤을 수 있으니 한 번 다시 불러옵니다.

알림에는 일정 내용 전체를 담지 않고 **바뀌었다는 사실만** 보냅니다. 실제 데이터는 REST로 다시 받기 때문에 권한 확인과 데이터 형식이 한 곳(REST)으로 모입니다.
