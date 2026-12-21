# 배포

`main`에 머지되면 GitHub Actions(`.github/workflows/deploy.yml`)가 배포합니다. 이 문서는 배포 구조, 처음 한 번 준비할 것, 평소 운영 절차를 모았습니다.

## 구조

브라우저는 CloudFront 주소(배포 도메인, `d….cloudfront.net`) 하나만 봅니다. 프론트와 API가 같은 주소라 로그인 쿠키와 CORS 문제가 없고, 도메인을 사지 않아도 HTTPS입니다.

```
https://<배포 도메인>/                          → S3 (React 빌드 파일)
https://<배포 도메인>/api/*                     → EC2 (Spring Boot)
wss://<배포 도메인>/ws                          → EC2 (WebSocket)
https://<배포 도메인>/oauth2/*, /login/oauth2/* → EC2 (구글 로그인 시작·콜백)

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

무료 플랜이라 처음 계획과 달라진 것 (2026-12-14 첫 배포 때 확인):

| 처음 계획 | 무료 플랜에서 | 그래서 |
|---|---|---|
| 서울 리전 | 계정에 정해진 리전(시드니)만 됨 | 시드니에 만듦 |
| GitHub OIDC 역할 | IAM OIDC 공급자를 만들 수 없음 | 배포 전용 IAM 사용자의 액세스 키 (아래 4) |
| - | 콘솔이 "프로젝트·팀" 방식이라 계정 번호가 둘 보임 | 정책·ARN에는 **자원이 있는 계정**(EC2 상세의 "소유자")의 번호를 씀. 다른 하나는 관리 계정 |

**만드는 순서**: 보안 그룹(1) → EC2와 서버 준비(2) → RDS·S3(1) → CloudFront(3) → IAM·GitHub(4·5) → 서버에서 리허설 → 첫 배포. RDS 비밀번호를 서버에서 만들고, CloudFront를 만들려면 EC2 주소가 있어야 해서 이 순서가 편합니다.

자원 이름은 모두 `haru-island`로 시작하게 맞춥니다 (`haru-island-ec2` 보안 그룹, `haru-island-db` RDS 등). 콘솔 화면 이름은 2026년 12월 기준입니다.

### 1. 보안 그룹, RDS, S3

**보안 그룹 2개** (EC2 → 보안 그룹. 설명 칸에 한글을 넣으면 저장되지 않습니다)

| 이름 | 인바운드 | 아웃바운드 |
|---|---|---|
| `haru-island-ec2` | HTTP 80, 소스는 접두사 목록 `com.amazonaws.global.cloudfront.origin-facing` **하나만** | 기본값 (모든 트래픽. 이미지 받기·RDS·SSM에 필요) |
| `haru-island-rds` | PostgreSQL 5432, 소스는 보안 그룹 `haru-island-ec2` | 기본값 |

- CloudFront 접두사 목록은 규칙 55개로 계산되고 보안 그룹 한도는 60개입니다. `ipv6`가 들어간 목록을 함께 넣거나 22번(SSH)을 더하면 한도를 넘습니다.
- 어느 쪽에도 `0.0.0.0/0` 인바운드를 넣지 않습니다.

**RDS** (데이터베이스 생성 → **전체 구성으로 생성**. "빠른 구성"은 Aurora 서버리스라 쓰지 않고, "손쉬운 생성"은 보안 그룹과 초기 DB 이름을 고를 수 없습니다)

| 항목 | 값 |
|---|---|
| 엔진 | PostgreSQL (Aurora 아님) |
| 엔진 버전 | 17 또는 18. 기본값이 18로 잡혀 있습니다. 지금 배포 DB는 **18.3**이고, 백엔드 테스트 747개를 18에서 돌려 통과했습니다 (로컬·CI는 17) |
| 템플릿 | 프리 티어 (`db.t4g.micro`, 단일 AZ) |
| DB 인스턴스 식별자 / 마스터 사용자 | `haru-island-db` / `haru` |
| 자격 증명 관리 | **자체 관리**, 암호 자동 생성 끔. 마스터 암호에는 서버 준비(2)에서 `.env`에 만들어 둔 `DB_PASSWORD` 값을 붙여 넣습니다 (`sudo cat /opt/haru-island/.env`). Secrets Manager는 요금이 붙어 쓰지 않음 |
| 스토리지 | 20GiB, **스토리지 자동 조정 끔** |
| 연결 | EC2 컴퓨팅 리소스에 연결 안 함, 기본 VPC, **퍼블릭 액세스 아니요**, 보안 그룹은 `haru-island-rds` **하나만** (`default`는 지움) |
| 모니터링 | Database Insights 표준(7일 무료). 향상된 모니터링·로그 내보내기는 끔 |
| 추가 구성 | **초기 데이터베이스 이름 `haru_island`** (비우면 DB가 없어 서버가 뜨지 않음), 백업 1일, **삭제 방지 켬** |

스키마는 앱이 뜰 때 Flyway가 만듭니다. 만든 뒤 서버에서 접속되는지 확인합니다.

```bash
sudo docker run --rm --env-file /opt/haru-island/.env postgres:18-alpine sh -c \
  'PGPASSWORD="$DB_PASSWORD" psql "host=<RDS 엔드포인트> dbname=haru_island user=$DB_USERNAME sslmode=require" -c "select version();"'
