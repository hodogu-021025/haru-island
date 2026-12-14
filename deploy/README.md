# 배포

`main`에 머지되면 GitHub Actions(`.github/workflows/deploy.yml`)가 배포합니다. 이 문서는 배포 구조, 처음 한 번 준비할 것, 평소 운영 절차를 모았습니다.

## 구조

브라우저는 CloudFront 주소 하나만 봅니다. 프론트와 API가 같은 주소라 로그인 쿠키와 CORS 문제가 없고, 도메인을 사지 않아도 HTTPS입니다.

```
https://<배포 ID>.cloudfront.net/                          → S3 (React 빌드 파일)
https://<배포 ID>.cloudfront.net/api/*                     → EC2 (Spring Boot)
wss://<배포 ID>.cloudfront.net/ws                          → EC2 (WebSocket)
https://<배포 ID>.cloudfront.net/oauth2/*, /login/oauth2/* → EC2 (구글 로그인 시작·콜백)

CloudFront ──(HTTP 80, X-Origin-Secret 헤더)──▶ EC2 1대: Docker Compose
                                                 ├─ app   Spring Boot (호스트 80 → 컨테이너 8080)
                                                 └─ redis Redis (포트를 밖에 열지 않음)
                                                        │
                                                        └─▶ RDS PostgreSQL (EC2에서만 접속)
```

| 파일 | 하는 일 |
|---|---|
| `backend/Dockerfile` | 백엔드 이미지. 비밀값은 넣지 않습니다 |
| `deploy/docker-compose.prod.yml` | 서버에서 app과 redis를 띄우는 설정 |
| `deploy/deploy.sh` | 서버에서 도는 배포 스크립트. 새 버전이 뜨지 않으면 앞 버전으로 되돌립니다 |
| `deploy/.env.example` | 서버의 `.env`에 넣을 이름 목록 |
| `deploy/spa-rewrite.js` | CloudFront Function. 새로고침해도 404가 나지 않게 합니다 |
| `.github/workflows/deploy.yml` | 이미지 → 백엔드 → 프론트 순서로 배포 |

## 배포가 도는 순서

1. **이미지**: `backend/`를 이미지로 만들어 `ghcr.io/hodogu-021025/haru-island:<커밋 SHA>`로 올립니다.
2. **백엔드**: SSM Run Command로 서버에 명령을 보냅니다. 서버는 그 커밋의 `deploy.sh`를 받아 실행합니다.
   - `.env`의 `APP_IMAGE_TAG`를 새 SHA로 바꾸고 app만 다시 올립니다 (redis는 그대로).
   - 5초마다, 최대 90초 동안 `/actuator/health`가 `UP`인지 봅니다 (DB·Redis 연결까지 확인됨).
   - 뜨지 않으면 앱 로그를 서버의 `/opt/haru-island/logs/`에 남기고 **앞 버전으로 되돌린 뒤 워크플로를 실패**로 끝냅니다.
3. **프론트**: 백엔드가 성공했을 때만 빌드해서 S3에 올리고 CloudFront 캐시를 무효화합니다.

알아 둘 것:

- **배포 중 잠깐 끊깁니다.** app을 바꾸는 수십 초 동안 API가 실패하고, WebSocket은 끊겼다가 자동으로 다시 연결됩니다.
- **DB는 되돌아가지 않습니다.** 새 버전이 적용한 마이그레이션은 남고 앞 버전이 그 위에서 돕니다. 그래서 마이그레이션은 앞 버전 코드가 그대로 돌 수 있게 씁니다.
- **Actions 로그는 누구나 볼 수 있습니다** (공개 저장소). 그래서 앱 로그는 Actions에 찍지 않고 서버에만 남깁니다.
- **옛 프론트 파일은 S3에서 지우지 않습니다.** 배포 전에 화면을 열어 둔 사람이 옛 조각 파일을 받을 수 있어야 합니다.

## 처음 한 번 준비할 것

리전은 **시드니(`ap-southeast-2`)** 입니다. `<…>`는 실제 값으로 바꿉니다.

- AWS 계정이 무료 플랜(Free plan)이라 처음 정해진 리전 하나만 쓸 수 있고, 이 계정은 시드니입니다. 서울을 쓰려면 유료 플랜으로 올려야 합니다.
- 그래서 API와 WebSocket은 한국에서 호주를 다녀옵니다. 요청 한 번에 0.15초쯤 더 걸립니다. 화면 파일은 CloudFront가 가까운 곳에서 주므로 느려지지 않습니다.
- 유료 플랜으로 올려 서울로 옮기려면 `.github/workflows/deploy.yml`의 `AWS_REGION`과 아래 정책의 리전을 바꾸고, 자원을 서울에 새로 만듭니다.

