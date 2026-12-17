# 인증 과정

JWT 토큰 방식이다. 서버는 로그인 상태를 저장하지 않고, 요청마다 토큰을 검증한 뒤 회원을 DB에서 조회한다.

## 1. 회원가입

`POST /api/auth/signup`

1. `AuthController`가 입력값을 검증한다. 잘못되면 400 `VALIDATION_ERROR`
2. `MemberService`가 아이디와 이메일 중복을 확인한다. 중복이면 409 `DUPLICATE_USERNAME` 또는 `DUPLICATE_EMAIL`
3. 비밀번호를 BCrypt로 암호화해 저장한다. 전화번호는 숫자만 저장한다.
4. 201과 함께 로그인과 같은 형식으로 토큰과 회원 정보를 응답한다. 따로 로그인하지 않아도 된다. 역할은 항상 `MEMBER`, 등급은 `BASIC`이다.

```json
{
  "username": "minji",
  "password": "password1234",
  "name": "김민지",
  "email": "minji@example.com",
  "phone": "010-1234-5678"
}
```

관리자는 회원가입으로 만들 수 없다. 앱을 시작할 때 `AdminAccountInitializer`가 설정값으로 만든다.

## 2. 로그인

`POST /api/auth/login`

```mermaid
sequenceDiagram
    participant C as 클라이언트
    participant A as AuthController / AuthService
    participant M as AuthenticationManager
    participant U as CustomUserDetailsService
    participant T as TokenProvider

    C->>A: username, password
    A->>M: 인증 요청
    M->>U: 아이디로 회원 조회
    U-->>M: CustomUserDetails
    M->>M: 비밀번호 확인
    M-->>A: 인증 성공
    A->>T: 토큰 발급 요청
    T-->>A: accessToken
    A-->>C: 200, accessToken과 회원 정보
```

요청

```json
{
  "username": "minji",
  "password": "password1234"
}
```

응답

```json
{
  "accessToken": "eyJhbGciOi...",
  "tokenType": "Bearer",
  "expiresIn": 86400,
  "member": {
    "id": 2,
    "username": "minji",
    "name": "김민지",
    "email": "minji@example.com",
    "grade": "BASIC",
    "role": "MEMBER"
  }
}
```

- `expiresIn`은 토큰의 유효 시간(초)이다. `test`는 1일, `prod`는 1시간이다.
- 없는 아이디와 틀린 비밀번호는 모두 401 `INVALID_CREDENTIALS`로 응답한다. 어떤 값이 틀렸는지 알려 주지 않기 위해서다.
- 이용 정지된 회원은 로그인할 수 있고, 예약만 제한된다.

### 토큰에 들어 있는 값

| 항목 | 내용 |
|---|---|
| `sub` | 로그인 ID (`username`) |
| `ver` | 토큰 버전. 비밀번호를 바꾸기 전의 토큰을 막는 데 쓴다 (5장) |
| `iat` | 발급 시각 |
| `exp` | 만료 시각 |

역할은 넣지 않는다. 토큰 내용은 누구나 읽을 수 있으므로 비밀번호 같은 정보를 넣으면 안 된다.

## 3. 로그인 후 API 호출

로그인으로 받은 토큰을 요청 헤더에 넣는다.

```http
GET /api/reservations
Authorization: Bearer eyJhbGciOi...
```

```mermaid
sequenceDiagram
    participant C as 클라이언트
    participant S as Security 필터 (SecurityConfig)
    participant U as CustomUserDetailsService
    participant R as 컨트롤러

    C->>S: Authorization 헤더의 토큰
    S->>S: 서명과 만료 시각 검증
    S->>U: 토큰의 아이디로 회원 조회
    U-->>S: CustomUserDetails
    S->>S: 토큰 버전, 접근 권한 확인
    S->>R: 로그인한 회원 정보와 함께 전달
    R-->>C: 응답
```

회원을 매번 다시 조회하므로 역할 변경과 비밀번호 재설정이 기존 토큰에도 바로 반영된다.

컨트롤러에서는 로그인한 회원을 이렇게 꺼낸다.

```java
@GetMapping("/example")
public void example(@AuthenticationPrincipal CustomUserDetails user) {
    Long memberId = user.getMemberId();
}
```

### 내 정보 조회

`GET /api/members/me` → 200