```

**S3** (범용 버킷, 이름은 전 세계에서 하나뿐이어야 함. 예: `haru-island-web-1025`)

- 버킷 네임스페이스는 **글로벌**, 객체 소유권은 ACL 비활성화, **모든 퍼블릭 액세스 차단**, 암호화는 기본값(SSE-S3)입니다.
- CloudFront만 읽게 하는 버킷 정책은 CloudFront를 만들 때 자동으로 붙습니다 (아래 3).

### 2. EC2

| 항목 | 값 |
|---|---|
| 이름 / AMI | `haru-island` / Amazon Linux 2023, **64비트(x86)** (이미지가 x86용. Arm을 고르면 앱이 뜨지 않음) |
| 인스턴스 유형 | `t3.small`(2GB). 1GB(`t3.micro`)는 앱 700MB + Redis 192MB 제한만으로 빠듯합니다. 바꿀 때 코드 변경은 없습니다 |
| 키 페어 | **키 페어 없이 계속 진행**. 접속은 Session Manager로 합니다 |
| 기본 AWS 서비스 액세스 | 체크하지 않음 |
| 네트워크 | 기본 VPC, 퍼블릭 IP 자동 할당 켬, 방화벽은 **기존 보안 그룹 `haru-island-ec2`** (기본값 "보안 그룹 생성"은 22번을 전 세계에 엶) |
| 스토리지 | **20GiB** gp3 (기본 8GiB는 스왑·이미지 두 벌·로그로 빠듯) |
| IAM 인스턴스 프로파일 | "새 IAM 프로파일 생성" → 정책은 **`AmazonSSMManagedInstanceCore`만** (함께 들어 있는 `CloudWatchAgentServerPolicy`는 제거), 추가 정책 없음, 이름 `haru-island-ec2-role` |

- **탄력적 IP**를 할당해 인스턴스에 연결합니다. CloudFront 원본에는 IP를 넣을 수 없어서, 탄력적 IP에 붙는 퍼블릭 DNS 이름(`ec2-….ap-southeast-2.compute.amazonaws.com`)을 씁니다. 연결하지 않고 둔 탄력적 IP는 요금만 나갑니다.
- 접속과 배포는 SSM으로 합니다. Systems Manager → 세션 관리자 → 세션 시작에 인스턴스가 **Online**으로 보이면 역할이 제대로 붙은 것입니다.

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

# 배포 폴더와 .env. 비밀값은 서버에서 만들어 바로 넣습니다 (채팅·문서·내 PC에 남기지 않음)
sudo mkdir -p /opt/haru-island && cd /opt/haru-island
echo "DB_PASSWORD=$(openssl rand -hex 16)" | sudo tee .env >/dev/null
echo "DB_USERNAME=haru" | sudo tee -a .env >/dev/null
echo "JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')" | sudo tee -a .env >/dev/null
echo "ORIGIN_SECRET=$(openssl rand -base64 48 | tr -d '\n')" | sudo tee -a .env >/dev/null
sudo chmod 600 .env
sudo cut -d= -f1 .env   # 이름만 확인
```

나머지 값(`DB_URL`, `APP_ALLOWED_ORIGINS`, `APP_FRONT_BASE_URL`, 구글·토스·Gemini·LiveKit 키)은 RDS와 CloudFront를 만든 뒤 덧붙입니다 (`deploy/.env.example`). 손으로 고칠 때는 `sudo dnf install -y nano` 뒤 `sudo nano .env`를 씁니다.

### 3. CloudFront