### 1. RDS와 S3

- **RDS** PostgreSQL 17, DB 이름 `haru_island`. **퍼블릭 액세스를 끄고**, 보안 그룹은 EC2 보안 그룹에서 오는 5432만 받습니다. 스키마는 앱이 뜰 때 Flyway가 만듭니다.
- **S3** 버킷. 퍼블릭 액세스를 모두 막고, CloudFront만 읽게 합니다 (원본 액세스 제어 OAC).

### 2. EC2

- x86 인스턴스(t3 계열)로 만듭니다. 이미지가 x86용입니다. 메모리 1GB면 빠듯하니, 모자라면 코드 변경 없이 2GB급으로 올립니다.
- **탄력적 IP**를 붙입니다. CloudFront 원본에는 IP를 넣을 수 없어서, 탄력적 IP에 붙는 퍼블릭 DNS 이름(`ec2-….ap-southeast-2.compute.amazonaws.com`)을 씁니다.
- **인스턴스 역할**에 `AmazonSSMManagedInstanceCore`를 붙입니다. 접속과 배포를 SSM으로 합니다.
- **보안 그룹**: 인바운드는 80번을 CloudFront 관리형 접두사 목록(`com.amazonaws.global.cloudfront.origin-facing`)에서만 받습니다. 22번(SSH)은 열지 않습니다.

Session Manager로 들어가서 준비합니다 (Amazon Linux 2023 기준).

```bash
# 스왑 2GB: 메모리가 모자랄 때 느려지더라도 죽지는 않게 합니다
sudo dd if=/dev/zero of=/swapfile bs=1M count=2048
sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab

# Docker와 compose
sudo dnf install -y docker
sudo systemctl enable --now docker
sudo mkdir -p /usr/local/lib/docker/cli-plugins
sudo curl -fsSL https://github.com/docker/compose/releases/latest/download/docker-compose-linux-x86_64 \
  -o /usr/local/lib/docker/cli-plugins/docker-compose
sudo chmod +x /usr/local/lib/docker/cli-plugins/docker-compose

# 배포 폴더와 .env (deploy/.env.example을 보고 값을 채웁니다)
sudo mkdir -p /opt/haru-island
sudo vi /opt/haru-island/.env
sudo chmod 600 /opt/haru-island/.env
```

### 3. CloudFront

| 경로 | 원본 | 캐시 | 원본으로 전달 |
|---|---|---|---|
| `/api/*` | EC2 (HTTP 80) | **끔** (`CachingDisabled`) | Host를 뺀 모든 헤더·쿠키·쿼리스트링 + `CloudFront-Viewer-Address`. 메서드는 전부 허용 |
| `/ws*` | EC2 | **끔** | `/api/*`와 같음 |
| `/oauth2/*`, `/login/oauth2/*` | EC2 | **끔** | `/api/*`와 같음 |
| 기본 (`*`) | S3 | 사용 (`CachingOptimized`) | - |

- **EC2로 가는 경로의 캐시는 반드시 끕니다.** 켜 두면 한 사람의 응답(내 정보, 일정)이 다른 사람에게 보입니다.
- **원본 요청 정책**은 관리형 `AllViewerExceptHostHeader`와 같은 내용으로 새로 만들고 `CloudFront-Viewer-Address`를 더합니다. 서버가 이 헤더로 사용자 IP를 알아냅니다 (호출 제한).
- **EC2 원본에 사용자 지정 헤더** `X-Origin-Secret: <ORIGIN_SECRET과 같은 값>`을 붙입니다. 서버는 이 헤더가 없거나 다르면 403을 줍니다.
- **EC2 원본의 응답 대기 시간을 60초**로 올립니다 (기본 30초). 토스 승인은 서버가 30초까지 기다려서, 기본값이면 서버는 성공했는데 CloudFront가 먼저 504를 낼 수 있습니다.
- **기본 경로에만** CloudFront Function(`deploy/spa-rewrite.js`)을 viewer request로 붙입니다. "사용자 지정 오류 응답"은 쓰지 않습니다 (API의 401·403·404까지 `index.html`로 바뀜).
- **응답 헤더 정책**으로 HSTS와 `Referrer-Policy: strict-origin-when-cross-origin`을 붙입니다 (관리형 `SecurityHeadersPolicy`).
- 기본 루트 객체는 `index.html`입니다.

