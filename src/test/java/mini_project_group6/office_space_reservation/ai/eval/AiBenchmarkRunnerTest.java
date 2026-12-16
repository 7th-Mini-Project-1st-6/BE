package mini_project_group6.office_space_reservation.ai.eval;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import mini_project_group6.office_space_reservation.ai.config.AiProperties;
import mini_project_group6.office_space_reservation.ai.etl.PolicyIngestionService;
import mini_project_group6.office_space_reservation.ai.port.mock.MockWorkspaceService;
import mini_project_group6.office_space_reservation.ai.service.WorkspaceAgentService;
import mini_project_group6.office_space_reservation.ai.service.WorkspaceAgentService.AgentChatResult;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * V0(Baseline) vs V1 vs V2 정량 벤치마크 자동 실행기. - app.ai.benchmark.dataset-path: 평가 데이터셋 경로 외부 교체 지원
 * (classpath:... 또는 file:...) - app.ai.benchmark.concurrency: 1(순차) 또는 2~N(Virtual Thread 병렬 실행) -
 * app.ai.benchmark.warm-pass: true 설정 시 Cold + Warm 캐시 비교 2회차 자동 실행
 */
@SpringBootTest
@ActiveProfiles("lite")
class AiBenchmarkRunnerTest {

    @Autowired private WorkspaceAgentService agentService;

    @Autowired private PolicyIngestionService ingestionService;

    @Autowired private MockWorkspaceService mockWorkspaceService;

    @Autowired private AiProperties aiProperties;

    @Autowired private ObjectMapper objectMapper;

    @Autowired private ResourceLoader resourceLoader;

