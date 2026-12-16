package mini_project_group6.office_space_reservation.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;

class ConversationMemoryStoreTest {

    @Test
    void keepsLatestEightTurns_andIsolatesUsers() {
        ConversationMemoryStore store = new ConversationMemoryStore();

        for (int i = 1; i <= 10; i++) {
            store.appendTurn("1:conv-a", "질문 " + i, "답변 " + i);
        }
        store.appendTurn("2:conv-a", "유저2 질문", "유저2 답변");

        List<Message> user1History = store.getHistory("1:conv-a");
        List<Message> user2History = store.getHistory("2:conv-a");

        // 최근 8턴 = 16메시지만 유지 (1, 2번 턴은 제거되고 3번 턴부터 남아야 함)
        assertThat(user1History).hasSize(16);
        assertThat(user1History.get(0).getText()).isEqualTo("질문 3");
        assertThat(user1History.get(15).getText()).isEqualTo("답변 10");

        // 동일 convId라도 userId 네임스페이스로 완전 격리
        assertThat(user2History).hasSize(2);
        assertThat(user2History.get(0).getText()).isEqualTo("유저2 질문");

        store.clear("1:conv-a");
        assertThat(store.getHistory("1:conv-a")).isEmpty();
        assertThat(store.getHistory("2:conv-a")).hasSize(2);
    }
}