CloudFront 주소가 정해지면 서버 `.env`의 `APP_ALLOWED_ORIGINS`·`APP_FRONT_BASE_URL`에 넣고, 아래 주소들을 등록합니다.

- **구글 콘솔** 승인된 리디렉션 URI: `https://<배포 ID>.cloudfront.net/login/oauth2/code/google`
  - OAuth 동의 화면이 **테스트** 상태이면 테스트 사용자로 등록한 구글 계정만 로그인할 수 있습니다. 팀원과 시연에 쓸 계정을 미리 등록합니다.
- **카카오 개발자 콘솔** 사이트 도메인: `https://<배포 ID>.cloudfront.net`

### 4. GitHub Actions가 쓸 AWS 사용자 (액세스 키)

배포 전용 IAM 사용자를 만들고, 그 액세스 키를 GitHub에 넣습니다.

- 원래는 키 없이 OIDC 역할로 받으려 했지만, **무료 플랜 계정은 OIDC 공급자를 만들 수 없습니다** (유료 기능). 유료 플랜으로 올리면 OIDC로 바꾸는 것이 좋습니다.
- 사용자 이름은 `haru-island-deploy`, **콘솔 접근은 주지 않습니다.**
- 권한은 아래 인라인 정책 하나뿐입니다. 그 서버에 명령 보내기, 그 버킷에 올리기, 그 배포의 캐시 무효화만 할 수 있습니다.

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": "ssm:SendCommand",
      "Resource": [
        "arn:aws:ec2:ap-southeast-2:<계정 ID>:instance/<인스턴스 ID>",
        "arn:aws:ssm:ap-southeast-2::document/AWS-RunShellScript"
      ]
    },
    { "Effect": "Allow", "Action": "ssm:GetCommandInvocation", "Resource": "*" },
    {
      "Effect": "Allow",
      "Action": ["s3:ListBucket", "s3:PutObject"],
      "Resource": ["arn:aws:s3:::<버킷 이름>", "arn:aws:s3:::<버킷 이름>/*"]
    },
    {
      "Effect": "Allow",
      "Action": "cloudfront:CreateInvalidation",
      "Resource": "arn:aws:cloudfront::<계정 ID>:distribution/<배포 ID>"
    }
  ]
}
```

- 사용자를 만든 뒤 **보안 자격 증명 → 액세스 키 만들기**에서 사용 사례 "AWS 외부에서 실행되는 애플리케이션"을 고릅니다. 비밀 키는 이때 한 번만 보이므로 바로 GitHub(아래 5)에 넣습니다. 채팅·문서·파일에 남기지 않습니다.
- 키가 새면 IAM에서 그 키를 **비활성화하고 삭제**한 뒤 새로 만듭니다. 서비스를 내릴 때도 사용자를 지웁니다.

### 5. GitHub 저장소 설정

**환경을 만듭니다.** Settings → Environments → New environment → 이름 `production`.

- **Deployment branches and tags**를 **Selected branches and tags**로 바꾸고 `main`만 추가합니다. 이 환경의 Secret은 main에서 돈 배포에만 내려갑니다. 다른 브랜치에서 워크플로를 고쳐 돌려도 키를 꺼낼 수 없습니다.
- 승인자(Required reviewers)는 두지 않습니다. main 머지 자체가 승인을 거칩니다.

그 환경의 **Environment secrets**에 넣습니다. 비밀번호가 아닌 값도 공개 로그에 찍히지 않게 Secret에 둡니다.

| 이름 | 값 |
|---|---|
| `AWS_ACCESS_KEY_ID` | 4에서 만든 액세스 키 ID |
| `AWS_SECRET_ACCESS_KEY` | 4에서 만든 비밀 액세스 키 |
| `EC2_INSTANCE_ID` | 서버 인스턴스 ID |
| `S3_BUCKET` | 프론트 버킷 이름 |
| `CLOUDFRONT_DISTRIBUTION_ID` | CloudFront 배포 ID |

저장소의 Settings → Secrets and variables → Actions → **Variables**에는 하나를 넣습니다.

| 이름 | 값 |
|---|---|
| `VITE_KAKAO_MAP_JS_KEY` | 카카오맵 JavaScript 키 (브라우저에 내려가는 공개용 키) |

앱이 쓰는 비밀값(DB 비밀번호, JWT 키 등)은 GitHub에 넣지 않습니다. 서버의 `.env`에만 있습니다.

### 6. 이미지 패키지를 공개로 바꾸기

GHCR 패키지는 처음에 **비공개로** 만들어져서 서버가 이미지를 받지 못합니다. 첫 배포 전에 한 번 바꿉니다.

1. Actions → deploy → Run workflow → `image-only`로 돌려 이미지를 올립니다.
2. 저장소의 Packages → `haru-island` → Package settings → Change visibility → **Public**.

이미지에는 비밀값이 없어서 공개해도 됩니다.

## 평소 운영

서버에는 AWS 콘솔의 Systems Manager → Session Manager로 들어갑니다. 아래 명령은 `/opt/haru-island`에서 `sudo`로 실행합니다.

| 하려는 일 | 방법 |
|---|---|
| 배포 | `dev → main` PR을 머지합니다 (아래 참고) |
| 배포가 실패한 이유 보기 | `ls -t logs/ \| head -1`로 가장 최근 파일을 찾아 봅니다 |
| 지금 앱 로그 보기 | `docker compose logs --tail=200 -f app` |
| 손으로 앞 버전으로 되돌리기 | `bash deploy.sh <되돌릴 커밋 SHA 40자>` (그 이미지가 GHCR에 있어야 함) |
| `.env` 값 바꾸기 | 고친 뒤 `docker compose up -d app`. 뜨는지 `docker compose logs -f app`으로 확인 |
| 지금 떠 있는 버전 | `grep APP_IMAGE_TAG .env` |

**`dev → main` PR의 승인**: `main`에도 `dev`와 같은 규칙이 걸려 있습니다 (코드 오너 승인, CI 통과, push하면 승인 무효). 이 PR에는 모든 묶음의 파일이 들어 있어서 **묶음마다 코드 오너 한 명씩**, 마이그레이션이나 `specs/errors.md`가 있으면 팀장 한 명의 승인이 필요합니다. 두 팀장이 승인하면 한 번에 채워집니다. 미리 부탁해 두지 않으면 배포가 여기서 멈춥니다.

**첫 관리자 지정**: 관리자 계정은 가입으로 만들지 않습니다 (specs/admin.md). 일반 회원으로 가입한 뒤 DB에서 권한을 바꿉니다. RDS는 서버에서만 접속할 수 있습니다.

```bash
sudo docker run --rm -it postgres:17-alpine \
  psql "host=<RDS 엔드포인트> dbname=haru_island user=<DB_USERNAME>" \
  -c "UPDATE users SET role = 'ADMIN' WHERE email = '<가입한 이메일>';"
