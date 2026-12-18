package mini_project_group6.office_space_reservation.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mini_project_group6.office_space_reservation.ai.controller.CurrentUserResolver;
import mini_project_group6.office_space_reservation.ai.observability.AiTraceContext;
import mini_project_group6.office_space_reservation.ai.observability.AiTraceContext.PreparedActionEvent;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.AvailableResourceDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingItemRequest;
import mini_project_group6.office_space_reservation.ai.port.mock.MockWorkspaceService;
import mini_project_group6.office_space_reservation.ai.tool.WorkspaceSafeTools.ActionErrorDto;
import mini_project_group6.office_space_reservation.ai.tool.WorkspaceSafeTools.ConfirmActionResponse;
import mini_project_group6.office_space_reservation.ai.tool.WorkspaceSafeTools.PreparedActionDto;
import mini_project_group6.office_space_reservation.auth.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import tools.jackson.databind.ObjectMapper;

/** 프론트엔드 AI 계약(SSE action_required, confirmDirect, 한국어 요약, 게스트 처리, 에러코드) 단위 테스트. */
class AiFrontendContractTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private MockWorkspaceService mockWorkspace;
    private PendingActionStore pendingActionStore;
    private WorkspaceSafeTools safeTools;
    private CurrentUserResolver currentUserResolver;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        mockWorkspace = new MockWorkspaceService();
        pendingActionStore = new PendingActionStore();
        safeTools =
                new WorkspaceSafeTools(
                        mockWorkspace,
                        mockWorkspace,
                        mockWorkspace,
                        mockWorkspace,
                        pendingActionStore);
        currentUserResolver = new CurrentUserResolver();
        objectMapper = new ObjectMapper();
    }

    @Test
    void prepareBooking_emitsCreateBookingWithInstructionAndKoreanSummary() {
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);
        String startAt = targetDate + "T14:00";
        String endAt = targetDate + "T16:00";

        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-1")) {
            ToolContext ctx = toolContext(1L, trace);
            Object raw =
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(201L, 1)), startAt, endAt, ctx);

            assertThat(raw).isInstanceOf(PreparedActionDto.class);
            PreparedActionDto dto = (PreparedActionDto) raw;
            assertThat(dto.confirmationToken()).startsWith("tok_");
            assertThat(dto.actionType()).isEqualTo("CREATE_BOOKING");
            assertThat(dto.instruction()).isEqualTo("내용이 맞으면 [예약 확정]을 눌러 주세요.");
            assertThat(dto.summary())
                    .contains("6인실 A")
                    .contains("14:00~16:00")
                    .contains("20,000원")
                    .doesNotContain("BookingItemRequest");

            PreparedActionEvent event = trace.getPreparedAction();
            assertThat(event).isNotNull();
            assertThat(event.confirmationToken()).isEqualTo(dto.confirmationToken());
            assertThat(event.actionType()).isEqualTo("CREATE_BOOKING");
            assertThat(event.summary()).isEqualTo(dto.summary());
            assertThat(event.instruction()).isEqualTo("내용이 맞으면 [예약 확정]을 눌러 주세요.");
        }
    }

    @Test
    void prepareBooking_fallsBackGracefullyWhenResourceNotFound() {
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);
        String startAt = targetDate + "T10:00";
        String endAt = targetDate + "T11:00";

        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-fallback")) {
            ToolContext ctx = toolContext(1L, trace);
            PreparedActionDto dto =
                    (PreparedActionDto)
                            safeTools.prepareBooking(
                                    List.of(new BookingItemRequest(999L, 1)), startAt, endAt, ctx);

            assertThat(dto.summary())
                    .contains("자원 #999")
                    .contains("10:00~11:00")
                    .doesNotContain("BookingItemRequest");
        }
    }

    @Test
    void prepareBooking_validatesBookingTimeRulesFailFast() {
        LocalDate tomorrow = LocalDate.now(KST).plusDays(1);
        LocalDate yesterday = LocalDate.now(KST).minusDays(1);

        // 1) 이미 지난/시작한 시간 차단
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:time-past")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(201L, 1)),
                            yesterday + "T14:00",
                            yesterday + "T16:00",
                            toolContext(1L, trace));
            assertInvalidBookingTime(raw, trace, "이미 시작한 시간대");
        }

        // 2) 운영시간(09:00~21:00) 외 및 날짜 걸침 차단
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:time-closed")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(201L, 1)),
                            tomorrow + "T20:00",
                            tomorrow + "T22:00",
                            toolContext(1L, trace));
            assertInvalidBookingTime(raw, trace, "운영시간(09:00~21:00)");
        }

        // 3) 30분 단위 위반 차단
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:time-unit")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(201L, 1)),
                            tomorrow + "T14:15",
                            tomorrow + "T15:15",
                            toolContext(1L, trace));
            assertInvalidBookingTime(raw, trace, "30분 단위");
        }

        // 4) 최대 14일 사전 예약 기간 초과 차단
        LocalDate over14Days = LocalDate.now(KST).plusDays(15);
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:time-advance")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(201L, 1)),
                            over14Days + "T14:00",
                            over14Days + "T16:00",
                            toolContext(1L, trace));
            assertInvalidBookingTime(raw, trace, "최대 14일");
        }

        // 5) 회의실 5시간 초과 차단 (6시간)
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:time-room-max")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(201L, 1)),
                            tomorrow + "T10:00",
                            tomorrow + "T16:00",
                            toolContext(1L, trace));
            assertInvalidBookingTime(raw, trace, "최대 5시간");
        }

        // 6) 1인 좌석 단독 6시간은 정상 허용
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:time-seat-6h")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(101L, 1)),
                            tomorrow + "T10:00",
                            tomorrow + "T16:00",
                            toolContext(1L, trace));
            assertThat(raw).isInstanceOf(PreparedActionDto.class);
            assertThat(trace.getPreparedAction()).isNotNull();
        }
    }

    private void assertInvalidBookingTime(
            Object raw, AiTraceContext trace, String expectedMessageSnippet) {
        assertThat(raw).isInstanceOf(ActionErrorDto.class);
        ActionErrorDto err = (ActionErrorDto) raw;
        assertThat(err.success()).isFalse();
        assertThat(err.errorCode()).isEqualTo("INVALID_BOOKING_TIME");
        assertThat(err.message()).contains(expectedMessageSnippet);
        assertThat(trace.getPreparedAction()).isNull();
    }

    @Test
    void prepareBooking_blocksConcurrentMultipleSpacesWithoutCreatingAction() {
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);

        // 1) 서로 다른 2개 공간(좌석 101 + 회의실 201) 동시 예약 요청 차단
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-multi-space")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(
                                    new BookingItemRequest(101L, 1),
                                    new BookingItemRequest(201L, 1)),
                            targetDate + "T17:00",
                            targetDate + "T18:00",
                            toolContext(1L, trace));

            assertThat(raw).isInstanceOf(ActionErrorDto.class);
            ActionErrorDto err = (ActionErrorDto) raw;
            assertThat(err.success()).isFalse();
            assertThat(err.errorCode()).isEqualTo("CONCURRENT_BOOKING_NOT_ALLOWED");
            assertThat(err.message()).contains("동시에 1건만");
            assertThat(trace.getPreparedAction()).isNull();
        }

        // 2) 단일 좌석 수량 2건 동시 예약 요청도 차단
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-multi-qty")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(101L, 2)),
                            targetDate + "T17:00",
                            targetDate + "T18:00",
                            toolContext(1L, trace));

            assertThat(raw).isInstanceOf(ActionErrorDto.class);
            ActionErrorDto err = (ActionErrorDto) raw;
            assertThat(err.errorCode()).isEqualTo("CONCURRENT_BOOKING_NOT_ALLOWED");
            assertThat(trace.getPreparedAction()).isNull();
        }

        // 3) 단일 회의실 1건 + 공용 장비 1건 동반 예약은 정상 허용
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-room-eq")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(
                                    new BookingItemRequest(201L, 1),
                                    new BookingItemRequest(301L, 1)),
                            targetDate + "T17:00",
                            targetDate + "T18:00",
                            toolContext(1L, trace));

            assertThat(raw).isInstanceOf(PreparedActionDto.class);
            assertThat(trace.getPreparedAction()).isNotNull();
        }
    }

    @Test
    void prepareBooking_blocksSuspendedUserWithoutCreatingAction() {
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);
        try (AiTraceContext trace = AiTraceContext.start(3L, "3:conv-susp-block")) {
            Object raw =
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(201L, 1)),
                            targetDate + "T14:00",
                            targetDate + "T16:00",
                            toolContext(3L, trace));

            assertThat(raw).isInstanceOf(ActionErrorDto.class);
            ActionErrorDto err = (ActionErrorDto) raw;
            assertThat(err.success()).isFalse();
            assertThat(err.errorCode()).isEqualTo("FORBIDDEN");
            assertThat(err.message()).contains("이용 정지");
            assertThat(trace.getPreparedAction()).isNull();
        }
    }

    @Test
    void prepareCancel_emitsCancelBookingWithInstructionAndKoreanSummary() {
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-cancel")) {
            ToolContext ctx = toolContext(1L, trace);
            Object raw = safeTools.prepareCancel(1001L, ctx);

            assertThat(raw).isInstanceOf(PreparedActionDto.class);
            PreparedActionDto dto = (PreparedActionDto) raw;
            assertThat(dto.confirmationToken()).startsWith("tok_");
            assertThat(dto.actionType()).isEqualTo("CANCEL_BOOKING");
            assertThat(dto.instruction()).isEqualTo("내용이 맞으면 [취소 확정]을 눌러 주세요.");
            assertThat(dto.summary()).contains("예약 #1001 취소").contains("환불 20,000원");

            PreparedActionEvent event = trace.getPreparedAction();
            assertThat(event).isNotNull();
            assertThat(event.actionType()).isEqualTo("CANCEL_BOOKING");
            assertThat(event.instruction()).isEqualTo("내용이 맞으면 [취소 확정]을 눌러 주세요.");
        }
    }

    @Test
    void confirmDirect_bookingSuccessReturnsReservationIdAsStringAndOmitsErrorCode()
            throws Exception {
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);
        String token;
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-book")) {
            PreparedActionDto prepared =
                    (PreparedActionDto)
                            safeTools.prepareBooking(
                                    List.of(new BookingItemRequest(201L, 1)),
                                    targetDate + "T14:00",
                                    targetDate + "T16:00",
                                    toolContext(1L, trace));
            token = prepared.confirmationToken();
        }

        ConfirmActionResponse res = safeTools.confirmDirect(1L, "1:conv-book", token);
        assertThat(res.success()).isTrue();
        assertThat(res.reservationId()).isNotBlank().matches("\\d+");
        assertThat(res.errorCode()).isNull();
        assertThat(res.message()).isNotBlank();

        String json = objectMapper.writeValueAsString(res);
        assertThat(json).contains("\"success\":true");
        assertThat(json).contains("\"reservationId\":\"" + res.reservationId() + "\"");
        assertThat(json).doesNotContain("errorCode");
    }

    @Test
    void confirmDirect_cancelSuccessReturnsReservationIdAsString() {
        String token;
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-c")) {
            PreparedActionDto prepared =
                    (PreparedActionDto) safeTools.prepareCancel(1001L, toolContext(1L, trace));
            token = prepared.confirmationToken();
        }

        ConfirmActionResponse res = safeTools.confirmDirect(1L, "1:conv-c", token);
        assertThat(res.success()).isTrue();
        assertThat(res.reservationId()).isEqualTo("1001");
        assertThat(res.errorCode()).isNull();
    }

    @Test
    void confirmDirect_mapsFrontendErrorCodesCorrectly() throws Exception {
        // 1) 만료/없는 토큰 -> ACTION_EXPIRED
        ConfirmActionResponse expired =
                safeTools.confirmDirect(1L, "1:conv-err", "tok_nonexistent");
        assertThat(expired.success()).isFalse();
        assertThat(expired.errorCode()).isEqualTo("ACTION_EXPIRED");
        assertThat(expired.reservationId()).isNull();
        String expiredJson = objectMapper.writeValueAsString(expired);
        assertThat(expiredJson).doesNotContain("reservationId");

        // 2) 게스트(userId == null) -> FORBIDDEN
        ConfirmActionResponse guest = safeTools.confirmDirect(null, "guest:conv-err", "tok_any");
        assertThat(guest.success()).isFalse();
        assertThat(guest.errorCode()).isEqualTo("FORBIDDEN");

        // 3) 예약 생성 규칙 위반(장비 단독 대여) 확정 실패 -> RESERVATION_FAILED
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);
        String equipmentOnlyToken;
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-eq-only")) {
            PreparedActionDto prepared =
                    (PreparedActionDto)
                            safeTools.prepareBooking(
                                    List.of(new BookingItemRequest(301L, 1)),
                                    targetDate + "T14:00",
                                    targetDate + "T16:00",
                                    toolContext(1L, trace));
            equipmentOnlyToken = prepared.confirmationToken();
        }
        ConfirmActionResponse failedBooking =
                safeTools.confirmDirect(1L, "1:conv-eq-only", equipmentOnlyToken);
        assertThat(failedBooking.success()).isFalse();
        assertThat(failedBooking.errorCode()).isEqualTo("RESERVATION_FAILED");

        // 4) 존재하지 않는 자원 예약 확정 실패 -> NOT_FOUND
        String notFoundToken;
        try (AiTraceContext trace = AiTraceContext.start(1L, "1:conv-nf")) {
            PreparedActionDto prepared =
                    (PreparedActionDto)
                            safeTools.prepareBooking(
                                    List.of(new BookingItemRequest(9999L, 1)),
                                    targetDate + "T14:00",
                                    targetDate + "T16:00",
                                    toolContext(1L, trace));
            notFoundToken = prepared.confirmationToken();
        }
        ConfirmActionResponse notFound = safeTools.confirmDirect(1L, "1:conv-nf", notFoundToken);
        assertThat(notFound.success()).isFalse();
        assertThat(notFound.errorCode()).isEqualTo("NOT_FOUND");
    }

    @Test
    void currentUserResolver_returnsNullForGuestAndResolvesJwtOrHeader() {
        assertThat(currentUserResolver.resolveUserId(null, null)).isNull();

        AnonymousAuthenticationToken anon =
                new AnonymousAuthenticationToken(
                        "key",
                        "anonymousUser",
                        AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
        assertThat(currentUserResolver.resolveUserId(anon, null)).isNull();
        assertThat(currentUserResolver.resolveUserId(anon, 7L)).isEqualTo(7L);

        CustomUserDetails principal = mock(CustomUserDetails.class);
        when(principal.getMemberId()).thenReturn(42L);
        UsernamePasswordAuthenticationToken jwtAuth =
                new UsernamePasswordAuthenticationToken(
                        principal, null, AuthorityUtils.createAuthorityList("ROLE_USER"));
        assertThat(currentUserResolver.resolveUserId(jwtAuth, 7L)).isEqualTo(42L);
    }

    @Test
    void guestTools_allowPublicResourceLookupAndBlockPersonalOrMutationTools() {
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);

        try (AiTraceContext trace = AiTraceContext.start(null, "guest:conv-1")) {
            ToolContext guestCtx = toolContext(null, trace);

            // 공개 자원 조회는 비로그인 게스트도 정상 동작
            List<AvailableResourceDto> resources =
                    safeTools.findAvailableResources(
                            targetDate.toString(), "14:00", "16:00", "ROOM", guestCtx);
            assertThat(resources).isNotEmpty();

            // 개인/변경 도구는 모두 FORBIDDEN 반환
            assertGuestForbidden(safeTools.getMyStatusAndBalance(guestCtx));
            assertGuestForbidden(safeTools.getMyPenaltyHistory(5, guestCtx));
            assertGuestForbidden(safeTools.getMyBookings(null, 5, guestCtx));
            assertGuestForbidden(safeTools.previewCancelBooking(1001L, guestCtx));
            assertGuestForbidden(
                    safeTools.prepareBooking(
                            List.of(new BookingItemRequest(201L, 1)),
                            LocalDateTime.of(targetDate, java.time.LocalTime.of(14, 0)).toString(),
                            LocalDateTime.of(targetDate, java.time.LocalTime.of(16, 0)).toString(),
                            guestCtx));
            assertGuestForbidden(safeTools.prepareCancel(1001L, guestCtx));
            assertGuestForbidden(safeTools.confirmAction("tok_any", guestCtx));
        }
    }

    private void assertGuestForbidden(Object result) {
        assertThat(result).isInstanceOf(ActionErrorDto.class);
        ActionErrorDto err = (ActionErrorDto) result;
        assertThat(err.success()).isFalse();
        assertThat(err.errorCode()).isEqualTo("FORBIDDEN");
        assertThat(err.message()).contains("로그인");
    }

    private ToolContext toolContext(Long userId, AiTraceContext trace) {
        Map<String, Object> map = new HashMap<>();
        if (userId != null) {
            map.put(WorkspaceTools.CTX_USER_ID, userId);
        }
        if (trace != null) {
            map.put(WorkspaceTools.CTX_TRACE, trace);
        }
        return new ToolContext(map);
    }
}
