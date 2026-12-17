package mini_project_group6.office_space_reservation.ai.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.ReentrantLock;
import mini_project_group6.office_space_reservation.ai.config.AiProperties;
import org.springframework.stereotype.Component;

/**
 * V2 서빙 안정성 가드: 1) AI 전용 Semaphore Bulkhead (동시 LLM 호출 상한 제어 -> 일반 API 스레드 보호) 2)
 * userId:conversationId 네임스페이스 격리 (IDOR 차단) 3) scopedConvId ReentrantLock.tryLock() (동일 채팅방 연타 시
 * 409 Conflict 즉시 차단)
 */
@Component
public class AiServingGuard {

    private final Semaphore bulkhead;
    private final Cache<String, ReentrantLock> conversationLocks =
            Caffeine.newBuilder()
                    .expireAfterAccess(Duration.ofMinutes(10))
                    .maximumSize(10_000)
                    .build();

    public AiServingGuard(AiProperties aiProperties) {
        int maxConcurrent = Math.max(1, aiProperties.getMaxConcurrentRequests());
        this.bulkhead = new Semaphore(maxConcurrent);
    }

    public String scopeConversationId(Long userId, String conversationId) {
        String safeConv =
                (conversationId == null || conversationId.isBlank())
                        ? "default"
                        : conversationId.trim();
        String userScope = (userId != null) ? String.valueOf(userId) : "guest";
        return userScope + ":" + safeConv;
    }

    public GuardPermit acquire(Long userId, String conversationId) {
        String scopedConvId = scopeConversationId(userId, conversationId);
        ReentrantLock convLock = conversationLocks.get(scopedConvId, k -> new ReentrantLock());

        if (!convLock.tryLock()) {
            throw new GuardRejectedException(
                    409, "CONCURRENT_CONVERSATION", "이전 요청을 처리 중입니다. 잠시 후 다시 시도해 주세요.");
        }

        if (!bulkhead.tryAcquire()) {
            convLock.unlock();
            throw new GuardRejectedException(
                    429, "AI_CAPACITY_EXCEEDED", "현재 AI 요청이 많아 잠시 후 다시 시도해 주세요.");
        }

        return new GuardPermit(scopedConvId, convLock, bulkhead);
    }

    public static final class GuardPermit implements AutoCloseable {
        private final String scopedConvId;
        private final ReentrantLock convLock;
        private final Semaphore bulkhead;
        private boolean closed = false;

        private GuardPermit(String scopedConvId, ReentrantLock convLock, Semaphore bulkhead) {
            this.scopedConvId = scopedConvId;
            this.convLock = convLock;
            this.bulkhead = bulkhead;
        }

        public String scopedConvId() {
            return scopedConvId;
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                bulkhead.release();
                convLock.unlock();
            }
        }
    }

    public static class GuardRejectedException extends RuntimeException {
        private final int httpStatus;
        private final String errorCode;

        public GuardRejectedException(int httpStatus, String errorCode, String message) {
            super(message);
            this.httpStatus = httpStatus;
            this.errorCode = errorCode;
        }

        public int getHttpStatus() {
            return httpStatus;
        }

        public String getErrorCode() {
            return errorCode;
        }
    }
}
