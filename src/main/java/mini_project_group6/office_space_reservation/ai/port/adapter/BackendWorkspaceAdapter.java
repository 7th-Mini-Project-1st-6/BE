package mini_project_group6.office_space_reservation.ai.port.adapter;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.ai.port.BookingCommandPort;
import mini_project_group6.office_space_reservation.ai.port.BookingQueryPort;
import mini_project_group6.office_space_reservation.ai.port.MemberStatusPort;
import mini_project_group6.office_space_reservation.ai.port.MemberTier;
import mini_project_group6.office_space_reservation.ai.port.ResourceQueryPort;
import mini_project_group6.office_space_reservation.ai.port.ResourceType;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.AvailableResourceDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingItemDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingItemRequest;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingResultDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingSummaryDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelPreviewDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelResultDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CreateBookingCommand;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.MemberStatusDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.PenaltyRecordDto;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.member.MemberStatus;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationCreateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationResponse;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationService;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

/**
 * 백엔드 실제 JPA 도메인(Member, Room, Equipment, Reservation)을 AI Port에 연결하는 어댑터. - lite 프로필(DB 없는 벤치마크
 * 전용)을 제외한 test(H2)·prod(MariaDB) 환경에서 자동 활성화됩니다. - 백엔드 도메인 코드를 수정하지 않고 Port 인터페이스를 통해 안전하게 연동합니다.
 */
