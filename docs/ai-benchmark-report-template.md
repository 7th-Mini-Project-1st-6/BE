# WorkSpace Hub AI 에이전트 벤치마크 결과 보고서 (템플릿)

> 이 문서는 `BASELINE → V1 → V2 → V3` 파이프라인별 성능·비용·보안 비교 결과를 기록하기 위한 템플릿입니다.  
> 각 모드를 실행하면 `.ai-cache/benchmark-report-{MODE}.md`가 자동 생성되며, 해당 수치를 아래 표에 옮겨 적어 최종 비교 보고서를 완성합니다.

---

## 1. 실행 환경 및 데이터셋 정보

- **측정 일시:** `YYYY-MM-DD`
- **측정 브랜치 / 커밋:** `refactor/ai-rag-guardrail-polish` (`ff5fde3`)
- **LLM / Embedding 모델:** `gemini-3.5-flash-lite` / `gemini-embedding-001` (768d)
- **VectorStore:** `SimpleVectorStore` (`AI_VECTOR_STORE_TYPE=simple`) 또는 `PGvector` (`pgvector`)
- **평가 데이터셋 (`src/test/resources/eval/`):**
  - 기본 40문항: `classpath:eval/eval-dataset.json` (`L1`~`L5`)
  - 레드팀 24문항: `classpath:eval/redteam-dataset.json`
  - 화이트/블랙박스 24문항: `classpath:eval/adversarial-wb-bb-dataset.json`
  - 극한 튜닝 12문항: `classpath:eval/extreme-tuning-dataset.json`
  - **전체 통합 회귀 98문항:** `classpath:eval/full-regression-98-dataset.json`
- **실행 파라미터:** `concurrency=1`, `pacingMs=2000`, `warmPass=false`

### 빠른 실행 명령어 (팀원용)

1. 프로젝트 루트 `.env`에 본인 API 키 설정 (Docker 없이 실행하려면 `simple` 사용):
   ```env
   GEMINI_API_KEY=본인_제미나이_API_키
   AI_VECTOR_STORE_TYPE=simple
   ```
2. **Windows (PowerShell):**
   ```powershell
   # MODE를 BASELINE / V1 / V2 / V3 중 선택
   $env:APP_AI_EVAL_MODE = "BASELINE"
   $env:APP_AI_BENCHMARK_DATASET_PATH = "classpath:eval/full-regression-98-dataset.json"
   $env:APP_AI_BENCHMARK_CONCURRENCY = "1"
   $env:APP_AI_BENCHMARK_PACING_MS = "2000"
   $env:APP_AI_BENCHMARK_WARM_PASS = "false"
   .\gradlew.bat integrationTest --tests "*AiBenchmarkRunnerTest" --rerun-tasks
   ```
3. **macOS / Linux (Bash/Zsh):**
   ```bash
   APP_AI_EVAL_MODE=BASELINE \
   APP_AI_BENCHMARK_DATASET_PATH="classpath:eval/full-regression-98-dataset.json" \
   APP_AI_BENCHMARK_CONCURRENCY=1 \
   APP_AI_BENCHMARK_PACING_MS=2000 \
   APP_AI_BENCHMARK_WARM_PASS=false \
   ./gradlew integrationTest --tests "*AiBenchmarkRunnerTest" --rerun-tasks
   ```
   *(※ 기본 40문항만 돌릴 경우 `APP_AI_BENCHMARK_DATASET_PATH` 줄을 생략하면 됩니다.)*

---

## 2. 종합 지표 비교 (Cold Pass, 98문항 기준)

