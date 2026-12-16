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
 * 멀티턴 대화 기억 저장소 (Caffeine 기반, TTL 30분, 세션당 최근 8턴 = 16메시지 슬라이딩 윈도우). - 항상 userId:conversationId
 * 네임스페이스 키를 사용해 타인 대화 접근(IDOR)을 원천 차단합니다. - USER/ASSISTANT 최종 텍스트만 보관해 Tool 중간 메시지로 인한 윈도우 소실 및
 * Gemini 400 순서 꼬임을 방지합니다.
 */
@Component
public class ConversationMemoryStore {

    private static final int MAX_MESSAGES = 16; // 최근 8턴 (USER + ASSISTANT)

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
        Deque<Message> deque = sessions.get(scopedConvId, k -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addLast(new UserMessage(userText));
            deque.addLast(new AssistantMessage(assistantText));
            while (deque.size() > MAX_MESSAGES) {
                deque.removeFirst();
            }
        }
    }

    public void clear(String scopedConvId) {
        sessions.invalidate(scopedConvId);
    }
}
