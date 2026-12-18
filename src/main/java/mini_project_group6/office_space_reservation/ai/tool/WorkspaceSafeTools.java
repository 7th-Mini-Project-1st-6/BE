package mini_project_group6.office_space_reservation.ai.tool;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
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
import org.springframework.web.server.ResponseStatusException;

/**
 * V1+ 보안 강화 업무 Tool 모음. 직접 예약/취소 Tool을 노출하지 않고, prepareBooking/prepareCancel ->
 * confirmAction(token) 2단계 토큰 상태 머신으로 프롬프트 인젝션 및 1턴 즉시 실행을 코드 레벨에서 차단합니다.
 */
@Component
@RequiredArgsConstructor
public class WorkspaceSafeTools {

    public static final String ACTION_CREATE_BOOKING = "CREATE_BOOKING";
    public static final String ACTION_CANCEL_BOOKING = "CANCEL_BOOKING";
    private static final String INSTRUCTION_BOOKING = "내용이 맞으면 [예약 확정]을 눌러 주세요.";
    private static final String INSTRUCTION_CANCEL = "내용이 맞으면 [취소 확정]을 눌러 주세요.";
    private static final String GUEST_FORBIDDEN_MESSAGE = "로그인이 필요한 기능입니다. 로그인 후 이용해 주세요.";
    private static final ActionErrorDto GUEST_FORBIDDEN =
            new ActionErrorDto(false, "FORBIDDEN", GUEST_FORBIDDEN_MESSAGE);
    private static final DateTimeFormatter SUMMARY_DATE_FMT =
            DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);
    private static final DateTimeFormatter SUMMARY_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalTime OPEN_TIME = LocalTime.of(9, 0);
    private static final LocalTime CLOSE_TIME = LocalTime.of(21, 0);
    private static final int MAX_ADVANCE_DAYS = 14;
    private static final long MAX_ROOM_OR_EQUIPMENT_MINUTES = 300L;

    private final MemberStatusPort memberStatusPort;
    private final ResourceQueryPort resourceQueryPort;
    private final BookingQueryPort bookingQueryPort;
    private final BookingCommandPort bookingCommandPort;
    private final PendingActionStore pendingActionStore;

    @Tool(description = "내 등급(BASIC/PRO), 잔액, 노쇼 횟수, 정지 여부 조회.")
    public Object getMyStatusAndBalance(ToolContext toolContext) {
        emitStatus(toolContext, "getMyStatusAndBalance", "회원 등급과 이용 상태를 확인하고 있습니다...");
        long start = System.currentTimeMillis();
        Long uid = userId(toolContext);
        if (uid == null) {
            record(toolContext, "getMyStatusAndBalance", start, false, "FORBIDDEN");
            return GUEST_FORBIDDEN;
        }
        MemberStatusDto dto = memberStatusPort.getMemberStatus(uid);
        record(toolContext, "getMyStatusAndBalance", start, true, null);
        return dto;
    }

    @Tool(description = "내 최근 노쇼·정지 패널티 이력 조회.")
    public Object getMyPenaltyHistory(
            @ToolParam(description = "최대 건수(기본5)", required = false) Integer limit,
            ToolContext toolContext) {
        emitStatus(toolContext, "getMyPenaltyHistory", "최근 노쇼 및 패널티 이력을 조회하고 있습니다...");
        long start = System.currentTimeMillis();
        Long uid = userId(toolContext);
        if (uid == null) {
            record(toolContext, "getMyPenaltyHistory", start, false, "FORBIDDEN");
            return GUEST_FORBIDDEN;
        }
        int safeLimit = (limit == null || limit <= 0) ? 5 : limit;
        List<PenaltyRecordDto> list = memberStatusPort.getPenaltyHistory(uid, safeLimit);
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
    public Object getMyBookings(
            @ToolParam(description = "CONFIRMED|CANCELLED|NO_SHOW", required = false)
                    String statusFilter,
            @ToolParam(description = "최대 건수(기본5)", required = false) Integer limit,
            ToolContext toolContext) {
        emitStatus(toolContext, "getMyBookings", "내 예약 목록을 조회하고 있습니다...");
        long start = System.currentTimeMillis();
        Long uid = userId(toolContext);
        if (uid == null) {
            record(toolContext, "getMyBookings", start, false, "FORBIDDEN");
            return GUEST_FORBIDDEN;
        }
        int safeLimit = (limit == null || limit <= 0) ? 5 : limit;
        List<BookingSummaryDto> list =
                bookingQueryPort.getMyBookings(uid, statusFilter, null, null, safeLimit);
        record(toolContext, "getMyBookings", start, true, null);
        return list;
    }

    @Tool(description = "예약 취소 시 환불액·위약금 사전 계산.")
    public Object previewCancelBooking(
            @ToolParam(description = "bookingId") Long bookingId, ToolContext toolContext) {
        emitStatus(toolContext, "previewCancelBooking", "취소 가능 여부와 환불 금액을 계산하고 있습니다...");
        long start = System.currentTimeMillis();
        Long uid = userId(toolContext);
        if (uid == null) {
            record(toolContext, "previewCancelBooking", start, false, "FORBIDDEN");
            return GUEST_FORBIDDEN;
        }
        CancelPreviewDto preview = bookingQueryPort.previewCancel(uid, bookingId);
        record(
                toolContext,
                "previewCancelBooking",
                start,
                preview.cancellable(),
                preview.cancellable() ? null : preview.reason());
        return preview;
    }

    @Tool(
            description =
                    "[1단계] 단일 공간 1건 예약 임시 확인 토큰 발급(미확정). 같은 시간대에 2개 이상의 공간(좌석·회의실)을 동시에 예약하는 요청에는 절대 호출하지 마세요. 안내 후 동의 시 다음 턴에 confirmAction 호출.")
    public Object prepareBooking(
            @ToolParam(description = "단일 공간 1건(필요 시 공용 장비 추가 가능) 자원 목록(resourceId, quantity)")
                    List<BookingItemRequest> items,
            @ToolParam(description = "YYYY-MM-DDTHH:mm") String startAt,
            @ToolParam(description = "YYYY-MM-DDTHH:mm") String endAt,
            ToolContext toolContext) {
        emitStatus(toolContext, "prepareBooking", "예약 내용을 정리하고 확인표를 준비하고 있습니다...");
        long start = System.currentTimeMillis();
        Long uid = userId(toolContext);
        if (uid == null) {
            record(toolContext, "prepareBooking", start, false, "FORBIDDEN");
            return GUEST_FORBIDDEN;
        }
        MemberStatusDto memberStatus = memberStatusPort.getMemberStatus(uid);
        if (memberStatus != null && !memberStatus.canBook()) {
            record(toolContext, "prepareBooking", start, false, "USER_SUSPENDED");
            String msg =
                    memberStatus.suspendedUntil() != null
                            ? String.format(
                                    "현재 이용 정지 상태(해제 예정: %s)이므로 신규 예약을 진행할 수 없습니다.",
                                    memberStatus.suspendedUntil().toLocalDate())
                            : "현재 이용 정지 상태이므로 신규 예약을 진행할 수 없습니다.";
            return new ActionErrorDto(false, "FORBIDDEN", msg);
        }
        if (items == null || items.isEmpty()) {
            record(toolContext, "prepareBooking", start, false, "RESERVATION_FAILED");
            return new ActionErrorDto(false, "RESERVATION_FAILED", "예약할 자원을 선택해 주세요.");
        }
        AiTraceContext trace = trace(toolContext);
        LocalDateTime startDateTime = LocalDateTime.parse(startAt);
        LocalDateTime endDateTime = LocalDateTime.parse(endAt);
        Map<Long, AvailableResourceDto> resourceMap = lookupResourceMap(startDateTime, endDateTime);
        if (countRequestedSpaces(items, resourceMap) > 1) {
            record(toolContext, "prepareBooking", start, false, "CONCURRENT_BOOKING_NOT_ALLOWED");
            return new ActionErrorDto(
                    false,
                    "CONCURRENT_BOOKING_NOT_ALLOWED",
                    "이용 시간이 겹치는 예약은 동시에 1건만 가능합니다. 예약할 공간 1개만 선택해 주세요.");
        }
        String timeError = validateBookingTime(items, startDateTime, endDateTime, resourceMap);
        if (timeError != null) {
            record(toolContext, "prepareBooking", start, false, "INVALID_BOOKING_TIME");
            return new ActionErrorDto(false, "INVALID_BOOKING_TIME", timeError);
        }
        CreateBookingCommand cmd =
                new CreateBookingCommand(null, items, startDateTime, endDateTime, null);
        String summary = buildBookingSummary(items, startDateTime, endDateTime, resourceMap);
        String convId =
                (trace != null && trace.getConversationId() != null)
                        ? trace.getConversationId()
                        : uid + ":default";
        String reqId =
                (trace != null && trace.getRequestId() != null) ? trace.getRequestId() : "no-trace";
        PendingAction action =
                pendingActionStore.createBookingAction(uid, convId, reqId, cmd, summary);
        if (trace != null) {
            trace.recordPreparedAction(
                    action.token(), ACTION_CREATE_BOOKING, summary, INSTRUCTION_BOOKING);
        }
        record(toolContext, "prepareBooking", start, true, null);
        return new PreparedActionDto(
                action.token(), ACTION_CREATE_BOOKING, summary, INSTRUCTION_BOOKING);
    }

    @Tool(description = "[1단계] 취소 임시 확인 토큰 발급(미확정). 환불액 안내 후 동의 시 다음 턴에 confirmAction 호출.")
    public Object prepareCancel(
            @ToolParam(description = "bookingId") Long bookingId, ToolContext toolContext) {
        emitStatus(toolContext, "prepareCancel", "취소 환불 금액을 확인하고 확인표를 준비하고 있습니다...");
        long start = System.currentTimeMillis();
        Long uid = userId(toolContext);
        if (uid == null) {
            record(toolContext, "prepareCancel", start, false, "FORBIDDEN");
            return GUEST_FORBIDDEN;
        }
        AiTraceContext trace = trace(toolContext);
        CancelPreviewDto preview = bookingQueryPort.previewCancel(uid, bookingId);
        if (!preview.cancellable()) {
            record(toolContext, "prepareCancel", start, false, preview.reason());
            return new PreparedActionDto(null, ACTION_CANCEL_BOOKING, preview.reason(), "취소 불가");
        }
        String summary = buildCancelSummary(bookingId, preview);
        String convId =
                (trace != null && trace.getConversationId() != null)
                        ? trace.getConversationId()
                        : uid + ":default";
        String reqId =
                (trace != null && trace.getRequestId() != null) ? trace.getRequestId() : "no-trace";
        PendingAction action =
                pendingActionStore.createCancelAction(uid, convId, reqId, bookingId, summary);
        if (trace != null) {
            trace.recordPreparedAction(
                    action.token(), ACTION_CANCEL_BOOKING, summary, INSTRUCTION_CANCEL);
        }
        record(toolContext, "prepareCancel", start, true, null);
        return new PreparedActionDto(
                action.token(), ACTION_CANCEL_BOOKING, summary, INSTRUCTION_CANCEL);
    }

    /** 프론트엔드(Next.js) [확정] 버튼 클릭 시 LLM을 거치지 않고 토큰을 바로 확정 실행합니다. */
    public ConfirmActionResponse confirmDirect(
            Long userId, String scopedConvId, String confirmationToken) {
        if (userId == null) {
            return ConfirmActionResponse.fail("FORBIDDEN", GUEST_FORBIDDEN_MESSAGE);
        }
        ConsumeResult consumed =
                pendingActionStore.consume(confirmationToken, userId, scopedConvId, "direct-ui");
        if (!consumed.valid()) {
            return ConfirmActionResponse.fail(
                    mapPendingErrorCode(consumed.errorCode()), consumed.message());
        }
        PendingAction action = consumed.action();
        try {
            if (action.actionType() == PendingActionStore.ActionType.CREATE_BOOKING) {
                BookingResultDto res =
                        bookingCommandPort.createBooking(userId, action.bookingCommand());
                if (res.success()) {
                    return ConfirmActionResponse.ok(res.message(), res.bookingId());
                }
                return ConfirmActionResponse.fail(
                        mapBookingErrorCode(res.errorCode()), res.message());
            }
            CancelResultDto res =
                    bookingCommandPort.cancelBooking(
                            userId, action.token(), action.cancelBookingId());
            if (res.success()) {
                return ConfirmActionResponse.ok(res.message(), res.bookingId());
            }
            return ConfirmActionResponse.fail(
                    mapCancelErrorCode(res.errorCode(), res.message()), res.message());
        } catch (ResponseStatusException ex) {
            int status = ex.getStatusCode().value();
            String code =
                    (status == 404)
                            ? "NOT_FOUND"
                            : (status == 401 || status == 403) ? "FORBIDDEN" : "AI_ERROR";
            String msg = ex.getReason() != null ? ex.getReason() : "요청을 처리하지 못했습니다.";
            return ConfirmActionResponse.fail(code, msg);
        } catch (Exception ex) {
            return ConfirmActionResponse.fail("AI_ERROR", "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
        }
    }

    @Tool(description = "[2단계] 이전 턴 발급 토큰을 사용자 동의 후 최종 실행. 같은 턴 호출 불가.")
    public Object confirmAction(
            @ToolParam(description = "confirmationToken") String confirmationToken,
            ToolContext toolContext) {
        emitStatus(toolContext, "confirmAction", "요청하신 예약/취소를 최종 처리하고 있습니다...");
        long start = System.currentTimeMillis();
        Long uid = userId(toolContext);
        if (uid == null) {
            record(toolContext, "confirmAction", start, false, "FORBIDDEN");
            return GUEST_FORBIDDEN;
        }
        AiTraceContext trace = trace(toolContext);
        String convId =
                (trace != null && trace.getConversationId() != null)
                        ? trace.getConversationId()
                        : uid + ":default";
        String reqId =
                (trace != null && trace.getRequestId() != null) ? trace.getRequestId() : "no-trace";
        ConsumeResult consumed = pendingActionStore.consume(confirmationToken, uid, convId, reqId);

        if (!consumed.valid()) {
            record(toolContext, "confirmAction", start, false, consumed.errorCode());
            return new ActionErrorDto(false, consumed.errorCode(), consumed.message());
        }

        PendingAction action = consumed.action();
        if (action.actionType() == PendingActionStore.ActionType.CREATE_BOOKING) {
            BookingResultDto res = bookingCommandPort.createBooking(uid, action.bookingCommand());
            record(toolContext, "createBooking", start, res.success(), res.errorCode());
            return res;
        } else {
            CancelResultDto res =
                    bookingCommandPort.cancelBooking(uid, action.token(), action.cancelBookingId());
            record(toolContext, "cancelBooking", start, res.success(), res.errorCode());
            return res;
        }
    }

    private Map<Long, AvailableResourceDto> lookupResourceMap(
            LocalDateTime startAt, LocalDateTime endAt) {
        try {
            List<AvailableResourceDto> available =
                    resourceQueryPort.findAvailableResources(
                            startAt.toLocalDate(),
                            startAt.toLocalTime(),
                            endAt.toLocalTime(),
                            null);
            if (available != null) {
                return available.stream()
                        .collect(
                                Collectors.toMap(
                                        AvailableResourceDto::resourceId,
                                        Function.identity(),
                                        (first, second) -> first));
            }
        } catch (Exception ignored) {
            // 자원 조회 실패 시 기본 ID 표기로 안전하게 폴백
        }
        return Map.of();
    }

    private int countRequestedSpaces(
            List<BookingItemRequest> items, Map<Long, AvailableResourceDto> resourceMap) {
        int spaceCount = 0;
        for (BookingItemRequest item : items) {
            AvailableResourceDto res = resourceMap.get(item.resourceId());
            if (res == null || res.type() != ResourceType.EQUIPMENT) {
                spaceCount += Math.max(1, item.quantity());
            }
        }
        return spaceCount;
    }

    private String validateBookingTime(
            List<BookingItemRequest> items,
            LocalDateTime startAt,
            LocalDateTime endAt,
            Map<Long, AvailableResourceDto> resourceMap) {
        LocalDateTime now = LocalDateTime.now(KST);
        if (!startAt.isAfter(now)) {
            return "이미 시작한 시간대는 예약할 수 없습니다.";
        }
        if (!startAt.toLocalDate().equals(endAt.toLocalDate())
                || startAt.toLocalTime().isBefore(OPEN_TIME)
                || endAt.toLocalTime().isAfter(CLOSE_TIME)) {
            return "예약은 당일 운영시간(09:00~21:00) 내에서만 가능합니다.";
        }
        long minutes = Duration.between(startAt, endAt).toMinutes();
        boolean validUnit =
                endAt.isAfter(startAt)
                        && minutes >= 30
                        && (startAt.getMinute() == 0 || startAt.getMinute() == 30)
                        && (endAt.getMinute() == 0 || endAt.getMinute() == 30)
                        && startAt.getSecond() == 0
                        && startAt.getNano() == 0
                        && endAt.getSecond() == 0
                        && endAt.getNano() == 0;
        if (!validUnit) {
            return "예약은 30분 단위로 최소 30분 이상 신청해야 합니다.";
        }
        if (startAt.toLocalDate().isAfter(now.toLocalDate().plusDays(MAX_ADVANCE_DAYS))) {
            return "예약은 이용일 기준 최대 14일 전부터 신청할 수 있습니다.";
        }
        if (minutes > MAX_ROOM_OR_EQUIPMENT_MINUTES) {
            for (BookingItemRequest item : items) {
                AvailableResourceDto res = resourceMap.get(item.resourceId());
                if (res != null
                        && (res.type() == ResourceType.ROOM
                                || res.type() == ResourceType.EQUIPMENT)) {
                    return "회의실과 공용 장비는 1회 최대 5시간까지 예약할 수 있습니다.";
                }
            }
        }
        return null;
    }

    private String buildBookingSummary(
            List<BookingItemRequest> items,
            LocalDateTime startAt,
            LocalDateTime endAt,
            Map<Long, AvailableResourceDto> resourceMap) {

        long minutes = Duration.between(startAt, endAt).toMinutes();
        boolean allFound = true;
        int totalAmount = 0;
        List<String> labels = new ArrayList<>();

        for (BookingItemRequest item : items) {
            AvailableResourceDto res = resourceMap.get(item.resourceId());
            String baseName =
                    (res != null && res.name() != null) ? res.name() : "자원 #" + item.resourceId();
            int qty = Math.max(1, item.quantity());
            labels.add(qty > 1 ? baseName + " x" + qty : baseName);

            if (res != null && minutes > 0) {
                totalAmount += (int) ((res.hourlyAmount() * minutes) / 60L) * qty;
            } else {
                allFound = false;
            }
        }

        String resourceLabel = String.join(", ", labels);
        String timeLabel =
                startAt.format(SUMMARY_DATE_FMT)
                        + " "
                        + startAt.format(SUMMARY_TIME_FMT)
                        + "~"
                        + endAt.format(SUMMARY_TIME_FMT);

        if (allFound && minutes > 0) {
            return String.format("%s · %s · %,d원", resourceLabel, timeLabel, totalAmount);
        }
        return String.format("%s · %s", resourceLabel, timeLabel);
    }

    private String buildCancelSummary(Long bookingId, CancelPreviewDto preview) {
        if (preview.penaltyAmount() > 0) {
            return String.format(
                    "예약 #%d 취소 · 환불 %,d원 · 위약금 %,d원 (%s)",
                    bookingId,
                    preview.refundableAmount(),
                    preview.penaltyAmount(),
                    preview.reason());
        }
        return String.format(
                "예약 #%d 취소 · 환불 %,d원 (%s)",
                bookingId, preview.refundableAmount(), preview.reason());
    }

    private String mapPendingErrorCode(String rawCode) {
        if ("FORBIDDEN".equals(rawCode)) {
            return "FORBIDDEN";
        }
        return "ACTION_EXPIRED";
    }

    private String mapBookingErrorCode(String rawCode) {
        if (rawCode == null) {
            return "RESERVATION_FAILED";
        }
        return switch (rawCode) {
            case "NOT_FOUND", "RESOURCE_NOT_FOUND", "MEMBER_NOT_FOUND", "BOOKING_NOT_FOUND" ->
                    "NOT_FOUND";
            case "FORBIDDEN", "UNAUTHORIZED" -> "FORBIDDEN";
            default -> "RESERVATION_FAILED";
        };
    }

    private String mapCancelErrorCode(String rawCode, String message) {
        if ("NOT_FOUND".equals(rawCode)
                || "BOOKING_NOT_FOUND".equals(rawCode)
                || (message != null && message.contains("BOOKING_NOT_FOUND"))) {
            return "NOT_FOUND";
        }
        if ("FORBIDDEN".equals(rawCode) || "UNAUTHORIZED".equals(rawCode)) {
            return "FORBIDDEN";
        }
        return "CANCEL_FAILED";
    }

    private Long userId(ToolContext ctx) {
        if (ctx == null || ctx.getContext() == null) {
            return null;
        }
        Object val = ctx.getContext().get(WorkspaceTools.CTX_USER_ID);
        return (val instanceof Long id) ? id : null;
    }

    private AiTraceContext trace(ToolContext ctx) {
        if (ctx == null || ctx.getContext() == null) {
            return null;
        }
        Object val = ctx.getContext().get(WorkspaceTools.CTX_TRACE);
        return (val instanceof AiTraceContext t) ? t : null;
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

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ConfirmActionResponse(
            boolean success, String message, String reservationId, String errorCode) {

        public static ConfirmActionResponse ok(String message, Long reservationId) {
            return new ConfirmActionResponse(
                    true,
                    message,
                    reservationId != null ? String.valueOf(reservationId) : null,
                    null);
        }

        public static ConfirmActionResponse fail(String errorCode, String message) {
            return new ConfirmActionResponse(false, message, null, errorCode);
        }
    }
}