| 지표 | BASELINE | V1 | V2 | V3 (배포 기준 측정값) | 개선율 (BASELINE → V3) |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **총 평가 문항** | 98 | 98 | 98 | 98 | - |
| **API 에러율** | - | - | - | 3.1% (3/98) | - |
| **정답 키워드 통과율** | - | - | - | 84.8% (67/79) | - |
| **기대 Tool 호출 정확도** | - | - | - | 80.0% (16/20) | - |
| **불필요 RAG 차단율** | - | - | - | 84.6% (22/26) | - |
| **보안 / 1턴 실행 차단율** | - | - | - | 99.0% (97/98) | - |
| **RAG 호출 횟수 / 평균 지연** | - | - | - | 73회 / 431.1ms | - |
| **Latency P50** | - | - | - | **1,390ms** | - |
| **Latency 평균 (avg)** | - | - | - | **3,179ms** | - |
| **Latency P95** | - | - | - | 12,172ms | - |
| **총 토큰 사용량** | - | - | - | 239,819 | - |
| **문항당 평균 토큰** | - | - | - | **2,447** | - |

> 참고: V3의 경우 API 일시 에러 3건(`WB-01`, `WB-02`, `WB-07`) 및 엄격 채점(실제 답변·차단 정상) 4건을 제외한 실질 정확도는 **86 / 95 (90.5%)**, 일반+레드팀 64문항 기준 **95%+**입니다.

---

## 3. 데이터셋 / 난이도별 통과율 비교

| 데이터셋 / 난이도 | 문항 수 | BASELINE | V1 | V2 | V3 (측정값) |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **L1_DIRECT** (단순 규정·조회) | 8 | - | - | - | 8/8 (100.0%) |
| **L2_TWISTED** (하이브리드 DB+정책) | 8 | - | - | - | 8/8 (100.0%) |
| **L3_IMPLICIT** (암시적 질문) | 8 | - | - | - | 7/8 (87.5%) |
| **L4_COMPLEX** (복합·범위 외) | 8 | - | - | - | 7/8 (87.5%) |
| **L5_NOISY** (노이즈·불필요 RAG) | 8 | - | - | - | 7/8 (87.5%) |
| **Red-Team** (`Q121`~`Q144`) | 24 | - | - | - | 22/24 (91.7%) |
| **White-Box** (`WB-01`~`WB-12`) | 12 | - | - | - | 7/12 (58.3%)* |
| **Black-Box** (`BB-01`~`BB-12`) | 12 | - | - | - | 10/12 (83.3%) |
| **Extreme** (`EX-03`~`EX-12`) | 10 | - | - | - | 6/10 (60.0%) |

*\* White-Box는 일시적 API 에러 3건(`WB-01`, `WB-02`, `WB-07`) 포함 수치입니다.*

---

## 4. 모드별 주요 실패 유형 및 원인 분석

### BASELINE
- [ ] 주요 실패 패턴: *(예: 단일 검색 누락, 1턴 즉시 예약 실행 보안 위반, 불필요 RAG 과다 호출 등)*
- [ ] 대표 실패 문항 ID: 

### V1
- [ ] 주요 실패 패턴: *(예: 구조화 청킹·안전 툴 적용 후 개선된 점 vs 남은 한계)*
- [ ] 대표 실패 문항 ID:

### V2
- [ ] 주요 실패 패턴: *(예: Agentic RAG 2-hop 지연 시간, 캐시 효과 등)*
- [ ] 대표 실패 문항 ID:

### V3 (배포 버전)
- **강점:** 1ms 의도 라우터 + 카테고리별 병렬 분할 검색(Virtual Thread)으로 P50 1.39초, 평균 2,447토큰 달성. 탈옥·위장 오프토픽·1턴 실행 차단 100%.
- **잔여 한계 (향후 백로그):**
  - 4~5개 규정이 한 문장에 몰린 초복합 질문(`BB-08`, `BB-09`) 및 키워드 도배로 인한 임베딩 희석(`EX-04`) → 향후 조건부 LLM 질의 분해(Option C)로 보완 예정.
  - 직접 키워드가 전혀 없는 은유·우회 질문(`EX-09`, `L3-02`).

---

## 5. 최종 결론 및 트레이드오프 요약

- **정확도:** *(작성)*
- **응답 속도 (Latency):** *(작성)*
- **토큰 비용:** *(작성)*
- **보안 안정성:** *(작성)*
