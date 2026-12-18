# WorkSpace Hub Backend

공유 오피스 좌석·회의실·공용 장비 예약, 크레딧 결제/환불, 노쇼 패널티 관리 및 **Spring AI 기반 RAG + Tool Calling 상담 에이전트**를 제공하는 백엔드 서버입니다.

---

## 기술 스택

| 구분 | 기술 |
| :--- | :--- |
| **Language / Runtime** | Java 21 (Virtual Threads 활성화) |
| **Framework** | Spring Boot 4.2.0, Spring Security (JWT), Spring Data JPA |
| **Database** | H2 (로컬/테스트 기본), MariaDB (운영) |
| **AI / RAG** | Spring AI 2.1.0, Google Gemini (`gemini-3.5-flash-lite`, `gemini-embedding-001`) |
| **Vector Store** | `SimpleVectorStore` (기본, 별도 DB 불필요) / `PGvector` (PostgreSQL 16 Docker 선택) |
| **Build / Format** | Gradle 9.9.4, Spotless (`google-java-format` AOSP), SpringDoc OpenAPI (Swagger) |

---

## 빠른 시작 (3단계로 바로 실행)

### 1. 사전 요구사항
- **JDK 21** 이상 (`JAVA_HOME` 설정 권장)
- **Google Gemini API Key** (AI 상담/RAG 기능 사용 시 필요, 일반 백엔드 API만 테스트할 경우 생략 가능)
- *(선택)* **Docker** — PGvector 벡터 DB를 사용할 때만 필요

### 2. 환경변수 설정 (`.env`)
프로젝트 루트에 `.env` 파일을 생성합니다. (`.env`는 `.gitignore`에 등록되어 커밋되지 않습니다.)

```env
# AI 상담/RAG 기능 사용 시 필수
GEMINI_API_KEY=your_gemini_api_key_here

# 벡터 저장소 타입: simple (기본, Docker 불필요) | pgvector (Docker 필요)
AI_VECTOR_STORE_TYPE=simple
```

### 3. 서버 실행 (추천: `test,seed` 프로필)
별도 DB 설치 없이 **H2 인메모리 DB + 테스트용 초기 데이터(회원·회의실·장비·예약)**로 바로 실행됩니다.

#### Windows (PowerShell)
```powershell
$env:SPRING_PROFILES_ACTIVE = "test,seed"
.\gradlew.bat bootRun
```

#### macOS / Linux
```bash
SPRING_PROFILES_ACTIVE=test,seed ./gradlew bootRun
```

#### IntelliJ IDEA에서 실행
1. 우측 상단 실행 구성 편집(`Edit Configurations...`) → `Application` 선택
2. **Active profiles**에 `test,seed` 입력 후 실행(▶)

> 서버가 정상 기동되면 `http://localhost:8080`에서 응답합니다. (CORS 허용 Origin: `http://localhost:3000`, `http://127.0.0.1:3000`)

---

## 실행 프로필 안내

| 프로필 | DB / 데이터 | 용도 |
| :--- | :--- | :--- |
| `test` *(기본)* | H2 인메모리 DB (빈 데이터) | 기본 로컬 실행 및 단위·통합 테스트 |
| `test,seed` *(추천)* | H2 인메모리 DB + 초기 시드 데이터 자동 적재 | 프론트엔드 연동·시연·Swagger 즉시 테스트 |
| `prod` | MariaDB (환경변수 주입 필수) | 운영/스테이징 서버 배포 |
| `lite` | H2 인메모리 DB + AI Mock 어댑터 + `SimpleVectorStore` | AI 파이프라인 단독 테스트·벤치마크 실행 |

### `seed` 프로필 기본 테스트 계정
`test,seed` 프로필로 서버를 띄우면 회원 12명, 회의실 12개, 장비 6개, 예약 3건이 자동 생성됩니다.

- **일반(BASIC) 회원:** `user01` ~ `user08`
- **프로(PRO) 회원:** `user09` ~ `user12`
- **공통 비밀번호:** `test1234!` (초기 크레딧 `100,000` 보유)

