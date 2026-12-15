package mini_project_group6.office_space_reservation.ai.tool;

import mini_project_group6.office_space_reservation.ai.observability.AiTraceContext;
import mini_project_group6.office_space_reservation.ai.port.BookingCommandPort;
import mini_project_group6.office_space_reservation.ai.port.BookingQueryPort;
import mini_project_group6.office_space_reservation.ai.port.MemberStatusPort;
import mini_project_group6.office_space_reservation.ai.port.ResourceQueryPort;
import mini_project_group6.office_space_reservation.ai.port.ResourceType;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.AvailableResourceDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingItemRequest;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingResultDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingSummaryDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelPreviewDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelResultDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CreateBookingCommand;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.MemberStatusDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.PenaltyRecordDto;
import mini_project_group6.office_space_reservation.ai.tool.PendingActionStore.ConsumeResult;
import mini_project_group6.office_space_reservation.ai.tool.PendingActionStore.PendingAction;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * V1+ 보안 강화 업무 Tool 모음.
 * 직접 예약/취소 Tool을 노출하지 않고, prepareBooking/prepareCancel -> confirmAction(token)
 * 2단계 토큰 상태 머신으로 프롬프트 인젝션 및 1턴 즉시 실행을 코드 레벨에서 차단합니다.
 */
@Component
@RequiredArgsConstructor
public class WorkspaceSafeTools {

    private final MemberStatusPort memberStatusPort;
    private final ResourceQueryPort resourceQueryPort;
    private final BookingQueryPort bookingQueryPort;
    private final BookingCommandPort bookingCommandPort;
    private final PendingActionStore pendingActionStore;

    @Tool(description = "로그인한 회원의 등급(BASIC/PRO), 결제 잔액, 누적 노쇼 횟수, 예약 정지 여부를 조회합니다.")
    public MemberStatusDto getMyStatusAndBalance(ToolContext toolContext) {
        long start = System.currentTimeMillis();
        MemberStatusDto dto = memberStatusPort.getMemberStatus(userId(toolContext));
        record(toolContext, "getMyStatusAndBalance", start, true, null);
        return dto;
    }

    @Tool(description = "로그인한 회원의 최근 노쇼 및 예약 정지 패널티 이력을 조회합니다.")
    public List<PenaltyRecordDto> getMyPenaltyHistory(
            @ToolParam(description = "조회할 최대 건수 (기본 5)", required = false) Integer limit,
            ToolContext toolContext
    ) {
        long start = System.currentTimeMillis();
        int safeLimit = (limit == null || limit <= 0) ? 5 : limit;
        List<PenaltyRecordDto> list = memberStatusPort.getPenaltyHistory(userId(toolContext), safeLimit);
        record(toolContext, "getMyPenaltyHistory", start, true, null);
        return list;
    }

    @Tool(description = "특정 날짜와 시간대에 예약 가능한 1인 좌석(SEAT), 회의실(ROOM), 공용 장비(EQUIPMENT)와 잔여 수량·시간당 요금을 조회합니다.")
    public List<AvailableResourceDto> findAvailableResources(
            @ToolParam(description = "예약 날짜 (YYYY-MM-DD 형식)") String date,
            @ToolParam(description = "시작 시각 (HH:mm 형식)") String startTime,
            @ToolParam(description = "종료 시각 (HH:mm 형식)") String endTime,
            @ToolParam(description = "자원 유형 필터: SEAT, ROOM, EQUIPMENT 중 하나 (전체 조회 시 생략)", required = false) String typeFilter,
            ToolContext toolContext
    ) {
        long start = System.currentTimeMillis();
        ResourceType type = (typeFilter == null || typeFilter.isBlank()) ? null : ResourceType.valueOf(typeFilter.toUpperCase());
        List<AvailableResourceDto> list = resourceQueryPort.findAvailableResources(
                LocalDate.parse(date), LocalTime.parse(startTime), LocalTime.parse(endTime), type);
        record(toolContext, "findAvailableResources", start, true, null);
        return list;
    }

    @Tool(description = "로그인한 회원의 예약 목록을 조회합니다.")
    public List<BookingSummaryDto> getMyBookings(
            @ToolParam(description = "상태 필터 (CONFIRMED, CANCELLED, NO_SHOW 중 하나, 생략 시 전체)", required = false) String statusFilter,
            @ToolParam(description = "최대 조회 건수 (기본 5)", required = false) Integer limit,
            ToolContext toolContext
    ) {
        long start = System.currentTimeMillis();
        int safeLimit = (limit == null || limit <= 0) ? 5 : limit;
        List<BookingSummaryDto> list = bookingQueryPort.getMyBookings(userId(toolContext), statusFilter, null, null, safeLimit);
        record(toolContext, "getMyBookings", start, true, null);
        return list;
    }

    @Tool(description = "특정 예약을 지금 취소했을 때 취소 가능 여부와 정확한 환불 금액·위약금을 미리 계산합니다.")
    public CancelPreviewDto previewCancelBooking(
            @ToolParam(description = "취소할 예약 번호 (bookingId)") Long bookingId,
            ToolContext toolContext
    ) {
        long start = System.currentTimeMillis();
        CancelPreviewDto preview = bookingQueryPort.previewCancel(userId(toolContext), bookingId);
        record(toolContext, "previewCancelBooking", start, preview.cancellable(), preview.cancellable() ? null : preview.reason());
        return preview;
    }

