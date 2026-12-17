package mini_project_group6.office_space_reservation.ai.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

/**
 * 멀티턴 대화 기억 저장소 (Caffeine 기반, TTL 30분, 턴 수 + 글자 수 이중 예산 제한). - 최근 8턴(16메시지) 및 세션당 총 2,500자 예산 내에서만
 * 보관해 입력 토큰 폭증을 방지합니다. - 개별 답변이 600자를 넘으면 요약 트림해 저장하고, 예산 초과 시 항상 USER+ASSISTANT 턴 단위로 삭제해 메시지 순서를
 * 보존합니다.
 */
@Component
public class ConversationMemoryStore {

    private static final int MAX_MESSAGES = 16; // 최대 8턴 (USER + ASSISTANT)
    private static final int MAX_TOTAL_CHARS = 2_500; // 세션당 최대 글자 수 예산
    private static final int MAX_MESSAGE_CHARS = 600; // 개별 메시지 저장 상한

    private final Cache<String, Deque<Message>> sessions =
            Caffeine.newBuilder()
                    .expireAfterAccess(Duration.ofMinutes(30))
                    .maximumSize(2_000)
                    .build();

    public List<Message> getHistory(String scopedConvId) {
        Deque<Message> deque = sessions.getIfPresent(scopedConvId);
        if (deque == null) {
            return List.of();
        }
        synchronized (deque) {
            return new ArrayList<>(deque);
        }
    }

    public void appendTurn(String scopedConvId, String userText, String assistantText) {
        if (userText == null
                || userText.isBlank()
                || assistantText == null
                || assistantText.isBlank()) {
            return;
        }
        String trimmedUser = truncate(userText.trim(), MAX_MESSAGE_CHARS);
        String trimmedAssistant = truncate(assistantText.trim(), MAX_MESSAGE_CHARS);

        Deque<Message> deque = sessions.get(scopedConvId, k -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addLast(new UserMessage(trimmedUser));
            deque.addLast(new AssistantMessage(trimmedAssistant));

            // 1) 최대 턴 수 제한 (항상 USER+ASSISTANT 쌍으로 제거)
            while (deque.size() > MAX_MESSAGES) {
                removeOldestTurn(deque);
            }

            // 2) 글자 수 예산 제한 (최신 1턴은 최소 보장, 초과 시 오래된 턴부터 제거)
            while (deque.size() > 2 && totalChars(deque) > MAX_TOTAL_CHARS) {
                removeOldestTurn(deque);
            }
        }
    }

    public void clear(String scopedConvId) {
        sessions.invalidate(scopedConvId);
    }

    private void removeOldestTurn(Deque<Message> deque) {
        if (!deque.isEmpty()) deque.removeFirst();
        if (!deque.isEmpty()) deque.removeFirst();
    }

    private int totalChars(Deque<Message> deque) {
        int sum = 0;
        for (Message m : deque) {
            if (m.getText() != null) {
                sum += m.getText().length();
            }
        }
        return sum;
    }

    private String truncate(String text, int maxLen) {
        if (text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen) + "...";
    }
}