```json
{
  "id": 2,
  "username": "minji",
  "name": "김민지",
  "email": "minji@example.com",
  "phone": "01012345678",
  "grade": "BASIC",
  "role": "MEMBER",
  "noShowCount": 0,
  "suspendedUntil": null,
  "suspended": false
}
```

`suspended`는 지금 예약 이용 정지 기간인지를 나타낸다. 저장된 값이 아니라 `suspendedUntil`과 현재 시각을 비교해 계산한다.

### 실패 응답

| 상황 | 응답 |
|---|---|
| 토큰이 잘못되었거나 만료됨, 비밀번호를 재설정하기 전의 토큰, DB에서 삭제된 회원 | 401 `UNAUTHORIZED` |
| 로그인이 필요한 API를 토큰 없이 호출 | 401 `UNAUTHORIZED` |
| 로그인했지만 권한이 없음 | 403 `FORBIDDEN` |

> **현재 상태**: 개발을 위해 `SecurityConfig`에서 모든 API를 임시로 열어 두었다. 그래서 403은 나오지 않고, 토큰 없이 호출하면 로그인을 직접 확인하는 예약 API와 내 정보 조회 API만 401을 응답한다. 배포하기 전에 권한 규칙을 되돌려야 한다.

## 4. 로그아웃과 만료

- 로그아웃 API는 없다. 클라이언트가 저장한 토큰을 지우면 된다. 지운 토큰도 만료될 때까지는 유효하다.
- 토큰 재발급 기능이 없다. 만료되면 다시 로그인한다.

## 5. 아이디 찾기와 비밀번호 재설정

둘 다 토큰 없이 호출하며, **이메일과 전화번호가 모두 일치해야 한다.** 일치하는 회원이 없으면 404 `MEMBER_NOT_FOUND`를 응답한다. 전화번호가 없는 회원(관리자, 이전에 가입한 회원)은 쓸 수 없다.

### 아이디 찾기

`POST /api/auth/find-id` → 200

```json
{
  "email": "minji@example.com",
  "phone": "010-1234-5678"
}
```

```json
{ "username": "mi***" }
```

아이디의 앞 두 글자만 보여 준다. 세 글자 이하면 절반만 보여 준다.

### 비밀번호 재설정

`POST /api/auth/reset-password` → 204

```json
{
  "email": "minji@example.com",
  "phone": "010-1234-5678",
  "newPassword": "new-password1234"
}
```

비밀번호를 바꾸면서 회원의 토큰 버전(`members.token_version`)을 1 올린다. 요청마다 토큰의 `ver`와 비교하므로 이전에 발급한 토큰은 모두 401이 된다.

> **한계**: 이메일과 전화번호를 아는 사람은 누구나 비밀번호를 바꿀 수 있다. 실제로 서비스하려면 이메일 인증처럼 본인을 확인하는 절차가 필요하다.

## 6. 설정

| 설정 (`app.auth`) | `test` (기본) | `prod` |
|---|---|---|
| `jwt-secret` (서명 키) | `application-test.yaml`의 개발용 키 | 환경변수 `JWT_SECRET` (32바이트 이상) |
| `token-validity` (유효 시간) | 1일 | 1시간 (기본값) |
| `admin` (관리자 계정) | `admin` / `admin1234` | 환경변수 `ADMIN_USERNAME`, `ADMIN_PASSWORD` |

`prod`에서 환경변수가 없으면 앱이 시작되지 않는다.

## 7. 관련 파일

| 파일 | 역할 |
|---|---|
| `auth/AuthController` | 회원가입, 로그인, 아이디 찾기, 비밀번호 재설정 API |
| `auth/AuthService` | 회원가입 후 토큰 발급, 로그인 처리 |
| `auth/CustomUserDetailsService` | 아이디로 회원 조회 |
| `auth/CustomUserDetails` | 로그인한 회원 정보 |
| `auth/TokenProvider` | 토큰 발급 |
| `auth/AdminAccountInitializer` | 관리자 계정 생성 |
| `config/SecurityConfig` | 토큰 검증, 접근 권한, 401/403 응답 |
| `domain/member/MemberController` | 내 정보 조회 API |
| `domain/member/MemberService` | 회원 저장, 내 정보 조회, 아이디 찾기, 비밀번호 재설정 처리 |
