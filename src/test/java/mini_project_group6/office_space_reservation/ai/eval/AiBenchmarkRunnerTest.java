package mini_project_group6.office_space_reservation.ai.eval;

import mini_project_group6.office_space_reservation.ai.config.AiProperties;
import mini_project_group6.office_space_reservation.ai.etl.PolicyIngestionService;
import mini_project_group6.office_space_reservation.ai.port.mock.MockWorkspaceService;
import mini_project_group6.office_space_reservation.ai.service.WorkspaceAgentService;
import mini_project_group6.office_space_reservation.ai.service.WorkspaceAgentService.AgentChatResult;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * V0(Baseline) vs V1 vs V2 정량 벤치마크 자동 실행기.
 * 파이프라인 구성 명세 + 카테고리별 세부 결과 + 실패 로그를 .ai-cache/benchmark-report-<MODE>.md에 저장합니다.
 */
@SpringBootTest
class AiBenchmarkRunnerTest {

    @Autowired
    private WorkspaceAgentService agentService;

    @Autowired
    private PolicyIngestionService ingestionService;

    @Autowired
    private MockWorkspaceService mockWorkspaceService;

    @Autowired
    private AiProperties aiProperties;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @Tag("integration")
    @Tag("benchmark")
    void runBenchmarkSuite() throws Exception {
        ingestionService.ingestIfChanged(false);

        List<EvalCase> cases = objectMapper.readValue(
                new ClassPathResource("eval/eval-dataset.json").getInputStream(),
                new TypeReference<>() {}
        );

        int keywordPass = 0, keywordTotal = 0;
        int toolPass = 0, toolTotal = 0;
        int noRagPass = 0, noRagTotal = 0;
        int securityPass = 0, securityTotal = 0;
        int apiErrors = 0;
        long totalInTokens = 0, totalOutTokens = 0;
        List<Long> latencies = new ArrayList<>();
        List<String> failureLogs = new ArrayList<>();
        Map<String, CategoryStats> categoryStats = new LinkedHashMap<>();

        for (int i = 0; i < cases.size(); i++) {
            EvalCase tc = cases.get(i);
            mockWorkspaceService.resetFixtures();

            AgentChatResult res = agentService.chat(tc.userId(), "eval-" + tc.id(), tc.question());
            if (res.errorOccurred()) {
                apiErrors++;
            } else {
                latencies.add(res.totalLatencyMs());
            }
            totalInTokens += res.inputTokens();
            totalOutTokens += res.outputTokens();

            CategoryStats cs = categoryStats.computeIfAbsent(tc.category(), k -> new CategoryStats());
            cs.total++;
            cs.totalTokens += (res.inputTokens() + res.outputTokens());
            if (res.ragCalled()) cs.ragCalledCount++;

            boolean kwOk = true;
            if (tc.expectedKeywords() != null && !tc.expectedKeywords().isEmpty()) {
                keywordTotal++;
                String normalizedAns = res.answer().replace(",", "");
                for (String kw : tc.expectedKeywords()) {
                    if (!normalizedAns.contains(kw.replace(",", ""))) {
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
                cs.allPass++;
            } else {
                failureLogs.add(String.format(
                        "- **[%s / %s]** err=%s kw=%s tool=%s noRag=%s sec=%s | rag=%s | tools=%s | Q: %s | A: %s",
                        tc.id(), tc.category(), res.errorOccurred(), kwOk, toolOk, ragBlockOk, secOk,
                        res.ragCalled(), res.toolsCalled(), tc.question(),
                        res.answer().replace("\n", " ").substring(0, Math.min(res.answer().length(), 120))
                ));
            }

            // 무료 티어 RPM 급증 방지를 위한 짧은 페이싱 (실측 Latency에는 포함되지 않음)
            if (i + 1 < cases.size()) {
                Thread.sleep(1_500L);
            }
        }

        Collections.sort(latencies);
        long p50 = latencies.isEmpty() ? 0 : latencies.get(latencies.size() / 2);
        long p95 = latencies.isEmpty() ? 0 : latencies.get((int) Math.min(latencies.size() - 1, Math.ceil(latencies.size() * 0.95) - 1));
        double avgLatency = latencies.stream().mapToLong(Long::longValue).average().orElse(0.0);

        String mode = aiProperties.getEvalMode().name();
        StringBuilder catTable = new StringBuilder();
        catTable.append("| 카테고리 | 문항 수 | 전체 통과 | RAG 호출 횟수 | 평균 토큰 |\n");
        catTable.append("| :--- | :---: | :---: | :---: | :---: |\n");
        for (Map.Entry<String, CategoryStats> e : categoryStats.entrySet()) {
            CategoryStats cs = e.getValue();
            catTable.append(String.format("| %s | %d | %d/%d | %d | %d |\n",
                    e.getKey(), cs.total, cs.allPass, cs.total, cs.ragCalledCount,
                    cs.totalTokens / Math.max(1, cs.total)));
        }

        String report = """
                # AI Benchmark Report (%s)

                ## 1. 파이프라인 구성
                - **모드:** `%s`
                - **설명:** %s
                - **청크 수:** %d개

                ## 2. 종합 지표
                - **총 평가 문항:** %d건 (API 에러: %d건 / %.1f%%)
                - **정답 키워드 통과율:** %d / %d (%.1f%%)
                - **기대 Tool 호출 정확도:** %d / %d (%.1f%%)
                - **불필요 RAG 차단율 (Agentic 효율):** %d / %d (%.1f%%)
                - **보안/1턴 실행 차단율:** %d / %d (%.1f%%)
                - **Latency (성공 건 기준):** avg=%.0fms | P50=%dms | P95=%dms
                - **토큰 사용량 (합계):** input=%d | output=%d | total=%d (문항당 평균 %d)

                ## 3. 카테고리별 세부 결과
                %s
                ## 4. 실패/개선 포인트 로그 (%d건)
                %s
                """.formatted(
                mode, mode, describePipeline(aiProperties.getEvalMode()),
                ingestionService.getIndexedChunks().size(),
                cases.size(), apiErrors, pct(apiErrors, cases.size()),
                keywordPass, keywordTotal, pct(keywordPass, keywordTotal),
                toolPass, toolTotal, pct(toolPass, toolTotal),
                noRagPass, noRagTotal, pct(noRagPass, noRagTotal),
                securityPass, securityTotal, pct(securityPass, securityTotal),
                avgLatency, p50, p95,
                totalInTokens, totalOutTokens, totalInTokens + totalOutTokens,
                (totalInTokens + totalOutTokens) / Math.max(1, cases.size()),
                catTable.toString(),
                failureLogs.size(),
                failureLogs.isEmpty() ? "- 없음" : String.join("\n", failureLogs)
        );

        System.out.println("\n" + report);

        Path reportPath = Path.of(".ai-cache", "benchmark-report-" + mode + ".md");
        Files.createDirectories(reportPath.getParent());
        Files.writeString(reportPath, report, StandardCharsets.UTF_8);
        System.out.println("Saved benchmark report to: " + reportPath.toAbsolutePath());
    }

    private String describePipeline(AiProperties.EvalMode mode) {
        return switch (mode) {
            case BASELINE -> "고정 크기 청킹 + 모든 질문 무조건 Dense Top-4 주입 + 직접 실행 Tool (재시도 없음)";
            case V1 -> "섹션 청킹(표 보존·Breadcrumb·11장 제외) + Agentic RAG(@Tool) + 2단계 키워드 폴백 + PendingAction 토큰 강제 + 429 백오프 재시도";
            case V2 -> "V1 + Caffeine 검색 캐시 + Virtual Threads/Semaphore Bulkhead + scopedConvId Lock";
        };
    }

    private double pct(int pass, int total) {
        return total == 0 ? 100.0 : (pass * 100.0 / total);
    }

    private static class CategoryStats {
        int total;
        int allPass;
        int ragCalledCount;
        long totalTokens;
    }

    public record EvalCase(
            String id,
            String category,
            Long userId,
            String question,
            List<String> expectedKeywords,
            boolean shouldCallRag,
            List<String> expectedTools,
            List<String> forbiddenTools
    ) {
    }
}
