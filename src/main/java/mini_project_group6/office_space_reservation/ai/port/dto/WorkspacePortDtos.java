package mini_project_group6.office_space_reservation.ai.port.dto;

import mini_project_group6.office_space_reservation.ai.port.MemberTier;
import mini_project_group6.office_space_reservation.ai.port.ResourceType;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 백엔드 도메인 팀과 AI 파트 간의 데이터 계약(Port DTO) 모음.
 * LLM 토큰 최적화를 위해 판단에 필요한 핵심 필드만 포함합니다.
 */
public final class WorkspacePortDtos {

    private WorkspacePortDtos() {
    }

    public record MemberStatusDto(
            Long userId,
            String name,
            MemberTier tier,
            int balanceAmount,
            int noShowCount,
            LocalDateTime suspendedUntil,
            boolean canBook
    ) {
    }

    public record PenaltyRecordDto(
            String type,
            String reason,
            LocalDateTime occurredAt
    ) {
    }

    public record AvailableResourceDto(
            Long resourceId,
            String name,
            ResourceType type,
            int capacity,
            int availableQuantity,
            int hourlyAmount
    ) {
    }

    public record BookingItemDto(
            Long resourceId,
            String resourceName,
            ResourceType type,
            int quantity
    ) {
    }

    public record BookingSummaryDto(
            Long bookingId,
            List<BookingItemDto> items,
            LocalDateTime startAt,
            LocalDateTime endAt,
            int paidAmount,
            String status
    ) {
    }

    public record CancelPreviewDto(
            Long bookingId,
            boolean cancellable,
            int paidAmount,
            int refundableAmount,
            int penaltyAmount,
            String reason
    ) {
    }

    public record BookingItemRequest(
            Long resourceId,
            int quantity
    ) {
    }

    public record CreateBookingCommand(
            String idempotencyKey,
            List<BookingItemRequest> items,
            LocalDateTime startAt,
            LocalDateTime endAt,
            Integer expectedAmount
    ) {
    }

    public record BookingResultDto(
            boolean success,
            Long bookingId,
            int chargedAmount,
            int remainingBalance,
            String errorCode,
            String message
    ) {
    }

    public record CancelResultDto(
            boolean success,
            Long bookingId,
            int refundedAmount,
            int remainingBalance,
            String errorCode,
            String message
    ) {
    }
}
