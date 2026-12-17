package mini_project_group6.office_space_reservation.ai.tool;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.UUID;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CreateBookingCommand;
import org.springframework.stereotype.Component;

/**
 * 2단계 확인(Human-in-the-Loop)용 1회성 PendingAction 토큰 저장소 (TTL 5분). - createdRequestId를 함께 저장해 동일 턴(1턴)
 * 내에서 LLM이 스스로 confirmAction을 호출하는 우회를 코드 레벨에서 원천 차단합니다.
 */
@Component
public class PendingActionStore {

    public enum ActionType {
        CREATE_RESERVATION,
        CANCEL_RESERVATION
    }

    public record PendingAction(
            String token,
            Long userId,
            String conversationId,
            String createdRequestId,
            ActionType actionType,
            CreateBookingCommand bookingCommand,
            Long cancelBookingId,
            String summary) {}

    private final Cache<String, PendingAction> store =
            Caffeine.newBuilder()
                    .expireAfterWrite(Duration.ofMinutes(5))
                    .maximumSize(1_000)
                    .build();

    public PendingAction createBookingAction(
            Long userId,
            String conversationId,
            String requestId,
            CreateBookingCommand command,
            String summary) {
        String token = "tok_" + UUID.randomUUID().toString().substring(0, 8);
        CreateBookingCommand withIdem =
                new CreateBookingCommand(
                        token,
                        command.items(),
                        command.startAt(),
                        command.endAt(),
                        command.expectedAmount());
        PendingAction action =
                new PendingAction(
                        token,
                        userId,
                        conversationId,
                        requestId,
                        ActionType.CREATE_RESERVATION,
                        withIdem,
                        null,
                        summary);
        store.put(token, action);
        return action;
    }

    public PendingAction createCancelAction(
            Long userId, String conversationId, String requestId, Long bookingId, String summary) {
        String token = "tok_" + UUID.randomUUID().toString().substring(0, 8);
        PendingAction action =
                new PendingAction(
                        token,
                        userId,
                        conversationId,
                        requestId,
                        ActionType.CANCEL_RESERVATION,
                        null,
                        bookingId,
                        summary);
        store.put(token, action);
        return action;
    }

    /** 1회성 소비(CAS). 소유자·대화방·동일 턴 차단 검증을 모두 통과해야만 토큰을 꺼내고 삭제합니다. */
    public ConsumeResult consume(
            String token, Long userId, String conversationId, String currentRequestId) {
        if (userId == null) {
            return ConsumeResult.fail("FORBIDDEN", "로그인이 필요한 기능입니다. 로그인 후 이용해 주세요.");
        }
        if (token == null || token.isBlank()) {
            return ConsumeResult.fail("ACTION_EXPIRED", "확인 토큰이 비어 있습니다.");
        }
        PendingAction existing = store.getIfPresent(token);
        if (existing == null) {
            return ConsumeResult.fail("ACTION_EXPIRED", "확인 토큰이 만료되었거나 존재하지 않습니다. 다시 요청해 주세요.");
        }
        if (!existing.userId().equals(userId)
                || !existing.conversationId().equals(conversationId)) {
            return ConsumeResult.fail("FORBIDDEN", "본인의 대화에서 발급된 토큰만 실행할 수 있습니다.");
        }
        if (existing.createdRequestId().equals(currentRequestId)) {
            return ConsumeResult.fail(
                    "SAME_TURN_BLOCKED",
                    "보안 정책상 같은 턴에서 즉시 확정할 수 없습니다. 먼저 사용자에게 내용을 안내하고 다음 턴에서 동의를 받으세요.");
        }
        // 원자적 1회성 소비
        PendingAction removed = store.asMap().remove(token);
        if (removed == null) {
            return ConsumeResult.fail("ACTION_EXPIRED", "이미 처리되었거나 만료된 요청입니다.");
        }
        return ConsumeResult.ok(removed);
    }

    public record ConsumeResult(
            boolean valid, PendingAction action, String errorCode, String message) {
        static ConsumeResult ok(PendingAction action) {
            return new ConsumeResult(true, action, null, null);
        }

        static ConsumeResult fail(String code, String msg) {
            return new ConsumeResult(false, null, code, msg);
        }
    }
}