```

바뀐 권한은 다시 로그인하면(또는 토큰이 재발급되면) 적용됩니다.

## 첫 배포 뒤 확인할 것

배포 환경에서만 드러나는 문제들입니다. 배포 주소에서 직접 해 봅니다.

| 확인 | 안 되면 볼 곳 |
|---|---|
| 가입·로그인하고 새로고침해도 로그인이 유지된다 | Refresh 쿠키, `/api/*`의 쿠키 전달 |
| 로그인 뒤 `GET /api/me`가 401 없이 온다 | CloudFront가 `Authorization` 헤더를 원본까지 전달하는지 |
| 두 브라우저에서 같은 섬에 들어가 서로 움직이는 것이 보인다 | `/ws*`의 `Origin`·`Sec-WebSocket-*` 전달, `APP_ALLOWED_ORIGINS` |
| 구글 로그인 뒤 프론트로 돌아온다 | 구글 콘솔의 리디렉션 URI, `APP_FRONT_BASE_URL`, `/oauth2/*`·`/login/oauth2/*` 경로 |
| `/island`에서 새로고침해도 화면이 뜨고, 없는 API 주소는 JSON 404가 온다 | Function이 기본 경로에만 붙었는지 |
| API 응답 헤더가 `X-Cache: Miss from cloudfront`다 | EC2로 가는 경로의 캐시 끄기 |
| EC2 주소로 직접 부르면 연결되지 않거나 403이고, `/actuator/health`는 배포 주소에서 열리지 않는다 | 보안 그룹, 원본 비밀 헤더 |
| 여행 탭의 카카오맵, AI 섬지기가 동작한다 | 카카오 사이트 도메인, `VITE_KAKAO_MAP_JS_KEY`, `GEMINI_API_KEY` |

그다음 **되돌리기가 실제로 되는지** 한 번 확인합니다. 일부러 뜨지 않는 버전을 올려서 워크플로가 실패로 끝나고 서비스는 앞 버전으로 살아 있는지 봅니다. 마이그레이션이 하나 추가된 버전으로도 해 봅니다 (DB는 되돌아가지 않으므로, 앞 버전이 새 스키마 위에서 도는지 확인).
