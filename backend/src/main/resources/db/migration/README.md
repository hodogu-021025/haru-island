# DB 마이그레이션

- 파일 이름: `V{yyyyMMdd_HHmmss}__{할 일}.sql` (예: `V20261203_153012__create_wallets.sql`)
- 이미 `dev`에 머지된 파일은 고치지 않습니다. 바꿀 것이 있으면 새 파일을 만듭니다.
- 바로 전 버전 코드가 그대로 돌아갈 수 있게 씁니다. 추가는 괜찮고, 삭제와 이름 변경은 두 번에 나눕니다.
- CI가 `scripts/check-migration-versions.sh`로 파일 이름과 버전 순서를 확인합니다.
