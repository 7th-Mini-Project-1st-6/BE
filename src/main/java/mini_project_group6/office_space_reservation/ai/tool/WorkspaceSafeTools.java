package mini_project_group6.office_space_reservation.ai.tool;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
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
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * V1+ 보안 강화 업무 Tool 모음. 직접 예약/취소 Tool을 노출하지 않고, prepareBooking/prepareCancel ->
 * confirmAction(token) 2단계 토큰 상태 머신으로 프롬프트 인젝션 및 1턴 즉시 실행을 코드 레벨에서 차단합니다.
 */
@Component
@RequiredArgsConstructor
public class WorkspaceSafeTools {

    private final MemberStatusPort memberStatusPort;
    private final ResourceQueryPort resourceQueryPort;
    private final BookingQueryPort bookingQueryPort;
    private final BookingCommandPort bookingCommandPort;
    private final PendingActionStore pendingActionStore;

    @Tool(description = "내 등급(BASIC/PRO), 잔액, 노쇼 횟수, 정지 여부 조회.")
    public MemberStatusDto getMyStatusAndBalance(ToolContext toolContext) {
        emitStatus(toolContext, "getMyStatusAndBalance", "회원 등급과 이용 상태를 확인하고 있습니다...");
        long start = System.currentTimeMillis();
        MemberStatusDto dto = memberStatusPort.getMemberStatus(userId(toolContext));
        record(toolContext, "getMyStatusAndBalance", start, true, null);
        return dto;
    }

    @Tool(description = "내 최근 노쇼·정지 패널티 이력 조회.")
    public List<PenaltyRecordDto> getMyPenaltyHistory(
            @ToolParam(description = "최대 건수(기본5)", required = false) Integer limit,
            ToolContext toolContext) {
        emitStatus(toolContext, "getMyPenaltyHistory", "최근 노쇼 및 패널티 이력을 조회하고 있습니다...");
        long start = System.currentTimeMillis();
        int safeLimit = (limit == null || limit <= 0) ? 5 : limit;
        List<PenaltyRecordDto> list =
                memberStatusPort.getPenaltyHistory(userId(toolContext), safeLimit);
        record(toolContext, "getMyPenaltyHistory", start, true, null);
        return list;
    }

    @Tool(description = "날짜·시간대별 예약 가능 자원(SEAT/ROOM/EQUIPMENT) 및 요금 조회.")
    public List<AvailableResourceDto> findAvailableResources(
            @ToolParam(description = "YYYY-MM-DD") String date,
            @ToolParam(description = "HH:mm") String startTime,
            @ToolParam(description = "HH:mm") String endTime,
            @ToolParam(description = "SEAT|ROOM|EQUIPMENT", required = false) String typeFilter,
            ToolContext toolContext) {
        emitStatus(toolContext, "findAvailableResources", "예약 가능한 좌석·회의실·장비를 조회하고 있습니다...");
        long start = System.currentTimeMillis();
        ResourceType type =
                (typeFilter == null || typeFilter.isBlank())
                        ? null
                        : ResourceType.valueOf(typeFilter.toUpperCase());
        List<AvailableResourceDto> list =
                resourceQueryPort.findAvailableResources(
                        LocalDate.parse(date),
                        LocalTime.parse(startTime),
                        LocalTime.parse(endTime),
                        type);
        record(toolContext, "findAvailableResources", start, true, null);
        return list;
    }

    @Tool(description = "내 예약 목록 조회.")
    public List<BookingSummaryDto> getMyBookings(
            @ToolParam(description = "CONFIRMED|CANCELLED|NO_SHOW", required = false)
                    String statusFilter,
            @ToolParam(description = "최대 건수(기본5)", required = false) Integer limit,
            ToolContext toolContext) {
        emitStatus(toolContext, "getMyBookings", "내 예약 목록을 조회하고 있습니다...");
        long start = System.currentTimeMillis();
        int safeLimit = (limit == null || limit <= 0) ? 5 : limit;
        List<BookingSummaryDto> list =
                bookingQueryPort.getMyBookings(
                        userId(toolContext), statusFilter, null, null, safeLimit);
        record(toolContext, "getMyBookings", start, true, null);
        return list;
    }

    @Tool(description = "예약 취소 시 환불액·위약금 사전 계산.")
    public CancelPreviewDto previewCancelBooking(
            @ToolParam(description = "bookingId") Long bookingId, ToolContext toolContext) {
        emitStatus(toolContext, "previewCancelBooking", "취소 가능 여부와 환불 금액을 계산하고 있습니다...");
        long start = System.currentTimeMillis();
        CancelPreviewDto preview = bookingQueryPort.previewCancel(userId(toolContext), bookingId);
        record(
                toolContext,
                "previewCancelBooking",
                start,
                preview.cancellable(),
                preview.cancellable() ? null : preview.reason());
        return preview;
    }