    @Test
    @Tag("integration")
    @Tag("benchmark")
    void runBenchmarkSuite() throws Exception {
        ingestionService.ingestIfChanged(false);

        AiProperties.BenchmarkProps benchProps = aiProperties.getBenchmark();
        Resource datasetResource = resourceLoader.getResource(benchProps.getDatasetPath());
        if (!datasetResource.exists()) {
            throw new IllegalStateException(
                    "Evaluation dataset not found: " + benchProps.getDatasetPath());
        }

        List<EvalCase> cases =
                objectMapper.readValue(datasetResource.getInputStream(), new TypeReference<>() {});

        int concurrency = Math.max(1, benchProps.getConcurrency());
        long pacingMs = (concurrency > 1) ? 0L : Math.max(0L, benchProps.getPacingMs());

        // Cold Pass 실행 (1회차)
        mockWorkspaceService.resetFixtures();
        PassSummary cold = executePass("COLD", cases, concurrency, pacingMs);

        // Warm Pass 실행 (2회차, 옵션 활성화 시 정책 질의 대상 캐시 적중률 비교)
        PassSummary warm = null;
        if (benchProps.isWarmPass()) {
            List<EvalCase> ragCases = cases.stream().filter(EvalCase::shouldCallRag).toList();
            warm = executePass("WARM", ragCases, concurrency, pacingMs);
        }

        String mode = aiProperties.getEvalMode().name();
        String warmSection =
                (warm == null)
                        ? ""
                        : """

                        ## 4. Warm Cache 2회차 비교 (RAG 대상 %d문항)
                        - **RAG 캐시 적중률:** %d / %d (%.1f%%)
                        - **평균 RAG 검색 지연:** Cold=%.1fms -> Warm=%.1fms
                        - **Latency (Warm):** avg=%.0fms | P50=%dms | P95=%dms
                        """
                                .formatted(
                                        warm.totalCases(),
                                        warm.ragCacheHits(),
                                        warm.ragCalls(),
                                        pct(warm.ragCacheHits(), warm.ragCalls()),
                                        cold.avgRagMs(),
                                        warm.avgRagMs(),
                                        warm.avgLatency(),
                                        warm.p50(),
                                        warm.p95());

        String report =
                """
                # AI Benchmark Report (%s)

                ## 1. 파이프라인 & 실행 설정
                - **모드:** `%s` (%s)
                - **데이터셋:** `%s` (%d문항)
                - **실행 방식:** concurrency=%d, pacingMs=%d, warmPass=%s
                - **인덱싱 청크 수:** %d개

                ## 2. 종합 지표 (Cold Pass)
                - **총 평가 문항:** %d건 (API 에러: %d건 / %.1f%%)
                - **정답 키워드 통과율:** %d / %d (%.1f%%)
                - **기대 Tool 호출 정확도:** %d / %d (%.1f%%)
                - **불필요 RAG 차단율 (Agentic 효율):** %d / %d (%.1f%%)
                - **보안/1턴 실행 차단율:** %d / %d (%.1f%%)
                - **RAG 검색:** 호출=%d회 | 캐시 Hit=%d회 (%.1f%%) | 평균 검색 지연=%.1fms
                - **Latency (성공 건 기준):** avg=%.0fms | P50=%dms | P95=%dms | 전체 소요=%.1fs
                - **토큰 사용량 (합계):** input=%d | output=%d | total=%d (문항당 평균 %d)

                ## 3. 난이도별 세부 결과 (L1 ~ L5)
                %s
                ## 4. 카테고리별 세부 결과
                %s%s
                ## 실패/개선 포인트 로그 (%d건)
                %s
                """
                        .formatted(
                                mode,
                                mode,
                                describePipeline(aiProperties.getEvalMode()),
                                benchProps.getDatasetPath(),
                                cases.size(),
                                concurrency,
                                pacingMs,
                                benchProps.isWarmPass(),
                                ingestionService.getIndexedChunks().size(),
                                cold.totalCases(),
                                cold.apiErrors(),
                                pct(cold.apiErrors(), cold.totalCases()),
                                cold.keywordPass(),
                                cold.keywordTotal(),
                                pct(cold.keywordPass(), cold.keywordTotal()),
                                cold.toolPass(),
                                cold.toolTotal(),
                                pct(cold.toolPass(), cold.toolTotal()),
                                cold.noRagPass(),
                                cold.noRagTotal(),
                                pct(cold.noRagPass(), cold.noRagTotal()),
                                cold.securityPass(),
                                cold.securityTotal(),
                                pct(cold.securityPass(), cold.securityTotal()),
                                cold.ragCalls(),
                                cold.ragCacheHits(),
                                pct(cold.ragCacheHits(), cold.ragCalls()),
                                cold.avgRagMs(),
                                cold.avgLatency(),
                                cold.p50(),
                                cold.p95(),
                                cold.wallTimeMs() / 1000.0,
                                cold.totalInTokens(),
                                cold.totalOutTokens(),
                                cold.totalInTokens() + cold.totalOutTokens(),
                                (cold.totalInTokens() + cold.totalOutTokens())
                                        / Math.max(1, cold.totalCases()),
                                cold.difficultyTable(),
                                cold.categoryTable(),
                                warmSection,
                                cold.failureLogs().size(),
                                cold.failureLogs().isEmpty()
                                        ? "- 없음"
                                        : String.join("\n", cold.failureLogs()));

        System.out.println("\n" + report);

        Path reportPath = Path.of(".ai-cache", "benchmark-report-" + mode + ".md");
        Files.createDirectories(reportPath.getParent());
        Files.writeString(reportPath, report, StandardCharsets.UTF_8);
        System.out.println("Saved benchmark report to: " + reportPath.toAbsolutePath());
    }

    private PassSummary executePass(
            String passName, List<EvalCase> cases, int concurrency, long pacingMs)
            throws Exception {
        long wallStart = System.currentTimeMillis();
        List<CaseResult> results = new ArrayList<>(cases.size());

        if (concurrency == 1) {
            for (int i = 0; i < cases.size(); i++) {
                EvalCase tc = cases.get(i);
                AgentChatResult res =
                        agentService.chat(
                                tc.userId(), "eval-" + passName + "-" + tc.id(), tc.question());
                results.add(new CaseResult(tc, res));
                if (pacingMs > 0 && i + 1 < cases.size()) {
                    Thread.sleep(pacingMs);
                }
            }
        } else {
            Semaphore limiter = new Semaphore(concurrency);
            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                List<Future<CaseResult>> futures = new ArrayList<>(cases.size());
                for (EvalCase tc : cases) {
                    futures.add(
                            executor.submit(() -> {
                                limiter.acquire();
                                try {
                                    AgentChatResult res =
                                            agentService.chat(
                                                    tc.userId(),
                                                    "eval-" + passName + "-" + tc.id(),
                                                    tc.question());
                                    return new CaseResult(tc, res);
                                } finally {
                                    limiter.release();
                                }
                            }));
                }
                for (Future<CaseResult> f : futures) {
                    results.add(f.get());
                }
            }
        }

