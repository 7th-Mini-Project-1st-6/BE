package mini_project_group6.office_space_reservation.ai.port.mock;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingItemRequest;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingResultDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelPreviewDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CreateBookingCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MockWorkspaceServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private MockWorkspaceService service;

    @BeforeEach
    void setUp() {
        service = new MockWorkspaceService();
    }

    @Test
    void proMemberGetsFreeSingleSeat_withoutDurationLimitWithinOpenHours() {
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);
        CreateBookingCommand cmd =
                new CreateBookingCommand(
                        "idem-pro-seat-1",
                        List.of(new BookingItemRequest(101L, 1)),
                        targetDate.atTime(9, 0),
                        targetDate.atTime(17, 0), // 8시간 (1인 좌석은 5시간 제한 없음)
                        0);

        BookingResultDto result = service.createBooking(2L, cmd);

        assertThat(result.success()).isTrue();
        assertThat(result.chargedAmount()).isZero();
    }

    @Test
    void equipmentWithoutRoomIsRejected() {
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);
        CreateBookingCommand cmd =
                new CreateBookingCommand(
                        "idem-gear-only",
                        List.of(new BookingItemRequest(301L, 1)),
                        targetDate.atTime(10, 0),
                        targetDate.atTime(12, 0),
                        null);

        BookingResultDto result = service.createBooking(1L, cmd);

        assertThat(result.success()).isFalse();
        assertThat(result.errorCode()).isEqualTo("EQUIPMENT_REQUIRES_ROOM");
    }

    @Test
    void idempotencyKeyPreventsDoubleCharge() {
        LocalDate targetDate = LocalDate.now(KST).plusDays(4);
        CreateBookingCommand cmd =
                new CreateBookingCommand(
                        "idem-room-gear-1",
                        List.of(new BookingItemRequest(201L, 1), new BookingItemRequest(301L, 1)),
                        targetDate.atTime(10, 0),
                        targetDate.atTime(12, 0), // 2시간: (10,000 + 3,000) * 2 = 26,000
                        26_000);

        BookingResultDto first = service.createBooking(1L, cmd);
        BookingResultDto second = service.createBooking(1L, cmd);

        assertThat(first.success()).isTrue();
        assertThat(first.chargedAmount()).isEqualTo(26_000);
        assertThat(second.bookingId()).isEqualTo(first.bookingId());
        assertThat(service.getMemberStatus(1L).balanceAmount()).isEqualTo(24_000);
    }

    @Test
    void suspendedUserCannotCreateBooking() {
        LocalDate targetDate = LocalDate.now(KST).plusDays(3);
        CreateBookingCommand cmd =
                new CreateBookingCommand(
                        "idem-suspended",
                        List.of(new BookingItemRequest(101L, 1)),
                        targetDate.atTime(10, 0),
                        targetDate.atTime(11, 0),
                        null);

        BookingResultDto result = service.createBooking(3L, cmd);

        assertThat(result.success()).isFalse();
        assertThat(result.errorCode()).isEqualTo("USER_SUSPENDED");
    }

    @Test
    void cancelMoreThan24HoursBeforeGivesFullRefund() {
        CancelPreviewDto preview = service.previewCancel(1L, 1001L);

        assertThat(preview.cancellable()).isTrue();
        assertThat(preview.refundableAmount()).isEqualTo(20_000);
        assertThat(preview.penaltyAmount()).isZero();
    }
}
