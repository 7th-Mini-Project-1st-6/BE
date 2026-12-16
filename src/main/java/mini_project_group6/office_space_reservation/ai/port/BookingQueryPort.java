package mini_project_group6.office_space_reservation.ai.port;

import java.time.LocalDate;
import java.util.List;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingSummaryDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelPreviewDto;

public interface BookingQueryPort {

    List<BookingSummaryDto> getMyBookings(
            Long userId, String statusFilter, LocalDate from, LocalDate to, int limit);

    CancelPreviewDto previewCancel(Long userId, Long bookingId);
}
