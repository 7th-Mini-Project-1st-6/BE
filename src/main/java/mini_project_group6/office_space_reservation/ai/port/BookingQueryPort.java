package mini_project_group6.office_space_reservation.ai.port;

import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingSummaryDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelPreviewDto;

import java.time.LocalDate;
import java.util.List;

public interface BookingQueryPort {

    List<BookingSummaryDto> getMyBookings(
            Long userId,
            String statusFilter,
            LocalDate from,
            LocalDate to,
            int limit
    );

    CancelPreviewDto previewCancel(Long userId, Long bookingId);
}
