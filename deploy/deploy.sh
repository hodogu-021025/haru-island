#!/usr/bin/env bash
#
# 운영 서버(EC2)에서 도는 배포 스크립트. GitHub Actions(deploy.yml)가 SSM Run Command로 부른다.
#
#   bash deploy.sh <커밋 SHA>
#
#   0. .env에 꼭 있어야 하는 값이 모두 있는지 본다. 하나라도 없으면 서버를 바꾸지 않고 멈춘다
#   1. 지금 떠 있는 버전(.env의 APP_IMAGE_TAG)을 기억해 둔다
#   2. 그 커밋의 docker-compose.prod.yml을 받고, APP_IMAGE_TAG를 새 SHA로 바꿔 app만 다시 올린다 (redis는 그대로)
#   3. 5초마다, 최대 90초 동안 /actuator/health가 UP인지 본다
#   4. UP이면 끝. 아니면 앱 로그를 파일로 남기고 1의 버전으로 되돌린 뒤 실패(exit 1)로 끝난다
#
# 이 스크립트의 출력은 GitHub Actions 화면에 그대로 나오고, 공개 저장소라 누구나 볼 수 있다.
# 그래서 앱 로그와 docker 출력은 화면이 아니라 서버의 logs/ 폴더에만 남긴다 (DB 주소나 계정 이름이 섞여 나올 수 있다).
# DB는 되돌아가지 않는다. 새 버전이 적용한 마이그레이션은 남고 앞 버전이 그 위에서 돈다 (CONVENTIONS.md 마이그레이션 규칙).

set -euo pipefail

NEW_TAG="${1:-}"
APP_DIR="${APP_DIR:-/opt/haru-island}"
REPO_RAW="https://raw.githubusercontent.com/hodogu-021025/haru-island"
IMAGE="ghcr.io/hodogu-021025/haru-island"
HEALTH_TRIES=18
HEALTH_INTERVAL=5

say() { echo "[deploy] $*"; }
die() {
  say "실패: $*"
  exit 1
}

# .env에서 값 하나를 읽는다. 셸로 실행(source)하지 않는다: .env는 셸 문법이 아니어도 되는 파일이다.
env_value() {
  local value
  value="$(sed -n "s/^$1=//p" .env | tail -n 1)"
  value="${value%$'\r'}"
  value="${value#[\"\']}"
  value="${value%[\"\']}"
  printf '%s' "$value"
}

set_image_tag() {
  if grep -q '^APP_IMAGE_TAG=' .env; then
    sed -i "s/^APP_IMAGE_TAG=.*/APP_IMAGE_TAG=$1/" .env
  else
    printf '\nAPP_IMAGE_TAG=%s\n' "$1" >>.env
  fi
}

# 원본 비밀 헤더가 없으면 403이라 헤더를 붙여 부른다. 값이 프로세스 목록에 보이지 않게 명령줄이 아니라 입력으로 넘긴다.
is_up() {
  printf 'X-Origin-Secret: %s\n' "$ORIGIN_SECRET" |
    curl -fsS -m 4 -H @- "http://127.0.0.1:${APP_PORT}/actuator/health" 2>/dev/null |
    grep -q '"status":"UP"'
}

wait_until_up() {
  local i
  for ((i = 1; i <= HEALTH_TRIES; i++)); do
    if is_up; then return 0; fi
    sleep "$HEALTH_INTERVAL"
  done
  return 1
}

# 새 이미지를 받아 app만 다시 올린다. redis는 설정이 바뀌지 않는 한 그대로 둔다 (재시작하면 그동안 토큰 재발급이 실패한다).
start_new_version() {
  # DEPLOY_SKIP_PULL은 로컬에서 이 스크립트를 시험할 때만 쓴다 (저장소에 올리지 않은 이미지로 돌려 볼 때).
  if [[ "${DEPLOY_SKIP_PULL:-}" != "1" ]]; then
    docker compose pull app >>"$LOG_FILE" 2>&1 || return 1
  fi
  docker compose up -d app >>"$LOG_FILE" 2>&1
}

[[ "$NEW_TAG" =~ ^[0-9a-f]{40}$ ]] || die "커밋 SHA(40자)를 넘겨 주세요: bash deploy.sh <SHA>"
cd "$APP_DIR" || die "$APP_DIR 폴더가 없습니다 (deploy/README.md의 서버 준비)"
[[ -f .env ]] || die "$APP_DIR/.env가 없습니다 (deploy/.env.example을 보고 만듭니다)"

# 꼭 있어야 하는 값 (deploy/.env.example의 "꼭 있어야 하는 값"). 하나라도 빠지거나 비어 있으면 서버를 바꾸기 전에 멈춘다.
# 앞 버전도 같은 .env를 읽어서, 빠진 채로 바꾸면 되돌려도 뜨지 않는다. 지금 떠 있는 컨테이너는 만들 때 읽은 값을 들고 있어서
# .env가 망가져도 계속 돌다가 배포로 새로 만들 때 처음 드러난다 (2026-12-17 배포: DB_PASSWORD 줄 맨 앞 글자가 지워져 17분 내려감).
# 이 출력은 공개되므로 값은 찍지 않고 이름만 찍는다.
REQUIRED_KEYS=(DB_URL DB_USERNAME DB_PASSWORD JWT_SECRET APP_ALLOWED_ORIGINS APP_FRONT_BASE_URL ORIGIN_SECRET)
missing=()
for key in "${REQUIRED_KEYS[@]}"; do
  [[ -n "$(env_value "$key")" ]] || missing+=("$key")
