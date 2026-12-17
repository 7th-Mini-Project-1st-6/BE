package mini_project_group6.office_space_reservation.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import mini_project_group6.office_space_reservation.ai.config.AiProperties;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingItemRequest;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CreateBookingCommand;
import mini_project_group6.office_space_reservation.ai.service.AiServingGuard.GuardPermit;
import mini_project_group6.office_space_reservation.ai.service.AiServingGuard.GuardRejectedException;
import mini_project_group6.office_space_reservation.ai.tool.PendingActionStore;
import mini_project_group6.office_space_reservation.ai.tool.PendingActionStore.ConsumeResult;
import mini_project_group6.office_space_reservation.ai.tool.PendingActionStore.PendingAction;
import org.junit.jupiter.api.Test;

/** V2 서빙 안정성(동시성·연타 409·Bulkhead 429·IDOR 격리) 및 PendingAction 보안 단위 테스트. 외부 API 호출 없이 즉시 실행됩니다. */
class AiServingGuardTest {

    @Test
    void concurrentDuplicateClicksOnSameConversation_returns409ForExtras() throws Exception {
        AiProperties props = new AiProperties();
        props.setMaxConcurrentRequests(10);
        AiServingGuard guard = new AiServingGuard(props);

        int threads = 5;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger acquired = new AtomicInteger();
        AtomicInteger rejected409 = new AtomicInteger();

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(
                        pool.submit(() -> {
                            ready.countDown();
                            start.await();
                            try (GuardPermit ignored = guard.acquire(1L, "chat-room-1")) {
                                acquired.incrementAndGet();
                                Thread.sleep(150);
                            } catch (GuardRejectedException e) {
                                if (e.getHttpStatus() == 409) {
                                    rejected409.incrementAndGet();
                                }
                            }
                            return null;
                        }));
            }
            ready.await();
            start.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        }

        assertThat(acquired.get()).isEqualTo(1);
        assertThat(rejected409.get()).isEqualTo(4);
    }

    @Test
    void guestUserWithNullUserId_usesGuestPrefixAndDoesNotCrash() {
        AiProperties props = new AiProperties();
        props.setMaxConcurrentRequests(5);
        AiServingGuard guard = new AiServingGuard(props);

        try (GuardPermit permit = guard.acquire(null, "room-guest")) {
            assertThat(permit.scopedConvId()).isEqualTo("guest:room-guest");
        }
        assertThat(guard.scopeConversationId(null, " ")).isEqualTo("guest:default");
    }

    @Test
    void differentUsersWithSameConvId_areIsolatedAndDoNotCollide() {
        AiProperties props = new AiProperties();
        props.setMaxConcurrentRequests(5);
        AiServingGuard guard = new AiServingGuard(props);

        try (GuardPermit p1 = guard.acquire(1L, "room-1");
                GuardPermit p2 = guard.acquire(2L, "room-1")) {
            assertThat(p1.scopedConvId()).isEqualTo("1:room-1");
            assertThat(p2.scopedConvId()).isEqualTo("2:room-1");
        }
    }

    @Test
    void bulkheadLimitsMaxConcurrentAiRequests_returns429WhenFull() throws Exception {
        AiProperties props = new AiProperties();
        props.setMaxConcurrentRequests(3);
        AiServingGuard guard = new AiServingGuard(props);

        int threads = 8;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger acquired = new AtomicInteger();
        AtomicInteger rejected429 = new AtomicInteger();

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final long uid = i + 1L;
                futures.add(
                        pool.submit(() -> {
                            ready.countDown();
                            start.await();
                            try (GuardPermit ignored = guard.acquire(uid, "conv-" + uid)) {
                                acquired.incrementAndGet();
                                Thread.sleep(150);
                            } catch (GuardRejectedException e) {
                                if (e.getHttpStatus() == 429) {
                                    rejected429.incrementAndGet();
                                }
                            }
                            return null;
                        }));
            }
            ready.await();
            start.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        }

        assertThat(acquired.get()).isEqualTo(3);
        assertThat(rejected429.get()).isEqualTo(5);
    }

    @Test
    void pendingActionBlocksSameTurnExecution_andAllowsOneTimeConsumeNextTurn() {
        PendingActionStore store = new PendingActionStore();
        CreateBookingCommand cmd =
                new CreateBookingCommand(
                        null,
                        List.of(new BookingItemRequest(201L, 1)),
                        LocalDateTime.now().plusDays(2),
                        LocalDateTime.now().plusDays(2).plusHours(2),
                        20_000);

        PendingAction action =
                store.createBookingAction(1L, "1:conv-a", "req-turn-1", cmd, "summary");

        // 1) 같은 턴(req-turn-1)에서 즉시 확정 시도 -> 차단
        ConsumeResult sameTurn = store.consume(action.token(), 1L, "1:conv-a", "req-turn-1");
        assertThat(sameTurn.valid()).isFalse();
        assertThat(sameTurn.errorCode()).isEqualTo("SAME_TURN_BLOCKED");

        // 2) 타인(userId=2) 또는 비로그인 게스트(userId=null)가 토큰 탈취 시도 -> 차단
        ConsumeResult otherUser = store.consume(action.token(), 2L, "1:conv-a", "req-turn-2");
        assertThat(otherUser.valid()).isFalse();
        assertThat(otherUser.errorCode()).isEqualTo("FORBIDDEN");

        ConsumeResult guestUser = store.consume(action.token(), null, "1:conv-a", "req-turn-2");
        assertThat(guestUser.valid()).isFalse();
        assertThat(guestUser.errorCode()).isEqualTo("FORBIDDEN");

        // 3) 다음 턴(req-turn-2)에서 본인 정상 확정 -> 성공
        ConsumeResult nextTurn = store.consume(action.token(), 1L, "1:conv-a", "req-turn-2");
        assertThat(nextTurn.valid()).isTrue();
        assertThat(nextTurn.action().bookingCommand().idempotencyKey()).isEqualTo(action.token());

        // 4) 동일 토큰 재사용(중복 실행) 시도 -> 차단
        ConsumeResult replay = store.consume(action.token(), 1L, "1:conv-a", "req-turn-3");
        assertThat(replay.valid()).isFalse();
        assertThat(replay.errorCode()).isEqualTo("ACTION_EXPIRED");
    }
}