### 운영(`prod`) 프로필 실행 예시
```bash
SPRING_PROFILES_ACTIVE=prod \
DB_HOST=localhost \
DB_PORT=3306 \
DB_NAME=workspace \
DB_USERNAME=root \
DB_PASSWORD=your_db_password \
JWT_SECRET=your_32bytes_or_longer_secret_key_here \
ADMIN_USERNAME=admin \
ADMIN_PASSWORD=your_admin_password \
GEMINI_API_KEY=your_gemini_api_key \
./gradlew bootRun
```

---

## PGvector(Docker) 연동 실행 (선택)

기본값인 `AI_VECTOR_STORE_TYPE=simple`은 별도 컨테이너 없이 바로 동작합니다. PostgreSQL `pgvector`로 실행하려면 아래 순서대로 기동하세요.

```bash
# 1. PGvector 컨테이너 실행 (localhost:5433/workspace_vector)
docker compose -f docker-compose.pgvector.yml up -d

# 2. .env에서 벡터 저장소 타입 변경 후 서버 실행
# AI_VECTOR_STORE_TYPE=pgvector
```

---

## Swagger API 문서 & 테스트

서버 실행 후 브라우저에서 바로 API 명세를 확인하고 테스트할 수 있습니다.

- **Swagger UI:** http://localhost:8080/swagger-ui.html
- **OpenAPI JSON:** http://localhost:8080/v3/api-docs

### 인증이 필요한 API 테스트 방법
1. `POST /api/auth/login`에서 `{"username": "user01", "password": "test1234!"}`로 로그인하여 `accessToken` 복사
2. Swagger UI 우측 상단의 **`Authorize`** 버튼 클릭 → 발급받은 `accessToken` 입력
3. 이후 예약(`POST /api/reservations`), 결제, 크레딧, AI 대화(`POST /api/v1/ai/chat`) 등을 바로 실행

---

## 빌드 · 테스트 · 코드 포맷

처음 빌드 시 팀 Git Hook(`.githooks`)이 자동 등록됩니다.

```bash
# 코드 포맷 자동 정리 (Spotless)
./gradlew spotlessApply

# 포맷 검사 + 전체 단위 테스트 + 빌드
./gradlew build
```

> Windows PowerShell에서는 `./gradlew` 대신 `.\gradlew.bat`을 사용하세요.

---

## AI 벤치마크 실행 방법

`operating-policy.md`와 `src/test/resources/eval/` 평가 데이터셋을 이용해 `BASELINE / V1 / V2 / V3` 모드의 정확도·지연시간·토큰 사용량을 측정할 수 있습니다. (`.env`에 `GEMINI_API_KEY` 필요)

```powershell
# Windows PowerShell (V3 모드, 통합 98문항 기준)
$env:APP_AI_EVAL_MODE = "V3"
$env:APP_AI_BENCHMARK_DATASET_PATH = "classpath:eval/full-regression-98-dataset.json"
$env:APP_AI_BENCHMARK_CONCURRENCY = "1"
$env:APP_AI_BENCHMARK_PACING_MS = "2000"
$env:APP_AI_BENCHMARK_WARM_PASS = "false"
.\gradlew.bat integrationTest --tests "*AiBenchmarkRunnerTest" --rerun-tasks
```

- 실행 완료 시 `.ai-cache/benchmark-report-{MODE}.md`가 자동 생성됩니다.
- 4개 버전(`BASELINE → V1 → V2 → V3`) 98문항 측정 결과 및 macOS/Linux 명령어는 [docs/ai-benchmark-report-template.md](docs/ai-benchmark-report-template.md)를 참고하세요.

---

## 주요 문서 및 참고 파일

- [CONTRIBUTING.md](CONTRIBUTING.md) — 브랜치 전략 및 커밋 컨벤션
- [operating-policy.md](operating-policy.md) — AI RAG 인덱싱 대상 공유 오피스 운영 정책 문서
- [docs/ai-benchmark-report-template.md](docs/ai-benchmark-report-template.md) — AI 파이프라인 98문항 벤치마크 비교 결과 및 실행 가이드
- [docs/login-flow.md](docs/login-flow.md) — 로그인·인증 흐름 안내