done
((${#missing[@]} == 0)) ||
  die ".env에 꼭 있어야 하는 값이 없거나 비어 있습니다: ${missing[*]} (서버는 바꾸지 않았습니다. 지금 버전이 그대로 떠 있습니다)"
# GEMINI_API_KEY는 없어도 되지만, "GEMINI_API_KEY=" 처럼 이름만 있고 값이 비면 서버가 뜨지 않는다 (deploy/.env.example).
if grep -q '^GEMINI_API_KEY=' .env && [[ -z "$(env_value GEMINI_API_KEY)" ]]; then
  die ".env의 GEMINI_API_KEY가 비어 있습니다. 값을 넣거나 줄을 #으로 막아 주세요 (서버는 바꾸지 않았습니다)"
fi

ORIGIN_SECRET="$(env_value ORIGIN_SECRET)"
APP_PORT="$(env_value APP_PORT)"
APP_PORT="${APP_PORT:-80}"
PREV_TAG="$(env_value APP_IMAGE_TAG)"

mkdir -p logs
LOG_FILE="logs/deploy-$(date +%Y%m%d-%H%M%S)-${NEW_TAG:0:7}.log"
PREV_SHORT="${PREV_TAG:0:7}"
say "새 버전 ${NEW_TAG:0:7}, 지금 버전 ${PREV_SHORT:-없음}"

# compose 파일도 그 커밋의 것으로 바꾼다. 실패하면 앞의 파일로 되돌릴 수 있게 남겨 둔다.
# DEPLOY_LOCAL_COMPOSE는 로컬 시험용이다 (아직 push하지 않은 파일로 돌려 볼 때).
if [[ -n "${DEPLOY_LOCAL_COMPOSE:-}" ]]; then
  cp "$DEPLOY_LOCAL_COMPOSE" docker-compose.yml.new
else
  curl -fsSL "$REPO_RAW/$NEW_TAG/deploy/docker-compose.prod.yml" -o docker-compose.yml.new ||
    die "compose 파일을 받지 못했습니다"
fi
HAD_COMPOSE=0
if [[ -f docker-compose.yml ]]; then
  cp docker-compose.yml docker-compose.yml.prev
  HAD_COMPOSE=1
fi
mv docker-compose.yml.new docker-compose.yml

set_image_tag "$NEW_TAG"
if ! start_new_version; then
  # 이미지를 받지 못했거나(GHCR 패키지가 비공개, 태그 없음) compose가 컨테이너를 만들지 못했다. 앞 버전 컨테이너는 그대로 떠 있다.
  say "새 버전을 올리지 못했습니다 (이미지를 받지 못했거나 컨테이너를 만들지 못함)"
elif wait_until_up; then
  say "성공: ${NEW_TAG:0:7} 버전이 떴습니다"
  # 지금 버전과 바로 앞 버전(되돌리기용)만 남기고 옛 이미지를 지운다. 작은 디스크가 차지 않게 한다.
  docker images "$IMAGE" --format '{{.Tag}}' | grep -vxF -e "$NEW_TAG" -e "${PREV_TAG:-none}" |
    while read -r old; do docker rmi "$IMAGE:$old" >>"$LOG_FILE" 2>&1 || true; done || true
  exit 0
else
  say "새 버전이 ${HEALTH_TRIES}번 확인하는 동안($((HEALTH_TRIES * HEALTH_INTERVAL))초) 뜨지 않았습니다"
  {
    echo "===== 뜨지 않은 버전 $NEW_TAG 의 앱 로그 ====="
    docker compose logs --no-color --tail=200 app
  } >>"$LOG_FILE" 2>&1 || true
fi
say "자세한 내용은 서버의 $APP_DIR/$LOG_FILE 에 남겼습니다 (SSM으로 들어가서 봅니다)"

if [[ -z "$PREV_TAG" || "$PREV_TAG" == "$NEW_TAG" ]]; then
  die "되돌릴 앞 버전이 없습니다 (첫 배포이거나 같은 버전)"
fi

say "앞 버전 ${PREV_SHORT}로 되돌립니다"
if [[ "$HAD_COMPOSE" == "1" ]]; then cp docker-compose.yml.prev docker-compose.yml; fi
set_image_tag "$PREV_TAG"
# 앞 버전 이미지는 방금까지 떠 있던 것이라 서버에 있다. 다시 받지 않는다 (저장소에 닿지 않아도 되돌릴 수 있게).
if docker compose up -d app >>"$LOG_FILE" 2>&1 && wait_until_up; then
  die "새 버전은 뜨지 않았고, 앞 버전 ${PREV_SHORT}로 되돌렸습니다 (서비스는 살아 있습니다)"
fi
die "앞 버전으로 되돌렸지만 그것도 뜨지 않습니다. 서비스가 내려가 있으니 서버에서 직접 확인해야 합니다"