@Service
@Primary
@Profile("!lite")
@RequiredArgsConstructor
public class BackendWorkspaceAdapter
        implements MemberStatusPort, ResourceQueryPort, BookingQueryPort, BookingCommandPort {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final List<ReservationStatus> OCCUPIED_STATUSES =
            List.of(ReservationStatus.CONFIRMED, ReservationStatus.CHECKED_IN);

    private final MemberRepository memberRepository;
    private final RoomRepository roomRepository;
    private final EquipmentRepository equipmentRepository;
    private final ReservationRepository reservationRepository;
    private final ReservationService reservationService;
    private final ObjectMapper objectMapper;

    private final Cache<String, BookingResultDto> createIdempotency =
            Caffeine.newBuilder()
                    .expireAfterWrite(Duration.ofMinutes(10))
                    .maximumSize(1_000)
                    .build();

    private final Cache<String, CancelResultDto> cancelIdempotency =
            Caffeine.newBuilder()
                    .expireAfterWrite(Duration.ofMinutes(10))
                    .maximumSize(1_000)
                    .build();

    @Override
    @Transactional(readOnly = true)
    public MemberStatusDto getMemberStatus(Long userId) {
        Member member =
                memberRepository
                        .findById(userId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."));

        LocalDateTime now = LocalDateTime.now(KST);
        boolean active = member.getStatus() == MemberStatus.ACTIVE;
        boolean suspended =
                member.getSuspendedUntil() != null && now.isBefore(member.getSuspendedUntil());

        return new MemberStatusDto(
                member.getMemberId(),
                member.getUsername(),
                MemberTier.valueOf(member.getGrade().name()),
                0,
                member.getNoShowCount(),
                member.getSuspendedUntil(),
                active && !suspended);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PenaltyRecordDto> getPenaltyHistory(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 10));
        return reservationRepository.findReservationsByMemberId(userId).stream()
                .filter(r -> r.getStatus() == ReservationStatus.NO_SHOW)
                .limit(safeLimit)
                .map(r ->
                        new PenaltyRecordDto(
                                "NO_SHOW", r.getRoom().getName() + " 미입실 (노쇼)", r.getStartAt()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AvailableResourceDto> findAvailableResources(
            LocalDate date, LocalTime startTime, LocalTime endTime, ResourceType typeFilter) {
        LocalDateTime startAt = LocalDateTime.of(date, startTime);
        LocalDateTime endAt = LocalDateTime.of(date, endTime);

        List<AvailableResourceDto> result = new ArrayList<>();

        if (typeFilter == null
                || typeFilter == ResourceType.SEAT
                || typeFilter == ResourceType.ROOM) {
            Set<Long> reservedRoomIds =
                    new HashSet<>(
                            reservationRepository.findReservedRoomIds(
                                    startAt, endAt, OCCUPIED_STATUSES));

            for (Room room : roomRepository.findAllByIsActiveTrue()) {
                if (reservedRoomIds.contains(room.getId())) {
                    continue;
                }
                ResourceType mappedType = toResourceType(room.getRoomType());
                if (typeFilter != null && mappedType != typeFilter) {
                    continue;
                }
                result.add(
                        new AvailableResourceDto(
                                room.getId(),
                                room.getName(),
                                mappedType,
                                room.getCapacity(),
                                1,
                                toHourlyAmount(room.getPricePer30min())));
            }
        }

        if (typeFilter == null || typeFilter == ResourceType.EQUIPMENT) {
            for (Equipment eq : equipmentRepository.findAllByIsActiveTrue()) {
                if (eq.getTotalQuantity() == null || eq.getTotalQuantity() <= 0) {
                    continue;
                }
                result.add(
                        new AvailableResourceDto(
                                eq.getId(),
                                eq.getName(),
                                ResourceType.EQUIPMENT,
                                0,
                                eq.getTotalQuantity(),
                                toHourlyAmount(eq.getPricePer30min())));
            }
        }

        result.sort(Comparator.comparing(AvailableResourceDto::resourceId));
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingSummaryDto> getMyBookings(
            Long userId, String statusFilter, LocalDate from, LocalDate to, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 10));
        return reservationRepository.findReservationsByMemberId(userId).stream()
                .filter(r ->
                        statusFilter == null
                                || statusFilter.isBlank()
                                || r.getStatus().name().equalsIgnoreCase(statusFilter))
                .filter(r -> from == null || !r.getStartAt().toLocalDate().isBefore(from))
                .filter(r -> to == null || !r.getStartAt().toLocalDate().isAfter(to))
                .limit(safeLimit)
                .map(r -> {
                    Room room = r.getRoom();
                    BookingItemDto item =
                            new BookingItemDto(
                                    room.getId(),
                                    room.getName(),
                                    toResourceType(room.getRoomType()),
                                    1);
                    return new BookingSummaryDto(
                            r.getId(),
                            List.of(item),
                            r.getStartAt(),
                            r.getEndAt(),
                            r.getTotalAmount().intValue(),
                            r.getStatus().name());
                })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CancelPreviewDto previewCancel(Long userId, Long bookingId) {
        Optional<Reservation> opt = reservationRepository.findOwnedReservation(bookingId, userId);
        if (opt.isEmpty()) {
            return new CancelPreviewDto(bookingId, false, 0, 0, 0, "BOOKING_NOT_FOUND");
        }
        Reservation r = opt.get();
        int paid = r.getTotalAmount().intValue();

        if (r.getStatus() != ReservationStatus.CONFIRMED
                && r.getStatus() != ReservationStatus.PENDING_PAYMENT) {
            return new CancelPreviewDto(
                    bookingId, false, paid, 0, 0, "INVALID_STATUS: " + r.getStatus().name());
        }

        LocalDateTime now = LocalDateTime.now(KST);
        if (!now.isBefore(r.getStartAt())) {
            return new CancelPreviewDto(bookingId, false, paid, 0, paid, "예약 시작 시각 이후에는 일반 취소 불가");
        }

        if (r.getStatus() == ReservationStatus.PENDING_PAYMENT || paid == 0) {
            return new CancelPreviewDto(bookingId, true, 0, 0, 0, "결제 전/무료 예약 취소 (환불 대상 금액 없음)");
        }

        boolean isSameDay = now.toLocalDate().equals(r.getStartAt().toLocalDate());
        long hoursUntilStart = Duration.between(now, r.getStartAt()).toHours();
        int refundable = (!isSameDay && hoursUntilStart >= 24) ? paid : 0;
        int penalty = paid - refundable;
        String reason =
                refundable > 0 ? "예약 시작 24시간 이상 전 취소 (100% 전액 환불)" : "예약 당일 또는 24시간 미만 취소 (환불 불가)";

        return new CancelPreviewDto(bookingId, true, paid, refundable, penalty, reason);
    }

    @Override
    public BookingResultDto createBooking(Long userId, CreateBookingCommand command) {
        if (command.idempotencyKey() != null) {
            BookingResultDto cached = createIdempotency.getIfPresent(command.idempotencyKey());
            if (cached != null) {
                return cached;
            }
        }

        if (command.items() == null || command.items().isEmpty()) {
            return new BookingResultDto(false, null, 0, 0, "INVALID_ITEMS", "예약할 자원이 비어 있습니다.");
        }

        // 현재 백엔드 ReservationService는 공간(Room/Seat) 단건 예약을 지원합니다.
        Long targetRoomId = resolvePrimaryRoomId(command.items());
        if (targetRoomId == null) {
            return new BookingResultDto(
                    false,
                    null,
                    0,
                    0,
                    "EQUIPMENT_REQUIRES_ROOM",
                    "공용 장비는 회의실 예약 없이 단독 대여할 수 없습니다.");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("roomId", targetRoomId);
        payload.put("title", "AI 에이전트 예약");
        payload.put("attendeeCount", 1);
        payload.put("startAt", command.startAt());
        payload.put("endAt", command.endAt());
        ReservationCreateRequest req =
                objectMapper.convertValue(payload, ReservationCreateRequest.class);

        try {
            ReservationResponse res = reservationService.createReservation(userId, req);
            int amount = res.getTotalAmount() != null ? res.getTotalAmount().intValue() : 0;
            String msg =
                    (res.getStatus() == ReservationStatus.CONFIRMED)
                            ? "예약이 확정되었습니다."
                            : "예약 신청이 완료되었습니다 (결제 대기 상태, 결제 예정 금액: " + amount + "원).";
            BookingResultDto result = new BookingResultDto(true, res.getId(), amount, 0, null, msg);
            if (command.idempotencyKey() != null) {
                createIdempotency.put(command.idempotencyKey(), result);
            }
            return result;
        } catch (ResponseStatusException ex) {
            return new BookingResultDto(
                    false,
                    null,
                    0,
                    0,
                    mapErrorCode(ex),
                    ex.getReason() != null ? ex.getReason() : ex.getMessage());
        }
    }

    @Override
    public CancelResultDto cancelBooking(Long userId, String idempotencyKey, Long bookingId) {
        if (idempotencyKey != null) {
            CancelResultDto cached = cancelIdempotency.getIfPresent(idempotencyKey);
            if (cached != null) {
                return cached;
            }
        }

        CancelPreviewDto preview = previewCancel(userId, bookingId);
        if (!preview.cancellable()) {
            return new CancelResultDto(
                    false, bookingId, 0, 0, "CANCEL_NOT_ALLOWED", preview.reason());
        }

        try {
            reservationService.cancelReservation(userId, bookingId);
            CancelResultDto result =
                    new CancelResultDto(
                            true,
                            bookingId,
                            preview.refundableAmount(),
                            0,
                            null,
                            "예약이 취소되었습니다. " + preview.reason());
            if (idempotencyKey != null) {
                cancelIdempotency.put(idempotencyKey, result);
            }
            return result;
        } catch (ResponseStatusException ex) {
            return new CancelResultDto(
                    false,
                    bookingId,
                    0,
                    0,
                    mapErrorCode(ex),
                    ex.getReason() != null ? ex.getReason() : ex.getMessage());
        }
    }

    private Long resolvePrimaryRoomId(List<BookingItemRequest> items) {
        for (BookingItemRequest item : items) {
            if (roomRepository.findByIdAndIsActiveTrue(item.resourceId()).isPresent()) {
                return item.resourceId();
            }
        }
        return null;
    }

    private ResourceType toResourceType(RoomType roomType) {
        return (roomType == RoomType.SEAT) ? ResourceType.SEAT : ResourceType.ROOM;
    }

    private int toHourlyAmount(BigDecimal pricePer30min) {
        if (pricePer30min == null) {
            return 0;
        }
        return pricePer30min.multiply(BigDecimal.valueOf(2)).intValue();
    }

    private String mapErrorCode(ResponseStatusException ex) {
        String reason = ex.getReason() != null ? ex.getReason() : "";
        if (reason.contains("정지")) return "USER_SUSPENDED";
        if (reason.contains("이미 예약")) return "TIME_CONFLICT";
        if (reason.contains("운영시간") || reason.contains("이미 시작")) return "PAST_TIME_OR_CLOSED";
        if (reason.contains("30분")) return "INVALID_TIME_UNIT";
        if (reason.contains("14일")) return "EXCEEDS_ADVANCE_WINDOW";
        if (reason.contains("5시간")) return "EXCEEDS_MAX_DURATION";
        if (ex.getStatusCode().value() == 404) return "NOT_FOUND";
        return "BOOKING_ERROR_" + ex.getStatusCode().value();
    }
}
