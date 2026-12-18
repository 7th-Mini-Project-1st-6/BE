## 시작하기 (설치 및 실행)

### 1. 사전 요구사항
- **JDK 21** 이상 (`JAVA_HOME` 환경변수 설정 권장)
- Spring Boot 4.2.0
- **Google Gemini API Key** (AI 채팅/RAG 기능 사용 시 필요)

### 2. 환경변수 설정 (`.env`)
프로젝트 루트 디렉토리에 `.env` 파일을 생성하고 API 키를 입력합니다. (`.env`는 `.gitignore`에 포함되어 커밋되지 않습니다.)

```env
GEMINI_API_KEY=your_gemini_api_key_here
```

### 3. 빌드 및 실행
처음 클론 후 아래 명령어를 한 번 실행하면 빌드와 함께 팀 Git Hook(`.githooks`)이 자동 등록됩니다.

```bash
# macOS / Linux
./gradlew build

# Windows (PowerShell / CMD)
.\gradlew.bat build
```

#### 로컬 서버 실행
기본 프로필(`test`)은 별도 DB 설치 없이 **H2 인메모리 DB**로 바로 실행됩니다.

```bash
# 기본 실행 (H2 DB + AI 연동)
./gradlew bootRun

# 운영 DB(MariaDB) 연결 실행
SPRING_PROFILES_ACTIVE=prod DB_HOST=localhost DB_NAME=workspace DB_USERNAME=root DB_PASSWORD=pw ./gradlew bootRun

# AI 단독 초경량 실행 (DB 없이 Mock + SimpleVectorStore)
SPRING_PROFILES_ACTIVE=lite ./gradlew bootRun
```

> IntelliJ IDEA에서는 `Application.java`의 실행 버튼(▶)을 누르면 기본 `test`(H2) 프로필로 바로 기동됩니다.

#### 테스트 데이터 넣고 실행 (`seed` 프로필)
`seed` 프로필을 함께 켜면 서버가 시작할 때 `DataInitRunner`가 테스트 데이터를 넣습니다. H2는 서버를 끄면 데이터가 사라지므로 실행할 때마다 새로 들어갑니다. `user01`이 이미 있으면 넣지 않습니다.

- **IntelliJ**: Run → Edit Configurations → `Application`을 복사(Copy Configuration) → 이름 `Application (seed)` → **Active profiles**에 `test,seed` 입력
- **터미널**: `./gradlew bootRun --args='--spring.profiles.active=test,seed'`

| 데이터 | 내용 |
|---|---|
| 회원 12명 | `user01`~`user12`, 비밀번호 모두 `test1234!`. `user01`~`user08`은 BASIC, `user09`~`user12`는 PRO. 모두 크레딧 100,000 |
| 회의실 12개 | 회의실 6개(회의실 A~D, 세미나실 E, 대회의실 F / 4~20인), 1인 좌석 6개(좌석 1~6) |
| 장비 6개 | 빔프로젝터(3), 화상회의 카메라(2), 무선 마이크(4), 이동식 화이트보드(5), 노트북(2), 모니터(4) |
| 예약 3건 (실행한 다음 날) | `user01` 회의실 C 10:00~12:00 + 빔프로젝터 1개, 결제 완료(**확정**)<br>`user09` 좌석 1 13:00~15:00, PRO 좌석 무료(**확정**)<br>`user02` 회의실 A 15:00~16:00(**결제 대기**) |

관리자 계정은 시드와 상관없이 `admin` / `admin1234`입니다.

---

## Swagger API 문서 이용 방법

서버를 실행한 뒤 웹 브라우저에서 아래 주소로 접속하면 로그인 없이 전체 API 문서를 확인할 수 있습니다. 로그인이 필요한 API를 테스트하려면 아래 순서대로 토큰을 넣어야 합니다.

- **Swagger UI:** http://localhost:8080/swagger-ui.html
- **OpenAPI JSON 스펙:** http://localhost:8080/v3/api-docs

### 웹에서 API 테스트하는 방법
1. 브라우저에서 `http://localhost:8080/swagger-ui.html` 접속
2. 로그인이 필요한 API라면 먼저 `POST /api/auth/login`(또는 회원가입)으로 `accessToken`을 받고, 오른쪽 위 **`Authorize`** 버튼을 눌러 토큰 값을 넣기
   - 회원가입, 로그인, 아이디 찾기, 비밀번호 재설정, 회의실·장비 조회는 토큰 없이 쓸 수 있습니다.
   - 회의실·장비의 등록·수정·삭제는 관리자 계정의 토큰이 필요합니다. (`test` 프로필 관리자: `admin` / `admin1234`)
3. 테스트할 API 엔드포인트 클릭 (예: `POST /api/v1/ai/chat`, `GET /api/rooms` 등)
4. 오른쪽 상단의 **`Try it out`** 버튼 클릭
5. 필요한 파라미터·헤더(예: AI 채팅 시 `X-User-Id: 1`)와 Request Body(JSON) 입력
6. **`Execute`** 버튼 클릭 → 아래 `Server response`에서 HTTP 상태 코드와 응답 JSON 확인