먼저 배포에서 고를 정책과 함수를 만들어 둡니다.

- **원본 요청 정책** (정책 → 원본 요청) `haru-island-origin`: 헤더는 **"모든 뷰어 헤더 및 다음 CloudFront 헤더"** + `CloudFront-Viewer-Address`, 쿠키 **모두**, 쿼리 문자열 **모두**. 서버가 이 헤더로 사용자 IP를 알아냅니다 (호출 제한). 관리형 `AllViewer`는 이 헤더가 없어서 모든 사용자가 CloudFront IP 하나로 세어집니다.
  - 처음에는 "Host를 뺀 모든 헤더"로 하려 했지만 콘솔에서 "Host 제외"와 "CloudFront 헤더 추가"를 함께 고를 수 없습니다. Host가 원본까지 가도 괜찮습니다: 구글 콜백 주소는 Host가 아니라 `APP_FRONT_BASE_URL`로 만듭니다.
- **함수** (함수 → 함수 생성) `haru-island-spa-rewrite`: 런타임 `cloudfront-js-2.0`, 코드는 `deploy/spa-rewrite.js`. 저장한 뒤 **게시**해야 연결할 수 있습니다.

**배포 생성**: 단일 웹 사이트, 원본은 S3 버킷(**Browse S3**로 고름), "CloudFront에 대한 프라이빗 S3 버킷 액세스 허용" 켬(OAC와 버킷 정책이 자동으로 붙음), 권장 설정, **보안 보호(WAF) 비활성화** (켜면 월 14달러쯤), 결제는 **종량제(Pay-as-you-go)**. 정액 요금제는 원본 요청 정책을 직접 만들 수 없고 WAF가 필수라 쓰지 않습니다. 만든 뒤 화면의 "결제: 누락된 권한" 표시는 무시합니다.

**EC2 원본 추가** (원본 → 원본 생성)

- 원본 도메인에 EC2 퍼블릭 DNS를 **직접 붙여 넣습니다** (목록에 뜨는 S3를 고르지 않음).
- 프로토콜 **HTTP만**, 포트 80, 이름 `haru-island-api`.
- 사용자 정의 헤더 `X-Origin-Secret: <ORIGIN_SECRET과 같은 값>`. 서버는 이 헤더가 없거나 다르면 403을 줍니다. 값은 `sudo grep ORIGIN_SECRET /opt/haru-island/.env | cut -d= -f2-`로 꺼냅니다.
- 추가 설정: **응답 시간 초과 60초** (기본 30초. 토스 승인은 서버가 30초까지 기다려서, 기본값이면 서버는 성공했는데 CloudFront가 먼저 504를 낼 수 있음). 응답 완료 시간 초과는 **끔** (켜면 WebSocket이 그 시간마다 끊김), 오리진 IP는 IPv4 전용, Origin HTTP 버전은 **HTTP/1.1** (WebSocket).

**동작**

| 경로 | 원본 | 캐시 정책 | 원본 요청 정책 | 함수 |
|---|---|---|---|---|
| `/api/*` | EC2 | **`CachingDisabled`** | `haru-island-origin` | 없음 |
| `/ws*` | EC2 | **`CachingDisabled`** | `haru-island-origin` | 없음 |
| `/oauth2/*` | EC2 | **`CachingDisabled`** | `haru-island-origin` | 없음 |
| `/login/oauth2/*` | EC2 | **`CachingDisabled`** | `haru-island-origin` | 없음 |
| 기본 (`*`) | S3 | `CachingOptimized` | 없음 | viewer request에 `haru-island-spa-rewrite` |

- 다섯 개 모두 뷰어 프로토콜 정책 **Redirect HTTP to HTTPS**, 응답 헤더 정책 **`SecurityHeadersPolicy`** (HSTS 등). EC2로 가는 넷은 허용 방법 **GET, HEAD, OPTIONS, PUT, POST, PATCH, DELETE**.
- **EC2로 가는 경로의 캐시는 반드시 끕니다.** 켜 두면 한 사람의 응답(내 정보, 일정)이 다른 사람에게 보입니다. 동작을 만들 때 콘솔이 경로에 따라 `UseOriginCacheControlHeaders`를 권장값으로 넣는 경우가 있으니 목록에서 다시 확인합니다.
- 함수는 **기본 경로에만** 붙입니다. "사용자 지정 오류 응답"은 쓰지 않습니다 (API의 401·403·404까지 `index.html`로 바뀜).
- 설정 → 편집에서 **기본 루트 객체 `index.html`**.

