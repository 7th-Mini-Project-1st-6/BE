package mini_project_group6.office_space_reservation.ai.port;

import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingResultDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelResultDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CreateBookingCommand;

public interface BookingCommandPort {

    BookingResultDto createBooking(Long userId, CreateBookingCommand command);

    CancelResultDto cancelBooking(Long userId, String idempotencyKey, Long bookingId);
}