    @Tool(description = "[1단계] 예약 임시 확인 토큰 발급(미확정). 안내 후 동의 시 다음 턴에 confirmAction 호출.")
    public PreparedActionDto prepareBooking(
            @ToolParam(description = "자원 목록(resourceId, quantity)") List<BookingItemRequest> items,
            @ToolParam(description = "YYYY-MM-DDTHH:mm") String startAt,
            @ToolParam(description = "YYYY-MM-DDTHH:mm") String endAt,
            ToolContext toolContext) {
        emitStatus(toolContext, "prepareBooking", "예약 내용을 정리하고 확인표를 준비하고 있습니다...");
        long start = System.currentTimeMillis();
        AiTraceContext trace = trace(toolContext);
        CreateBookingCommand cmd =
                new CreateBookingCommand(
                        null,
                        items,
                        LocalDateTime.parse(startAt),
                        LocalDateTime.parse(endAt),
                        null);
        String summary = "자원=" + items + ", 시간=" + startAt + "~" + endAt;
        PendingAction action =
                pendingActionStore.createBookingAction(
                        userId(toolContext),
                        trace.getConversationId(),
                        trace.getRequestId(),
                        cmd,
                        summary);
        trace.recordPreparedAction(action.token(), "CREATE_BOOKING", summary);
        record(toolContext, "prepareBooking", start, true, null);
        return new PreparedActionDto(
                action.token(), "CREATE_BOOKING", summary, "동의 후 다음 턴에서 confirmAction 호출");
    }

    @Tool(description = "[1단계] 취소 임시 확인 토큰 발급(미확정). 환불액 안내 후 동의 시 다음 턴에 confirmAction 호출.")
    public PreparedActionDto prepareCancel(
            @ToolParam(description = "bookingId") Long bookingId, ToolContext toolContext) {
        emitStatus(toolContext, "prepareCancel", "취소 환불 금액을 확인하고 확인표를 준비하고 있습니다...");
        long start = System.currentTimeMillis();
        AiTraceContext trace = trace(toolContext);
        CancelPreviewDto preview = bookingQueryPort.previewCancel(userId(toolContext), bookingId);
        if (!preview.cancellable()) {
            record(toolContext, "prepareCancel", start, false, preview.reason());
            return new PreparedActionDto(null, "CANCEL_BOOKING", preview.reason(), "취소 불가");
        }
        String summary =
                String.format(
                        "예약 #%d 취소 | 결제 %d원 | 환불 %d원 | 위약금 %d원 (%s)",
                        bookingId,
                        preview.paidAmount(),
                        preview.refundableAmount(),
                        preview.penaltyAmount(),
                        preview.reason());
        PendingAction action =
                pendingActionStore.createCancelAction(
                        userId(toolContext),
                        trace.getConversationId(),
                        trace.getRequestId(),
                        bookingId,
                        summary);
        trace.recordPreparedAction(action.token(), "CANCEL_BOOKING", summary);
        record(toolContext, "prepareCancel", start, true, null);
        return new PreparedActionDto(
                action.token(), "CANCEL_BOOKING", summary, "동의 후 다음 턴에서 confirmAction 호출");
    }

    /** 프론트엔드(Next.js) [확정] 버튼 클릭 시 LLM을 거치지 않고 토큰을 바로 확정 실행합니다. */
    public Object confirmDirect(Long userId, String scopedConvId, String confirmationToken) {
        ConsumeResult consumed =
                pendingActionStore.consume(confirmationToken, userId, scopedConvId, "direct-ui");
        if (!consumed.valid()) {
            return new ActionErrorDto(false, consumed.errorCode(), consumed.message());
        }
        PendingAction action = consumed.action();
        if (action.actionType() == PendingActionStore.ActionType.CREATE_BOOKING) {
            return bookingCommandPort.createBooking(userId, action.bookingCommand());
        }
        return bookingCommandPort.cancelBooking(userId, action.token(), action.cancelBookingId());
    }

    @Tool(description = "[2단계] 이전 턴 발급 토큰을 사용자 동의 후 최종 실행. 같은 턴 호출 불가.")
    public Object confirmAction(
            @ToolParam(description = "confirmationToken") String confirmationToken,
            ToolContext toolContext) {
        emitStatus(toolContext, "confirmAction", "요청하신 예약/취소를 최종 처리하고 있습니다...");
        long start = System.currentTimeMillis();
        AiTraceContext trace = trace(toolContext);
        ConsumeResult consumed =
                pendingActionStore.consume(
                        confirmationToken,
                        userId(toolContext),
                        trace.getConversationId(),
                        trace.getRequestId());

        if (!consumed.valid()) {
            record(toolContext, "confirmAction", start, false, consumed.errorCode());
            return new ActionErrorDto(false, consumed.errorCode(), consumed.message());
        }

        PendingAction action = consumed.action();
        if (action.actionType() == PendingActionStore.ActionType.CREATE_BOOKING) {
            BookingResultDto res =
                    bookingCommandPort.createBooking(userId(toolContext), action.bookingCommand());
            record(toolContext, "createBooking", start, res.success(), res.errorCode());
            return res;
        } else {
            CancelResultDto res =
                    bookingCommandPort.cancelBooking(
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

    private void emitStatus(ToolContext ctx, String toolName, String message) {
        AiTraceContext t = trace(ctx);
        if (t != null) {
            t.emitStatus("TOOL", toolName, message);
        }
    }

    private void record(
            ToolContext ctx, String toolName, long startMs, boolean success, String errorCode) {
        AiTraceContext t = trace(ctx);
        if (t != null) {
            t.recordToolExec(toolName, System.currentTimeMillis() - startMs, success, errorCode);
        }
    }

    public record PreparedActionDto(
            String confirmationToken, String actionType, String summary, String instruction) {}

    public record ActionErrorDto(boolean success, String errorCode, String message) {}
}
