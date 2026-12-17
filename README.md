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
