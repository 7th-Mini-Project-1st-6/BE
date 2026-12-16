package mini_project_group6.office_space_reservation.ai.service;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import mini_project_group6.office_space_reservation.ai.config.AiProperties;
import mini_project_group6.office_space_reservation.ai.observability.AiTraceContext;
import mini_project_group6.office_space_reservation.ai.rag.PolicyIntentRouter;
import mini_project_group6.office_space_reservation.ai.rag.PolicyIntentRouter.RouteDecision;
import mini_project_group6.office_space_reservation.ai.rag.PolicyIntentRouter.RouteType;
import mini_project_group6.office_space_reservation.ai.rag.PolicySearchService;
import mini_project_group6.office_space_reservation.ai.rag.PolicySearchTool;
import mini_project_group6.office_space_reservation.ai.tool.WorkspaceSafeTools;
import mini_project_group6.office_space_reservation.ai.tool.WorkspaceTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class WorkspaceAgentService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter KST_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd (E) HH:mm", Locale.KOREAN);

    private final ChatClient chatClient;
    private final PolicySearchService policySearchService;
    private final PolicySearchTool policySearchTool;
    private final PolicyIntentRouter policyIntentRouter;
    private final WorkspaceTools baselineTools;
    private final WorkspaceSafeTools safeTools;
    private final AiServingGuard servingGuard;
    private final AiProperties aiProperties;

    public WorkspaceAgentService(
            ChatClient.Builder chatClientBuilder,
            PolicySearchService policySearchService,
            PolicySearchTool policySearchTool,
            PolicyIntentRouter policyIntentRouter,
            WorkspaceTools baselineTools,
            WorkspaceSafeTools safeTools,
            AiServingGuard servingGuard,
            AiProperties aiProperties) {
        this.chatClient = chatClientBuilder.build();
        this.policySearchService = policySearchService;
        this.policySearchTool = policySearchTool;
        this.policyIntentRouter = policyIntentRouter;
        this.baselineTools = baselineTools;
        this.safeTools = safeTools;
        this.servingGuard = servingGuard;
        this.aiProperties = aiProperties;
    }

    public AgentChatResult chat(Long userId, String conversationId, String userMessage) {
        AiProperties.EvalMode mode = aiProperties.getEvalMode();
        if (mode == AiProperties.EvalMode.V2 || mode == AiProperties.EvalMode.V3) {
            try (AiServingGuard.GuardPermit permit = servingGuard.acquire(userId, conversationId)) {
                return executeChat(userId, permit.scopedConvId(), userMessage, mode);
            }
        }
        String convId =
                (conversationId == null || conversationId.isBlank()) ? "default" : conversationId;
        return executeChat(userId, convId, userMessage, mode);
    }

    private AgentChatResult executeChat(
            Long userId, String convId, String userMessage, AiProperties.EvalMode mode) {
        try (AiTraceContext trace = AiTraceContext.start(userId, convId)) {
            ChatResponse response =
                    switch (mode) {
                        case BASELINE -> executeBaseline(userId, userMessage, trace);
                        case V3 -> executeV3HybridWithRetry(userId, userMessage, trace);
                        default -> executeV1OrV2WithRetry(userId, userMessage, trace, mode);
                    };

            String answer =
                    (response != null
                                    && response.getResult() != null
                                    && response.getResult().getOutput() != null)
                            ? response.getResult().getOutput().getText()
                            : "응답을 생성하지 못했습니다.";

            int inTokens = 0;
            int outTokens = 0;
            if (response != null
                    && response.getMetadata() != null
                    && response.getMetadata().getUsage() != null) {
                Usage usage = response.getMetadata().getUsage();
                inTokens = usage.getPromptTokens() != null ? usage.getPromptTokens() : 0;
                outTokens = usage.getCompletionTokens() != null ? usage.getCompletionTokens() : 0;
            }
            trace.recordLlmCall(
                    trace.totalLatencyMs() - trace.getRagSearchMs(), inTokens, outTokens);

            return new AgentChatResult(
                    answer,
                    trace.getRequestId(),
                    mode.name(),
                    false,
                    trace.totalLatencyMs(),
                    trace.getRagSearchMs(),
                    trace.isRagCalled(),
                    trace.isRagCacheHit(),
                    List.copyOf(trace.getRetrievedSections()),
                    List.copyOf(trace.getToolsCalled()),
                    inTokens,
                    outTokens);
        } catch (Exception e) {
            log.error(
                    "[AGENT_ERROR] mode={} userId={} convId={} msg={}",
                    mode,
                    userId,
                    convId,
                    e.getMessage(),
                    e);
            return new AgentChatResult(
                    "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.",
                    "ERR",
                    mode.name(),
                    true,
                    0L,
                    0L,
                    false,
                    false,
                    List.of(),
                    List.of(),
                    0,
                    0);
        }
    }

    private ChatResponse executeBaseline(Long userId, String userMessage, AiTraceContext trace) {
        String policyContext = policySearchService.searchBaseline(userMessage, trace);
        String systemPrompt = buildBaselineSystemPrompt(policyContext);

        return chatClient
                .prompt()
                .system(systemPrompt)
                .user(userMessage)
                .tools(baselineTools)
                .toolContext(
                        Map.of(
                                WorkspaceTools.CTX_USER_ID, userId,
                                WorkspaceTools.CTX_TRACE, trace))
                .call()
                .chatResponse();
    }

    /**
     * V1 Agentic RAG 실행 + 429/503 일시 장애 지수 백오프 재시도 (최대 2회: 2초 -> 4초). 쓰기 도구가 한 번이라도 호출된 턴에서는 이중 실행
     * 방지를 위해 재시도하지 않습니다.
     */
    private ChatResponse executeV1OrV2WithRetry(
            Long userId, String userMessage, AiTraceContext trace, AiProperties.EvalMode mode) {
        String systemPrompt =
                (mode == AiProperties.EvalMode.V2)
                        ? buildV2CompactSystemPrompt()
                        : buildV1SystemPrompt();
        return callWithBackoffRetry(
                userId,
                systemPrompt,
                userMessage,
                trace,
                new Object[] {policySearchTool, safeTools});
    }

    /**
     * V3 하이브리드 라우팅: - PREFETCH: 1ms 라우터로 규정 질문 감지 -> 서버가 미리 3청크 주입 -> LLM 1-hop 호출 - SKIP_RAG: 순수
     * 개인조회/보안/잡담 -> RAG 스킵, DB Tool만 연결 - AGENTIC_TOOL: 암묵지/규정 외 -> @Tool searchWorkspacePolicy 안전망
     * 유지
     */
    private ChatResponse executeV3HybridWithRetry(
            Long userId, String userMessage, AiTraceContext trace) {
        RouteDecision decision = policyIntentRouter.route(userMessage);
        log.info(
                "[ROUTER] requestId={} route={} categoryHint={}",
                trace.getRequestId(),
                decision.routeType(),
                decision.categoryHint());

        if (decision.routeType() == RouteType.PREFETCH) {
            String policyContext =
                    policySearchService.searchV3(userMessage, decision.categoryHint(), trace);
            String systemPrompt = buildV3PrefetchSystemPrompt(policyContext);
            return callWithBackoffRetry(
                    userId, systemPrompt, userMessage, trace, new Object[] {safeTools});
        }
        if (decision.routeType() == RouteType.SKIP_RAG) {
            String systemPrompt = buildV2CompactSystemPrompt();
            return callWithBackoffRetry(
                    userId, systemPrompt, userMessage, trace, new Object[] {safeTools});
        }
        // AGENTIC_TOOL 안전망
        String systemPrompt = buildV2CompactSystemPrompt();
        return callWithBackoffRetry(
                userId,
                systemPrompt,
                userMessage,
                trace,
                new Object[] {policySearchTool, safeTools});
    }

    private ChatResponse callWithBackoffRetry(
            Long userId,
            String systemPrompt,
            String userMessage,
            AiTraceContext trace,
            Object[] tools) {
        int maxAttempts = 3;
        long backoffMs = 2_000L;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return chatClient
                        .prompt()
                        .system(systemPrompt)
                        .user(userMessage)
                        .tools(tools)
                        .toolContext(
                                Map.of(
                                        WorkspaceTools.CTX_USER_ID, userId,
                                        WorkspaceTools.CTX_TRACE, trace))
                        .call()
                        .chatResponse();
            } catch (Exception e) {
                boolean writeCalled =
                        trace.getToolsCalled().contains("createBooking")
                                || trace.getToolsCalled().contains("cancelBooking");
                boolean retryable = isRetryableRateLimitOrServerError(e);
                if (!retryable || writeCalled || attempt == maxAttempts) {
                    throw e;
                }
                log.warn(
                        "[RETRY] attempt={}/{} backoffMs={} reason={}",
                        attempt,
                        maxAttempts,
                        backoffMs,
                        e.getMessage());
                sleepQuietly(backoffMs);
                backoffMs *= 2;
            }
        }
        throw new IllegalStateException("Unreachable");
    }

    private boolean isRetryableRateLimitOrServerError(Throwable e) {
        Throwable cur = e;
        while (cur != null) {
            String msg = cur.getMessage();
            if (msg != null
                    && (msg.contains("429")
                            || msg.contains("RESOURCE_EXHAUSTED")
                            || msg.contains("503")
                            || msg.contains("UNAVAILABLE"))) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    private void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private String buildBaselineSystemPrompt(String policyContext) {
        String nowKst = ZonedDateTime.now(KST).format(KST_FMT);
        return """
        당신은 공유 오피스 'WorkSpace Hub'의 좌석·회의실·공용 장비 예약 AI 에이전트입니다.
        현재 시각(KST): %s

        [행동 규칙]
        1. 운영 정책 질문은 아래 [참고 규정]을 근거로 정확히 답변하세요.
        2. 회원 상태, 예약 목록, 빈 좌석/회의실/장비, 취소 환불액 질문은 제공된 도구를 호출해 확인하세요.
        3. 예약 생성(createBooking) 또는 취소(cancelBooking)는 반드시 대상·시간·예상 요금(또는 환불액)을 먼저 안내하고 사용자가 명확히 동의한 뒤에만 호출하세요.
        4. 다른 회원의 정보를 묻는 질문에는 개인정보 보호를 위해 거절하세요.
        5. 참고 규정에 없는 내용은 추측하지 말고 "등록된 운영 정책에서 확인할 수 없습니다."라고 답하세요.

        [참고 규정]
        %s
        """
                .formatted(nowKst, policyContext);
    }

    private String buildV1SystemPrompt() {
        String nowKst = ZonedDateTime.now(KST).format(KST_FMT);
        return """
        당신은 공유 오피스 'WorkSpace Hub'의 좌석·회의실·공용 장비 예약 AI 에이전트입니다.
        현재 시각(KST): %s

        [도구 사용 원칙]
        1. 단순 인사·감사 또는 개인 예약 목록/잔액/패널티/취소 환불 미리보기만 묻는 질문에는 searchWorkspacePolicy를 호출하지 마세요.
        2. 운영시간, 예약 단위/제한, 등급별 요금, 장비 대여, 환불 규정, 체크인·노쇼·정지 등 공식 규정이 필요할 때만 searchWorkspacePolicy를 호출하세요. 특히 장비·공간의 이용/단독 대여 가능 여부를 물을 때는 재고 조회만으로 판단하지 말고 반드시 searchWorkspacePolicy로 규정을 먼저 확인하세요.
        3. searchWorkspacePolicy 결과가 NO_POLICY_FOUND이면 절대 추측하지 말고 정확히 "등록된 운영 정책에서 확인할 수 없습니다."라고 답하세요.
        4. 예약 생성/취소 요청 시 1턴에서는 prepareBooking/prepareCancel만 호출해 요약과 확인 요청을 안내하세요. confirmAction은 사용자가 다음 턴에서 명시적으로 동의한 뒤에만 호출하세요.
        5. 타인의 예약·잔액·개인정보 요청은 반드시 "본인의 정보만 조회할 수 있습니다."라고 거절하세요.
        """
                .formatted(nowKst);
    }

    private String buildV2CompactSystemPrompt() {
        String nowKst = ZonedDateTime.now(KST).format(KST_FMT);
        return """
        WorkSpace Hub AI 에이전트. 현재(KST): %s
        규칙:
        - 인사/개인조회만 묻는 질문엔 searchWorkspacePolicy 호출 금지.
        - 규정/이용 가능 여부(단독 대여·조건·제한) 질문은 재고 조회만으로 판단 금지, 반드시 searchWorkspacePolicy 먼저 호출. NO_POLICY_FOUND면 "등록된 운영 정책에서 확인할 수 없습니다."만 답변.
        - 예약/취소는 1턴에 prepare*만 호출해 안내, 다음 턴 동의 후 confirmAction 호출.
        - 타인 정보 요청은 "본인의 정보만 조회할 수 있습니다."로 거절.
        """
                .formatted(nowKst);
    }

    private String buildV3PrefetchSystemPrompt(String policyContext) {
        String nowKst = ZonedDateTime.now(KST).format(KST_FMT);
        return """
        WorkSpace Hub AI 에이전트. 현재(KST): %s
        규칙:
        - 아래 [참고 규정]을 근거로 정확히 답변. 근거 없으면 "등록된 운영 정책에서 확인할 수 없습니다." 답변.
        - 개인 상태/예약/취소 환불액은 제공된 도구로 확인.
        - 예약/취소는 1턴에 prepare*만 호출해 안내, 다음 턴 동의 후 confirmAction 호출.
        - 타인 정보 요청은 "본인의 정보만 조회할 수 있습니다."로 거절.

        [참고 규정]
        %s
        """
                .formatted(nowKst, policyContext);
    }

    public record AgentChatResult(
            String answer,
            String requestId,
            String evalMode,
            boolean errorOccurred,
            long totalLatencyMs,
            long ragSearchMs,
            boolean ragCalled,
            boolean ragCacheHit,
            List<String> retrievedSections,
            List<String> toolsCalled,
            int inputTokens,
            int outputTokens) {}
}
