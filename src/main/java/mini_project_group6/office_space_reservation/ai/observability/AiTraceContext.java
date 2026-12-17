package mini_project_group6.office_space_reservation.ai.observability;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;

/**
 * 요청 단위로 RAG / Tool / LLM 구간 지연시간과 메트릭을 수집해 구조화 로그로 출력합니다. V0 vs V1 vs V2 벤치마킹 시 원인 진단 및 정량 비교 지표로
 * 사용됩니다.
 */
@Slf4j
@Getter
public class AiTraceContext implements AutoCloseable {

    private final String requestId;
    private final Long userId;
    private final String conversationId;
    private final long startedAtMs;

    private final List<String> toolsCalled = Collections.synchronizedList(new ArrayList<>());
    private long ragSearchMs = 0L;
    private boolean ragCalled = false;
    private boolean ragCacheHit = false;
    private boolean ragFallbackUsed = false;
    private final List<String> retrievedSections = Collections.synchronizedList(new ArrayList<>());

    private long llmMs = 0L;
    private int inputTokens = 0;
    private int outputTokens = 0;
    private String status = "OK";
    private volatile PreparedActionEvent preparedAction;
    private volatile Consumer<StatusEvent> statusListener;

    public record PreparedActionEvent(
            String confirmationToken, String actionType, String summary, String instruction) {}

    public record StatusEvent(String stage, String tool, String message) {}

    public void setStatusListener(Consumer<StatusEvent> statusListener) {
        this.statusListener = statusListener;
    }

    public void emitStatus(String stage, String tool, String message) {
        Consumer<StatusEvent> listener = this.statusListener;
        if (listener != null) {
            listener.accept(new StatusEvent(stage, tool, message));
        }
    }

    public void recordPreparedAction(
            String token, String actionType, String summary, String instruction) {
        this.preparedAction = new PreparedActionEvent(token, actionType, summary, instruction);
    }

    private AiTraceContext(Long userId, String conversationId) {
        this.requestId = UUID.randomUUID().toString().substring(0, 8);
        this.userId = userId;
        this.conversationId = conversationId;
        this.startedAtMs = System.currentTimeMillis();
        MDC.put("requestId", this.requestId);
        MDC.put("userId", userId != null ? String.valueOf(userId) : "guest");
    }

    public static AiTraceContext start(Long userId, String conversationId) {
        return new AiTraceContext(userId, conversationId);
    }

    public void recordRagSearch(
            String query,
            String category,
            boolean cacheHit,
            boolean fallbackUsed,
            long elapsedMs,
            List<String> sections) {
        this.ragCalled = true;
        this.ragCacheHit = this.ragCacheHit || cacheHit;
        this.ragFallbackUsed = this.ragFallbackUsed || fallbackUsed;
        this.ragSearchMs += elapsedMs;
        this.retrievedSections.addAll(sections);
        log.info(
                "[RAG_SEARCH] requestId={} query=\"{}\" category={} cacheHit={} fallback={} elapsedMs={} sections={}",
                requestId,
                query,
                category,
                cacheHit,
                fallbackUsed,
                elapsedMs,
                sections);
    }

    public void recordToolExec(String toolName, long elapsedMs, boolean success, String errorCode) {
        this.toolsCalled.add(toolName);
        log.info(
                "[TOOL_EXEC] requestId={} tool={} elapsedMs={} success={} errorCode={}",
                requestId,
                toolName,
                elapsedMs,
                success,
                errorCode);
    }

    public void recordLlmCall(long elapsedMs, int inTokens, int outTokens) {
        this.llmMs += elapsedMs;
        this.inputTokens += inTokens;
        this.outputTokens += outTokens;
        log.info(
                "[LLM_CALL] requestId={} llmMs={} inputTokens={} outputTokens={}",
                requestId,
                elapsedMs,
                inTokens,
                outTokens);
    }

    public void markError(String errorStatus) {
        this.status = errorStatus;
    }

    public long totalLatencyMs() {
        return System.currentTimeMillis() - startedAtMs;
    }

    @Override
    public void close() {
        log.info(
                "[AGENT_SUMMARY] requestId={} userId={} convId={} status={} totalMs={} ragCalled={} ragCacheHit={} ragFallback={} ragMs={} llmMs={} tools={} totalTokens={}",
                requestId,
                userId,
                conversationId,
                status,
                totalLatencyMs(),
                ragCalled,
                ragCacheHit,
                ragFallbackUsed,
                ragSearchMs,
                llmMs,
                toolsCalled,
                inputTokens + outputTokens);
        MDC.remove("requestId");
        MDC.remove("userId");
    }
}