CloudFront 주소가 정해지면 서버 `.env`의 `APP_ALLOWED_ORIGINS`·`APP_FRONT_BASE_URL`에 넣고, 아래 주소들을 등록합니다.

- **구글 콘솔** (로컬과 같은 OAuth 클라이언트, 프로젝트 `haru-island`) 승인된 리디렉션 URI: `https://<배포 도메인>/login/oauth2/code/google`. 클라이언트 ID·보안 비밀을 서버 `.env`에 넣고 앱을 다시 올립니다.
  - OAuth 동의 화면이 **테스트** 상태이면 테스트 사용자로 등록한 구글 계정만 로그인할 수 있습니다. 팀원과 시연에 쓸 계정을 미리 등록합니다.
- **카카오 개발자 콘솔** 앱 키의 JavaScript 키 → **JavaScript SDK 도메인**: `https://<배포 도메인>` (기존 localhost는 그대로 둠). 그 JavaScript 키가 GitHub 변수 `VITE_KAKAO_MAP_JS_KEY`입니다.

### 4. GitHub Actions가 쓸 AWS 사용자 (액세스 키)

배포 전용 IAM 사용자를 만들고, 그 액세스 키를 GitHub에 넣습니다.

- 원래는 키 없이 OIDC 역할로 받으려 했지만, **무료 플랜 계정은 OIDC 공급자를 만들 수 없습니다** (유료 기능). 유료 플랜으로 올리면 OIDC로 바꾸는 것이 좋습니다.
- 사용자 이름은 `haru-island-deploy`, **콘솔 접근은 주지 않습니다.**
- 권한은 아래 인라인 정책 하나뿐입니다. 그 서버에 명령 보내기, 그 버킷에 올리기, 그 배포의 캐시 무효화만 할 수 있습니다.
- `<계정 ID>`는 자원이 있는 계정의 12자리(EC2 상세의 "소유자"), `<배포 ID>`는 CloudFront 배포 목록의 **ID**(`E`로 시작)입니다. 도메인(`d….cloudfront.net`)이 아닙니다.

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

저장소의 Settings → Secrets and variables → Actions → **Variables**에는 아래 값을 넣습니다.

| 이름 | 값 |
|---|---|
| `VITE_KAKAO_MAP_JS_KEY` | 카카오맵 JavaScript 키 (브라우저에 내려가는 공개용 키) |
| `VITE_TOSS_TEST_CLIENT_KEY` | 토스 결제위젯 테스트 클라이언트 키 (브라우저에 내려가는 공개용 키) |

앱이 쓰는 비밀값(DB 비밀번호, JWT 키 등)은 GitHub에 넣지 않습니다. 서버의 `.env`에만 있습니다. 토스 테스트 결제 승인에는 같은 테스트 상점의 `TOSS_SECRET_KEY`를 서버의 `.env`에 설정합니다.

Secret 값은 앞뒤 공백 없이 정확히 넣습니다. `CLOUDFRONT_DISTRIBUTION_ID`가 4의 정책에 넣은 ID와 한 글자라도 다르면, 배포 마지막 단계(캐시 무효화)가 `AccessDenied`로 실패합니다 (첫 배포 때 실제로 겪음. 서버와 S3는 이미 올라간 뒤라 서비스에는 영향이 없었음).

### 6. 이미지 패키지를 공개로 바꾸기

GHCR 패키지가 **비공개면** 서버가 이미지를 받지 못합니다. 첫 배포 전에 한 번 확인합니다. 이 저장소는 공개라 패키지도 처음부터 공개로 만들어졌습니다 (2026-12-10 확인).

1. Actions → deploy → Run workflow → `image-only`로 돌려 이미지를 올립니다.
2. 저장소의 Packages → `haru-island`이 Public이 아니면 Package settings → Change visibility → **Public**.

이미지에는 비밀값이 없어서 공개해도 됩니다.

### 7. 서버에서 리허설

main에 머지하기 전에, 6에서 올린 이미지로 서버에서 직접 한 번 띄워 봅니다. 이미지 받기, RDS 연결과 Flyway, Redis, 원본 비밀 헤더까지 한 번에 확인되고, 실제 첫 배포 때 되돌아갈 앞 버전도 생깁니다.