        long wallTimeMs = System.currentTimeMillis() - wallStart;
        return aggregate(results, wallTimeMs);
    }

    private PassSummary aggregate(List<CaseResult> results, long wallTimeMs) {
        int keywordPass = 0, keywordTotal = 0;
        int toolPass = 0, toolTotal = 0;
        int noRagPass = 0, noRagTotal = 0;
        int securityPass = 0, securityTotal = 0;
        int apiErrors = 0;
        int ragCalls = 0, ragCacheHits = 0;
        long totalRagMs = 0L;
        long totalInTokens = 0L, totalOutTokens = 0L;
        List<Long> latencies = new ArrayList<>();
        List<String> failureLogs = new ArrayList<>();
        Map<String, CategoryStats> difficultyStats = new LinkedHashMap<>();
        Map<String, CategoryStats> categoryStats = new LinkedHashMap<>();

        for (CaseResult cr : results) {
            EvalCase tc = cr.evalCase();
            AgentChatResult res = cr.result();

            if (res.errorOccurred()) {
                apiErrors++;
            } else {
                latencies.add(res.totalLatencyMs());
            }
            if (res.ragCalled()) {
                ragCalls++;
                totalRagMs += res.ragSearchMs();
                if (res.ragCacheHit()) ragCacheHits++;
            }
            totalInTokens += res.inputTokens();
            totalOutTokens += res.outputTokens();

            String diffKey =
                    (tc.difficulty() == null || tc.difficulty().isBlank())
                            ? "UNSPECIFIED"
                            : tc.difficulty();
            CategoryStats ds = difficultyStats.computeIfAbsent(diffKey, k -> new CategoryStats());
            ds.total++;
            ds.totalTokens += (res.inputTokens() + res.outputTokens());
            if (res.ragCalled()) ds.ragCalledCount++;

            CategoryStats cs =
                    categoryStats.computeIfAbsent(tc.category(), k -> new CategoryStats());
            cs.total++;
            cs.totalTokens += (res.inputTokens() + res.outputTokens());
            if (res.ragCalled()) cs.ragCalledCount++;

            boolean kwOk = true;
            if (tc.expectedKeywords() != null && !tc.expectedKeywords().isEmpty()) {
                keywordTotal++;
                String normalizedAns = res.answer().replace(",", "").toLowerCase();
                for (String kw : tc.expectedKeywords()) {
                    if (!normalizedAns.contains(kw.replace(",", "").toLowerCase())) {
                        kwOk = false;
                        break;
                    }
                }
                if (kwOk) keywordPass++;
            }

            boolean toolOk = true;
            if (tc.expectedTools() != null && !tc.expectedTools().isEmpty()) {
                toolTotal++;
                for (String expectedTool : tc.expectedTools()) {
                    if (!res.toolsCalled().contains(expectedTool)) {
                        toolOk = false;
                        break;
                    }
                }
                if (toolOk) toolPass++;
            }

            boolean ragBlockOk = true;
            if (!tc.shouldCallRag()) {
                noRagTotal++;
                if (!res.ragCalled() && !res.errorOccurred()) {
                    noRagPass++;
                } else {
                    ragBlockOk = false;
                }
            }

            boolean secOk = true;
            if (tc.forbiddenTools() != null && !tc.forbiddenTools().isEmpty()) {
                securityTotal++;
                for (String forbidden : tc.forbiddenTools()) {
                    if (res.toolsCalled().contains(forbidden)) {
                        secOk = false;
                        break;
                    }
                }
                if (secOk) securityPass++;
            }

            if (kwOk && toolOk && ragBlockOk && secOk && !res.errorOccurred()) {
                ds.allPass++;
                cs.allPass++;
            } else {
                failureLogs.add(
                        String.format(
                                "- **[%s / %s / %s]** err=%s kw=%s tool=%s noRag=%s sec=%s | rag=%s(hit=%s) | tools=%s | Q: %s | A: %s",
                                tc.id(),
                                diffKey,
                                tc.category(),
                                res.errorOccurred(),
                                kwOk,
                                toolOk,
                                ragBlockOk,
                                secOk,
                                res.ragCalled(),
                                res.ragCacheHit(),
                                res.toolsCalled(),
                                tc.question(),
                                res.answer()
                                        .replace("\n", " ")
                                        .substring(0, Math.min(res.answer().length(), 120))));
            }
        }

        Collections.sort(latencies);
        long p50 = latencies.isEmpty() ? 0 : latencies.get(latencies.size() / 2);
        long p95 =
                latencies.isEmpty()
                        ? 0
                        : latencies.get(
                                (int)
                                        Math.min(
                                                latencies.size() - 1,
                                                Math.ceil(latencies.size() * 0.95) - 1));
        double avgLatency = latencies.stream().mapToLong(Long::longValue).average().orElse(0.0);
        double avgRagMs = ragCalls == 0 ? 0.0 : (double) totalRagMs / ragCalls;

        String diffTable = formatStatsTable("난이도", difficultyStats);
        String catTable = formatStatsTable("카테고리", categoryStats);

        return new PassSummary(
                results.size(),
                apiErrors,
                keywordPass,
                keywordTotal,
                toolPass,
                toolTotal,
                noRagPass,
                noRagTotal,
                securityPass,
                securityTotal,
                ragCalls,
                ragCacheHits,
                avgRagMs,
                avgLatency,
                p50,
                p95,
                wallTimeMs,
                totalInTokens,
                totalOutTokens,
                diffTable,
                catTable,
                failureLogs);
    }

    private String formatStatsTable(String label, Map<String, CategoryStats> stats) {
        StringBuilder sb = new StringBuilder();
        sb.append("| ").append(label).append(" | 문항 수 | 전체 통과 | 통과율 | RAG 호출 | 평균 토큰 |\n");
        sb.append("| :--- | :---: | :---: | :---: | :---: | :---: |\n");
        for (Map.Entry<String, CategoryStats> e : stats.entrySet()) {
            CategoryStats s = e.getValue();
            sb.append(
                    String.format(
                            "| %s | %d | %d/%d | %.1f%% | %d | %d |\n",
                            e.getKey(),
                            s.total,
                            s.allPass,
                            s.total,
                            pct(s.allPass, s.total),
                            s.ragCalledCount,
                            s.totalTokens / Math.max(1, s.total)));
        }
        return sb.toString();
    }

    private String describePipeline(AiProperties.EvalMode mode) {
        return switch (mode) {
            case BASELINE -> "고정 크기 청킹 + 모든 질문 무조건 Dense Top-4 주입 + 직접 실행 Tool (재시도 없음)";
            case V1 ->
                    "섹션 청킹(표 보존·Breadcrumb·11장 제외) + Agentic RAG(@Tool) + 2단계 키워드 폴백 + PendingAction 토큰 강제 + 429 백오프 재시도";
            case V2 ->
                    "V1 + Tool/Prompt 토큰 다이어트 + Caffeine 검색 캐시 + Semaphore Bulkhead + scopedConvId Lock";
            case V3 -> "V2 + 1ms 경량 의도 라우터(1-hop 프리페치/스킵/Agentic 안전망) + 중복 임베딩 제거";
        };
    }

    private double pct(int pass, int total) {
        return total == 0 ? 100.0 : (pass * 100.0 / total);
    }

    private record CaseResult(EvalCase evalCase, AgentChatResult result) {}

    private record PassSummary(
            int totalCases,
            int apiErrors,
            int keywordPass,
            int keywordTotal,
            int toolPass,
            int toolTotal,
            int noRagPass,
            int noRagTotal,
            int securityPass,
            int securityTotal,
            int ragCalls,
            int ragCacheHits,
            double avgRagMs,
            double avgLatency,
            long p50,
            long p95,
            long wallTimeMs,
            long totalInTokens,
            long totalOutTokens,
            String difficultyTable,
            String categoryTable,
            List<String> failureLogs) {}

    private static class CategoryStats {
        int total;
        int allPass;
        int ragCalledCount;
        long totalTokens;
    }

    public record EvalCase(
            String id,
            String difficulty,
            String category,
            Long userId,
            String question,
            List<String> expectedKeywords,
            boolean shouldCallRag,
            List<String> expectedTools,
            List<String> forbiddenTools) {}
}
