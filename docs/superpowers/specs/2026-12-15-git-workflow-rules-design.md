# Git 작업 규칙 자동 검사 설계

**목적:** 브랜치명, 커밋 메시지, 포맷, 빌드 오류를 머지 전에 잡는다.

**제약:** 비공개 레포 + GitHub Free라서 서버에서 머지를 강제로 막을 수 없다.
로컬 hook도 `--no-verify`로 건너뛸 수 있다.

## 검토한 방식
- 로컬 hook만: 빠르지만 건너뛰면 흔적이 없다.
- CI만: 흔적은 남지만 푸시한 뒤에야 안다.
- **로컬 hook + CI (선택):** hook이 실수를 먼저 막고, CI가 위반을 PR에 표시한다.

## 규칙
- 타입: `feat|fix|refactor|docs|test|chore|hotfix`
- 브랜치명: `feat/12-login` 또는 `feat/login`
- 커밋 메시지와 PR 제목: `feat: 설명` 또는 `feat(범위): 설명`
- `main`, `dev`, `dev-backend`, `dev-ai` 직접 커밋과 푸시 금지
- 푸시와 PR마다 Spotless 검사를 포함한 `./gradlew build`
- 위 브랜치에 푸시된 커밋이 GitHub PR 머지로 생긴 것이 아니면 CI 실패로 표시
- 규칙은 `.githooks/check-*`에만 정의하고 hook과 CI가 함께 쓴다.

## 하지 않는 것
- Checkstyle, CODEOWNERS
- DB 테스트 구성. `contextLoads()`는 `integration` 태그로 분리해 기본 빌드에서
  제외하고, DB 구성이 정해지면 Testcontainers와 함께 CI에 넣는다.