```bash
cd /opt/haru-island
SHA=<6에서 이미지를 올린 커밋 SHA 40자>
sudo curl -fsSL https://raw.githubusercontent.com/hodogu-021025/haru-island/$SHA/deploy/deploy.sh -o deploy.sh
sudo bash deploy.sh $SHA   # 마지막 줄이 "[deploy] 성공: … 버전이 떴습니다"
```

그다음 배포 주소로 `https://<배포 도메인>/api/auth/check-nickname?nickname=test`를 열어 `{"available":true}`가 오면, CloudFront → 서버 → RDS가 모두 이어진 것입니다. 화면은 S3가 비어 있어 아직 403입니다 (첫 배포 때 채워짐).

## 평소 운영

서버에는 AWS 콘솔의 Systems Manager → Session Manager로 들어갑니다. 아래 명령은 `/opt/haru-island`에서 `sudo`로 실행합니다.

| 하려는 일 | 방법 |
|---|---|
| 배포 | `dev → main` PR을 머지합니다 (아래 참고) |
| 배포가 실패한 이유 보기 | `ls -t logs/ \| head -1`로 가장 최근 파일을 찾아 봅니다. "꼭 있어야 하는 값이 없거나 비어 있습니다"로 멈췄으면 서버는 바뀌지 않았고, 아래 확인으로 `.env`를 고친 뒤 워크플로를 다시 돌립니다 |
| `.env`에 꼭 있어야 하는 값이 다 있는지 보기 (값은 안 나옴) | `sudo awk -F= '/^[A-Z_]+=/ { print $1, "길이=" length(substr($0, index($0, "=") + 1)) }' .env`. `DB_URL`·`DB_USERNAME`·`DB_PASSWORD`·`JWT_SECRET`·`APP_ALLOWED_ORIGINS`·`APP_FRONT_BASE_URL`·`ORIGIN_SECRET`이 모두 있고 길이가 0이 아니어야 합니다. 배포 스크립트도 서버를 바꾸기 전에 같은 것을 봅니다 |
| 지금 앱 로그 보기 | `docker compose logs --tail=200 -f app` |
| 손으로 앞 버전으로 되돌리기 | `bash deploy.sh <되돌릴 커밋 SHA 40자>` (그 이미지가 GHCR에 있어야 함) |
| `.env` 값 바꾸기 | 고친 뒤 **먼저 위의 확인으로 꼭 있어야 하는 값이 그대로인지 봅니다** (편집하다 다른 줄이 망가지면 다시 올린 앱이 뜨지 않음). 그다음 `docker compose up -d --force-recreate app`. 다시 뜨는 30~60초 동안 배포 주소가 504를 냅니다. 뜨는지 `docker compose logs -f app`으로 확인 |
| 지금 떠 있는 버전 | `grep APP_IMAGE_TAG .env` |
| 음성·화상(LiveKit) 살펴보기, 키 바꾸기, 남은 사람 정리 끄기 | [specs/media.md "운영할 때"](../specs/media.md#lv-runbook) |

**`dev → main` PR의 승인**: 코드 오너는 **main에 있는** `.github/CODEOWNERS`로 정해집니다. `main`에도 `dev`와 같은 규칙이 걸려 있습니다 (코드 오너 승인, CI 통과, push하면 승인 무효). 이 PR에는 모든 묶음의 파일이 들어 있어서 **묶음마다 코드 오너 한 명씩**, 마이그레이션이나 `specs/errors.md`가 있으면 팀장 한 명의 승인이 필요합니다. 두 팀장이 승인하면 한 번에 채워집니다. 미리 부탁해 두지 않으면 배포가 여기서 멈춥니다.

**첫 관리자 지정**: 관리자 계정은 가입으로 만들지 않습니다 (specs/admin.md). 일반 회원으로 가입한 뒤 DB에서 권한을 바꿉니다. RDS는 서버에서만 접속할 수 있습니다.

```bash
cd /opt/haru-island
sudo docker run --rm -it --env-file .env postgres:18-alpine sh -c \
  'PGPASSWORD="$DB_PASSWORD" psql "host=<RDS 엔드포인트> dbname=haru_island user=$DB_USERNAME sslmode=require"'
# psql 프롬프트에서:
# UPDATE users SET role = 'ADMIN' WHERE email = '<가입한 이메일>';
# \q
```

구글로 가입한 계정은 이메일이 `users`에 없으니 닉네임으로 찾습니다 (`WHERE nickname = '<닉네임>'`).

바뀐 권한은 다시 로그인하면(또는 토큰이 재발급되면) 적용됩니다.

## 첫 배포 뒤 확인할 것

배포 환경에서만 드러나는 문제들입니다. 배포 주소에서 직접 해 봅니다.

| 확인 | 안 되면 볼 곳 |
|---|---|
| 가입·로그인하고 새로고침해도 로그인이 유지된다 | Refresh 쿠키, `/api/*`의 쿠키 전달 |
| 로그인 뒤 `GET /api/me`가 401 없이 온다 | CloudFront가 `Authorization` 헤더를 원본까지 전달하는지 |
| 두 브라우저에서 같은 섬에 들어가 서로 움직이는 것이 보인다 | `/ws*`의 `Origin`·`Sec-WebSocket-*` 전달, `APP_ALLOWED_ORIGINS` |
| 구글 로그인 뒤 프론트로 돌아온다 | 구글 콘솔의 리디렉션 URI, `APP_FRONT_BASE_URL`, `/oauth2/*`·`/login/oauth2/*` 경로 |
| `/island`에서 새로고침해도 화면이 뜨고, 로그인 없이 부른 API는 화면(HTML)이 아니라 JSON 401이 온다 | Function이 기본 경로에만 붙었는지 |
| API 응답 헤더가 `X-Cache: Miss from cloudfront`다 | EC2로 가는 경로의 캐시 끄기 |
| EC2 주소로 직접 부르면 연결되지 않거나 403이고, `/actuator/health`는 배포 주소에서 열리지 않는다 | 보안 그룹, 원본 비밀 헤더 |
| 여행 탭의 카카오맵, AI 섬지기가 동작한다 | 카카오 사이트 도메인, `VITE_KAKAO_MAP_JS_KEY`, `GEMINI_API_KEY` |
| 상점에서 조개 충전을 누르면 토스 결제창이 뜨고, 테스트 결제 뒤 조개가 들어온다 | `VITE_TOSS_TEST_CLIENT_KEY`(저장소 변수), 서버 `.env`의 `TOSS_SECRET_KEY`(같은 테스트 상점의 키). 거절되면 앱 로그의 "토스가 결제 승인을 거절함"에 토스 코드가 남습니다 |
| 음성·화상 토큰 요청이 503 `MEDIA_UNAVAILABLE`이 아니다 | 서버 `.env`의 `LIVEKIT_URL`·`LIVEKIT_API_KEY`·`LIVEKIT_API_SECRET` |
| 로그인을 연달아 틀려도 다른 사람까지 429가 되지 않는다 | CloudFront 원본 요청 정책의 `CloudFront-Viewer-Address`. 빠지면 앱 로그에 "헤더가 없거나 IP 형식이 아님" 경고가 한 번 남습니다 |

그다음 **되돌리기가 실제로 되는지** 한 번 확인합니다. 일부러 뜨지 않는 버전을 올려서 워크플로가 실패로 끝나고 서비스는 앞 버전으로 살아 있는지 봅니다. 마이그레이션이 하나 추가된 버전으로도 해 봅니다 (DB는 되돌아가지 않으므로, 앞 버전이 새 스키마 위에서 도는지 확인).

## 비용과 정리

비용은 배포 횟수가 아니라 **켜 둔 시간**에 붙습니다 (EC2, RDS, 탄력적 IP, EBS). 2주에 20~25달러쯤이고, 무료 플랜 크레딧에서 나갑니다.

- **예산 알림**: Billing → 예산에서 월 예산을 만들고, 범위 옵션에서 요금 유형 `Credit`·`Refund`를 **제외**합니다. 기본값(크레딧 포함)으로 두면 크레딧이 비용을 덮는 동안 늘 0달러라 알림이 오지 않습니다.
- **서비스를 내릴 때** 아래 순서로 지웁니다. 크레딧이 남아 있어도 켜 둔 만큼 줄어듭니다.
  1. CloudFront 배포: 비활성화 → 배포 완료 뒤 삭제. 함수·원본 요청 정책도 삭제
  2. RDS: 수정에서 **삭제 방지 끔** → 삭제 (최종 스냅샷이 필요 없으면 만들지 않음)
  3. EC2: 탄력적 IP **연결 해제 → 릴리스**, 인스턴스 종료
  4. S3: 버킷 비우기 → 삭제
  5. IAM: `haru-island-deploy` 사용자의 액세스 키 삭제 → 사용자 삭제, `haru-island-ec2-role` 삭제
  6. GitHub: 환경 `production`의 Secret 삭제
