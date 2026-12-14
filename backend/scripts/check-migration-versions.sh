#!/usr/bin/env bash
# PR에서 추가한 Flyway 마이그레이션 파일을 확인합니다.
#   1. 이미 머지된 파일을 고치거나 지우지 않았는지
#   2. 새 파일 이름이 V{yyyyMMdd_HHmmss}__{할_일}.sql 형식인지
#   3. 새 파일의 버전이 대상 브랜치의 가장 큰 버전보다 큰지
#
# 사용법 (저장소 맨 위 폴더에서): bash backend/scripts/check-migration-versions.sh origin/dev
set -euo pipefail

BASE_REF="${1:-origin/dev}"
DIR="backend/src/main/resources/db/migration"
NAME_PATTERN='^V[0-9]{8}_[0-9]{6}__[a-z0-9_]+\.sql$'

cd "$(git rev-parse --show-toplevel)"

# 버전은 문자열이 아니라 '_'를 지운 정수로 비교한다. (V20261203_153012__x.sql -> 20261203153012)
version_of() {
  basename "$1" | sed -E 's/^V([0-9]{8})_([0-9]{6})__.*$/\1\2/'
}

fail=0

# 1. 이미 머지된 파일은 고치지 않는다. 고치면 체크섬이 달라져 이미 적용한 DB에서 앱이 뜨지 않는다.
changed=$(git diff --name-only --diff-filter=MDR "$BASE_REF"...HEAD -- "$DIR" | grep -E '\.sql$' || true)
if [ -n "$changed" ]; then
  echo "이미 머지된 마이그레이션 파일을 고치거나 지웠습니다. 바꿀 것이 있으면 새 파일을 만드세요:"
  echo "$changed" | sed 's/^/  /'
  fail=1
fi

# 대상 브랜치에 있는 가장 큰 버전
base_max=0
while IFS= read -r file; do
  [ -z "$file" ] && continue
  name=$(basename "$file")
  if [[ "$name" =~ $NAME_PATTERN ]]; then
    version=$(version_of "$file")
    if [ "$version" -gt "$base_max" ]; then
      base_max=$version
    fi
  fi
done < <(git ls-tree -r --name-only "$BASE_REF" -- "$DIR" 2>/dev/null | grep -E '\.sql$' || true)

# 2, 3. 새로 추가한 파일
added=$(git diff --name-only --diff-filter=A "$BASE_REF"...HEAD -- "$DIR" | grep -E '\.sql$' || true)
while IFS= read -r file; do
  [ -z "$file" ] && continue
  name=$(basename "$file")
  if ! [[ "$name" =~ $NAME_PATTERN ]]; then
    echo "파일 이름 형식이 다릅니다: $name"
    echo "  형식: V{yyyyMMdd_HHmmss}__{할_일}.sql (예: V20261203_153012__create_wallets.sql)"
    fail=1
    continue
  fi
  version=$(version_of "$file")
  if [ "$version" -le "$base_max" ]; then
    echo "버전이 대상 브랜치의 가장 큰 버전($base_max)보다 크지 않습니다: $name"
    echo "  파일 이름의 시각을 지금 시각으로 바꿔 다시 올려 주세요."
    fail=1
  fi
done <<< "$added"

if [ "$fail" -ne 0 ]; then
  exit 1
fi
echo "마이그레이션 확인 통과 (새 파일 $(echo "$added" | grep -c . || true)개, 대상 브랜치 최대 버전 $base_max)"