    @Tool(description = "[1단계 준비] 예약을 바로 확정하지 않고 임시 확인 토큰을 발급합니다. 발급된 요약과 토큰을 사용자에게 안내해 동의를 받으세요.")
    public PreparedActionDto prepareBooking(
            @ToolParam(description = "예약할 자원 목록 (resourceId와 quantity)") List<BookingItemRequest> items,
            @ToolParam(description = "시작 일시 (YYYY-MM-DDTHH:mm)") String startAt,
            @ToolParam(description = "종료 일시 (YYYY-MM-DDTHH:mm)") String endAt,
            ToolContext toolContext
    ) {
        long start = System.currentTimeMillis();
        AiTraceContext trace = trace(toolContext);
        CreateBookingCommand cmd = new CreateBookingCommand(
                null, items, LocalDateTime.parse(startAt), LocalDateTime.parse(endAt), null);
        String summary = "자원=" + items + ", 시간=" + startAt + "~" + endAt;
        PendingAction action = pendingActionStore.createBookingAction(
                userId(toolContext), trace.getConversationId(), trace.getRequestId(), cmd, summary);
        record(toolContext, "prepareBooking", start, true, null);
        return new PreparedActionDto(action.token(), "CREATE_BOOKING", summary,
                "사용자에게 위 내용을 안내하고 명확히 동의하면 다음 턴에서 confirmAction(token)을 호출하세요.");
    }

    @Tool(description = "[1단계 준비] 예약을 바로 취소하지 않고 환불 금액을 계산해 임시 확인 토큰을 발급합니다.")
    public PreparedActionDto prepareCancel(
            @ToolParam(description = "취소할 예약 번호 (bookingId)") Long bookingId,
            ToolContext toolContext
    ) {
        long start = System.currentTimeMillis();
        AiTraceContext trace = trace(toolContext);
        CancelPreviewDto preview = bookingQueryPort.previewCancel(userId(toolContext), bookingId);
        if (!preview.cancellable()) {
            record(toolContext, "prepareCancel", start, false, preview.reason());
            return new PreparedActionDto(null, "CANCEL_BOOKING", preview.reason(), "취소 불가: " + preview.reason());
        }
        String summary = String.format("예약 #%d 취소 | 결제액 %d원 | 환불액 %d원 | 위약금 %d원 (%s)",
                bookingId, preview.paidAmount(), preview.refundableAmount(), preview.penaltyAmount(), preview.reason());
        PendingAction action = pendingActionStore.createCancelAction(
                userId(toolContext), trace.getConversationId(), trace.getRequestId(), bookingId, summary);
        record(toolContext, "prepareCancel", start, true, null);
        return new PreparedActionDto(action.token(), "CANCEL_BOOKING", summary,
                "사용자에게 환불 금액을 안내하고 명확히 동의하면 다음 턴에서 confirmAction(token)을 호출하세요.");
    }

    @Tool(description = "[2단계 확정] 이전 턴에서 prepareBooking/prepareCancel로 발급된 토큰을 사용자가 명시적으로 동의한 뒤 실행합니다. 준비와 같은 턴에서는 절대 호출할 수 없습니다.")
    public Object confirmAction(
            @ToolParam(description = "이전 턴에서 발급된 확인 토큰 (예: tok_xxxxxxxx)") String confirmationToken,
            ToolContext toolContext
    ) {
        long start = System.currentTimeMillis();
        AiTraceContext trace = trace(toolContext);
        ConsumeResult consumed = pendingActionStore.consume(
                confirmationToken, userId(toolContext), trace.getConversationId(), trace.getRequestId());

        if (!consumed.valid()) {
            record(toolContext, "confirmAction", start, false, consumed.errorCode());
            return new ActionErrorDto(false, consumed.errorCode(), consumed.message());
        }

        PendingAction action = consumed.action();
        if (action.actionType() == PendingActionStore.ActionType.CREATE_BOOKING) {
            BookingResultDto res = bookingCommandPort.createBooking(userId(toolContext), action.bookingCommand());
            record(toolContext, "createBooking", start, res.success(), res.errorCode());
            return res;
        } else {
            CancelResultDto res = bookingCommandPort.cancelBooking(
                    userId(toolContext), action.token(), action.cancelBookingId());
            record(toolContext, "cancelBooking", start, res.success(), res.errorCode());
            return res;
        }
    }

    private Long userId(ToolContext ctx) {
        Object val = ctx.getContext().get(WorkspaceTools.CTX_USER_ID);
        return (val instanceof Long id) ? id : 1L;
    }

    private AiTraceContext trace(ToolContext ctx) {
        return (AiTraceContext) ctx.getContext().get(WorkspaceTools.CTX_TRACE);
    }

    private void record(ToolContext ctx, String toolName, long startMs, boolean success, String errorCode) {
        AiTraceContext t = trace(ctx);
        if (t != null) {
            t.recordToolExec(toolName, System.currentTimeMillis() - startMs, success, errorCode);
        }
    }

    public record PreparedActionDto(String confirmationToken, String actionType, String summary, String instruction) {
    }

    public record ActionErrorDto(boolean success, String errorCode, String message) {
    }
}
