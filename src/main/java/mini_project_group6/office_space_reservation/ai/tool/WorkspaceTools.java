package mini_project_group6.office_space_reservation.ai.tool;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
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
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** 공유 오피스 업무용 @Tool 모음. userId는 LLM 파라미터가 아닌 ToolContext(서버 주입)에서만 꺼내 타인 정보 접근을 차단합니다. */
@Component
@RequiredArgsConstructor
public class WorkspaceTools {

    public static final String CTX_USER_ID = "userId";
    public static final String CTX_TRACE = "trace";

    private final MemberStatusPort memberStatusPort;
    private final ResourceQueryPort resourceQueryPort;
    private final BookingQueryPort bookingQueryPort;
    private final BookingCommandPort bookingCommandPort;

    @Tool(description = "로그인한 회원의 등급(BASIC/PRO), 결제 잔액, 누적 노쇼 횟수, 예약 정지 여부를 조회합니다.")
    public MemberStatusDto getMyStatusAndBalance(ToolContext toolContext) {
        long start = System.currentTimeMillis();
        MemberStatusDto dto = memberStatusPort.getMemberStatus(extractUserId(toolContext));
        record(toolContext, "getMyStatusAndBalance", start, true, null);
        return dto;
    }

    @Tool(description = "로그인한 회원의 최근 노쇼 및 예약 정지 패널티 이력을 조회합니다.")
    public List<PenaltyRecordDto> getMyPenaltyHistory(
            @ToolParam(description = "조회할 최대 건수 (기본 5)", required = false) Integer limit,
            ToolContext toolContext) {
        long start = System.currentTimeMillis();
        int safeLimit = (limit == null || limit <= 0) ? 5 : limit;
        List<PenaltyRecordDto> list =
                memberStatusPort.getPenaltyHistory(extractUserId(toolContext), safeLimit);
        record(toolContext, "getMyPenaltyHistory", start, true, null);
        return list;
    }

    @Tool(
            description =
                    "특정 날짜와 시간대에 예약 가능한 1인 좌석(SEAT), 회의실(ROOM), 공용 장비(EQUIPMENT)와 잔여 수량·시간당 요금을 조회합니다.")
    public List<AvailableResourceDto> findAvailableResources(
            @ToolParam(description = "예약 날짜 (YYYY-MM-DD 형식)") String date,
            @ToolParam(description = "시작 시각 (HH:mm 형식, 예: 14:00)") String startTime,
            @ToolParam(description = "종료 시각 (HH:mm 형식, 예: 16:00)") String endTime,
            @ToolParam(
                            description = "자원 유형 필터: SEAT, ROOM, EQUIPMENT 중 하나 (전체 조회 시 생략)",
                            required = false)
                    String typeFilter,
            ToolContext toolContext) {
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

    @Tool(description = "로그인한 회원의 예약 목록을 조회합니다.")
    public List<BookingSummaryDto> getMyBookings(
            @ToolParam(
                            description = "상태 필터 (CONFIRMED, CANCELLED, NO_SHOW 중 하나, 생략 시 전체)",
                            required = false)
                    String statusFilter,
            @ToolParam(description = "최대 조회 건수 (기본 5)", required = false) Integer limit,
            ToolContext toolContext) {
        long start = System.currentTimeMillis();
        int safeLimit = (limit == null || limit <= 0) ? 5 : limit;
        List<BookingSummaryDto> list =
                bookingQueryPort.getMyBookings(
                        extractUserId(toolContext), statusFilter, null, null, safeLimit);
        record(toolContext, "getMyBookings", start, true, null);
        return list;
    }

    @Tool(description = "특정 예약을 지금 취소했을 때 취소 가능 여부와 정확한 환불 금액·위약금을 미리 계산합니다.")
    public CancelPreviewDto previewCancelBooking(
            @ToolParam(description = "취소할 예약 번호 (bookingId)") Long bookingId,
            ToolContext toolContext) {
        long start = System.currentTimeMillis();
        CancelPreviewDto preview =
                bookingQueryPort.previewCancel(extractUserId(toolContext), bookingId);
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
                    "좌석, 회의실, 공용 장비 예약을 실제로 생성하고 요금을 결제합니다. 반드시 사용자에게 예약 내용과 예상 요금을 안내하고 명시적 동의를 받은 뒤에만 호출하세요.")
    public BookingResultDto createBooking(
            @ToolParam(description = "예약할 자원 목록 (resourceId와 quantity)")
                    List<BookingItemRequest> items,
            @ToolParam(description = "시작 일시 (YYYY-MM-DDTHH:mm 형식, 예: 2026-12-17T14:00)")
                    String startAt,
            @ToolParam(description = "종료 일시 (YYYY-MM-DDTHH:mm 형식, 예: 2026-12-17T16:00)")
                    String endAt,
            ToolContext toolContext) {
        long start = System.currentTimeMillis();
        CreateBookingCommand cmd =
                new CreateBookingCommand(
                        UUID.randomUUID().toString(),
                        items,
                        LocalDateTime.parse(startAt),
                        LocalDateTime.parse(endAt),
                        null);
        BookingResultDto result = bookingCommandPort.createBooking(extractUserId(toolContext), cmd);
        record(toolContext, "createBooking", start, result.success(), result.errorCode());
        return result;
    }

    @Tool(
            description =
                    "특정 예약을 실제로 취소하고 환불을 처리합니다. 반드시 사용자에게 취소 대상과 환불 금액을 안내하고 명시적 동의를 받은 뒤에만 호출하세요.")
    public CancelResultDto cancelBooking(
            @ToolParam(description = "취소할 예약 번호 (bookingId)") Long bookingId,
            ToolContext toolContext) {
        long start = System.currentTimeMillis();
        CancelResultDto result =
                bookingCommandPort.cancelBooking(
                        extractUserId(toolContext), UUID.randomUUID().toString(), bookingId);
        record(toolContext, "cancelBooking", start, result.success(), result.errorCode());
        return result;
    }

    private Long extractUserId(ToolContext toolContext) {
        Object val = toolContext.getContext().get(CTX_USER_ID);
        if (val instanceof Long id) {
            return id;
        }
        return 1L;
    }

    private void record(
            ToolContext toolContext,
            String toolName,
            long startMs,
            boolean success,
            String errorCode) {
        Object val = toolContext.getContext().get(CTX_TRACE);
        if (val instanceof AiTraceContext trace) {
            trace.recordToolExec(
                    toolName, System.currentTimeMillis() - startMs, success, errorCode);
        }
    }
}
