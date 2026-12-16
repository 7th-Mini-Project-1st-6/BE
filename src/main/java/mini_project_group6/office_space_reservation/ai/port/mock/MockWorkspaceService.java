package mini_project_group6.office_space_reservation.ai.port.mock;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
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
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Service;

/**
 * 개발 및 벤치마크용 인메모리 Mock 백엔드 구현체. 백엔드 팀의 실제 BookingCommandPort 구현체가 등록되기 전까지 자동 fallback 빈으로 동작해 타 팀원
 * 환경에서도 빈 누락 없이 기동됩니다.
 */
@Service
@ConditionalOnMissingBean(BookingCommandPort.class)
public class MockWorkspaceService
        implements MemberStatusPort, ResourceQueryPort, BookingQueryPort, BookingCommandPort {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalTime OPEN_TIME = LocalTime.of(9, 0);
    private static final LocalTime CLOSE_TIME = LocalTime.of(21, 0);

    private final ReentrantLock txLock = new ReentrantLock();
    private final AtomicLong bookingIdSeq = new AtomicLong(1000L);

    private final Map<Long, MockMember> members = new ConcurrentHashMap<>();
    private final Map<Long, List<PenaltyRecordDto>> penalties = new ConcurrentHashMap<>();
    private final Map<Long, MockResource> resources = new ConcurrentHashMap<>();
    private final Map<Long, MockBooking> bookings = new ConcurrentHashMap<>();
    private final Map<String, BookingResultDto> createIdempotency = new ConcurrentHashMap<>();
    private final Map<String, CancelResultDto> cancelIdempotency = new ConcurrentHashMap<>();

    public MockWorkspaceService() {
        resetFixtures();
    }

    public void resetFixtures() {
        txLock.lock();
        try {
            members.clear();
            penalties.clear();
            resources.clear();
            bookings.clear();
            createIdempotency.clear();
            cancelIdempotency.clear();

            LocalDateTime now = LocalDateTime.now(KST);

            // 회원 1: BASIC, 잔액 50,000원, 노쇼 2회 (예약 가능)
            members.put(1L, new MockMember(1L, "김기본", MemberTier.BASIC, 50_000, 2, null));
            penalties.put(
                    1L,
                    List.of(
                            new PenaltyRecordDto(
                                    "NO_SHOW", "6인실 A 미입실 (15분 경과)", now.minusDays(10)),
                            new PenaltyRecordDto(
                                    "NO_SHOW", "1인 좌석 미입실 (15분 경과)", now.minusDays(3))));

            // 회원 2: PRO, 잔액 100,000원, 노쇼 0회 (1인 좌석 무료)
            members.put(2L, new MockMember(2L, "이프로", MemberTier.PRO, 100_000, 0, null));
            penalties.put(2L, List.of());

            // 회원 3: BASIC, 잔액 30,000원, 노쇼 3회 (7일 정지 중)
            members.put(
                    3L, new MockMember(3L, "박정지", MemberTier.BASIC, 30_000, 3, now.plusDays(5)));
            penalties.put(
                    3L,
                    List.of(
                            new PenaltyRecordDto("NO_SHOW", "10인실 미입실", now.minusDays(12)),
                            new PenaltyRecordDto("NO_SHOW", "6인실 A 미입실", now.minusDays(6)),
                            new PenaltyRecordDto(
                                    "SUSPENDED", "노쇼 3회 누적으로 7일간 예약 정지", now.minusDays(2))));

            // 자원 등록 (operating-policy.md v1.2 기준)
            resources.put(
                    101L, new MockResource(101L, "1인 좌석 (오픈존)", ResourceType.SEAT, 1, 10, 2_000));
            resources.put(201L, new MockResource(201L, "6인실 A", ResourceType.ROOM, 6, 1, 10_000));
            resources.put(202L, new MockResource(202L, "10인실 B", ResourceType.ROOM, 10, 1, 18_000));
            resources.put(
                    203L, new MockResource(203L, "20인실 대회의실", ResourceType.ROOM, 20, 1, 30_000));
            resources.put(
                    301L, new MockResource(301L, "빔프로젝터", ResourceType.EQUIPMENT, 0, 3, 3_000));
            resources.put(
                    302L, new MockResource(302L, "화상회의 카메라", ResourceType.EQUIPMENT, 0, 2, 4_000));
            resources.put(
                    303L,
                    new MockResource(303L, "Mac 젠더 (USB-C)", ResourceType.EQUIPMENT, 0, 5, 1_000));

            // 기존 확정 예약 샘플 (회원 1: 이틀 뒤 14:00~16:00 6인실 A -> 24시간 전이라 100% 환불 대상)
            LocalDateTime futureStart = now.toLocalDate().plusDays(2).atTime(14, 0);
            bookings.put(
                    1001L,
                    new MockBooking(
                            1001L,
                            1L,
                            List.of(new BookingItemDto(201L, "6인실 A", ResourceType.ROOM, 1)),
                            futureStart,
                            futureStart.plusHours(2),
                            20_000,
                            "CONFIRMED"));

            // 회원 1: 오늘/내일 임박 예약 (6시간 뒤 -> 24시간 미만이라 환불 불가 대상)
            LocalDateTime soonStart = now.plusHours(6).withMinute(0).withSecond(0).withNano(0);
            if (soonStart.toLocalTime().isBefore(OPEN_TIME)
                    || soonStart.toLocalTime().isAfter(LocalTime.of(19, 0))) {
                soonStart = now.toLocalDate().plusDays(1).atTime(10, 0);
            }
            bookings.put(
                    1002L,
                    new MockBooking(
                            1002L,
                            1L,
                            List.of(new BookingItemDto(101L, "1인 좌석 (오픈존)", ResourceType.SEAT, 1)),
                            soonStart,
                            soonStart.plusHours(2),
                            4_000,
                            "CONFIRMED"));
            bookingIdSeq.set(1002L);
        } finally {
            txLock.unlock();
        }
    }

    @Override
    public MemberStatusDto getMemberStatus(Long userId) {
        MockMember m = members.getOrDefault(userId, members.get(1L));
        boolean suspended =
                m.suspendedUntil != null && m.suspendedUntil.isAfter(LocalDateTime.now(KST));
        return new MemberStatusDto(
                m.userId,
                m.name,
                m.tier,
                m.balanceAmount,
                m.noShowCount,
                m.suspendedUntil,
                !suspended);
    }

    @Override
    public List<PenaltyRecordDto> getPenaltyHistory(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 10));
        return penalties.getOrDefault(userId, List.of()).stream().limit(safeLimit).toList();
    }

    @Override
    public List<AvailableResourceDto> findAvailableResources(
            LocalDate date, LocalTime startTime, LocalTime endTime, ResourceType typeFilter) {
        LocalDateTime startAt = LocalDateTime.of(date, startTime);
        LocalDateTime endAt = LocalDateTime.of(date, endTime);

        return resources.values().stream()
                .filter(r -> typeFilter == null || r.type == typeFilter)
                .map(r -> {
                    int used = countReservedQuantity(r.resourceId, startAt, endAt);
                    int available = Math.max(0, r.totalQuantity - used);
                    return new AvailableResourceDto(
                            r.resourceId, r.name, r.type, r.capacity, available, r.hourlyAmount);
                })
                .filter(dto -> dto.availableQuantity() > 0)
                .sorted(Comparator.comparing(AvailableResourceDto::resourceId))
                .toList();
    }

    @Override
    public List<BookingSummaryDto> getMyBookings(
            Long userId, String statusFilter, LocalDate from, LocalDate to, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 10));
        return bookings.values().stream()
                .filter(b -> b.userId.equals(userId))
                .filter(b ->
                        statusFilter == null
                                || statusFilter.isBlank()
                                || b.status.equalsIgnoreCase(statusFilter))
                .filter(b -> from == null || !b.startAt.toLocalDate().isBefore(from))
                .filter(b -> to == null || !b.startAt.toLocalDate().isAfter(to))
                .sorted(Comparator.comparing(b -> b.startAt))
                .limit(safeLimit)
                .map(b ->
                        new BookingSummaryDto(
                                b.bookingId, b.items, b.startAt, b.endAt, b.paidAmount, b.status))
                .toList();
    }

    @Override
    public CancelPreviewDto previewCancel(Long userId, Long bookingId) {
        MockBooking b = bookings.get(bookingId);
        if (b == null || !b.userId.equals(userId)) {
            return new CancelPreviewDto(bookingId, false, 0, 0, 0, "BOOKING_NOT_FOUND");
        }
        if (!"CONFIRMED".equals(b.status)) {
            return new CancelPreviewDto(
                    bookingId, false, b.paidAmount, 0, 0, "INVALID_STATUS: " + b.status);
        }
        LocalDateTime now = LocalDateTime.now(KST);
        if (!now.isBefore(b.startAt)) {
            return new CancelPreviewDto(
                    bookingId, false, b.paidAmount, 0, b.paidAmount, "예약 시작 시각 이후에는 일반 취소 불가");
        }
        boolean isSameDay = now.toLocalDate().equals(b.startAt.toLocalDate());
        long hoursUntilStart = Duration.between(now, b.startAt).toHours();
        int refundable = (!isSameDay && hoursUntilStart >= 24) ? b.paidAmount : 0;
        int penalty = b.paidAmount - refundable;
        String reason =
                refundable > 0 ? "예약 시작 24시간 이상 전 취소 (100% 전액 환불)" : "예약 당일 또는 24시간 미만 취소 (환불 불가)";
        return new CancelPreviewDto(bookingId, true, b.paidAmount, refundable, penalty, reason);
    }

    @Override
    public BookingResultDto createBooking(Long userId, CreateBookingCommand cmd) {
        txLock.lock();
        try {
            if (cmd.idempotencyKey() != null
                    && createIdempotency.containsKey(cmd.idempotencyKey())) {
                return createIdempotency.get(cmd.idempotencyKey());
            }

            MockMember m = members.get(userId);
            if (m == null) {
                return failBooking(0, "MEMBER_NOT_FOUND", "회원 정보를 찾을 수 없습니다.");
            }
            LocalDateTime now = LocalDateTime.now(KST);
            if (m.suspendedUntil != null && m.suspendedUntil.isAfter(now)) {
                return failBooking(m.balanceAmount, "USER_SUSPENDED", "노쇼 누적으로 예약 정지 상태입니다.");
            }
            if (cmd.items() == null || cmd.items().isEmpty()) {
                return failBooking(m.balanceAmount, "INVALID_ITEMS", "예약할 자원이 비어 있습니다.");
            }

            // 운영시간 / 30분 단위 / 14일 사전 예약 / 과거 시각 검증
            if (!cmd.startAt().isAfter(now)) {
                return failBooking(m.balanceAmount, "PAST_TIME_OR_CLOSED", "이미 지난 시간은 예약할 수 없습니다.");
            }
            if (cmd.startAt().toLocalDate().isAfter(now.toLocalDate().plusDays(14))) {
                return failBooking(
                        m.balanceAmount, "EXCEEDS_ADVANCE_WINDOW", "예약은 최대 14일 전부터 신청 가능합니다.");
            }
            if (!cmd.startAt().toLocalDate().equals(cmd.endAt().toLocalDate())
                    || cmd.startAt().toLocalTime().isBefore(OPEN_TIME)
                    || cmd.endAt().toLocalTime().isAfter(CLOSE_TIME)) {
                return failBooking(
                        m.balanceAmount,
                        "PAST_TIME_OR_CLOSED",
                        "기본 운영시간(09:00~21:00) 내에서만 예약 가능합니다.");
            }
            long minutes = Duration.between(cmd.startAt(), cmd.endAt()).toMinutes();
            if (minutes < 30 || minutes % 30 != 0) {
                return failBooking(
                        m.balanceAmount, "INVALID_TIME_UNIT", "예약은 최소 30분 이상, 30분 단위로만 가능합니다.");
            }

            // 사용자 본인 시간 겹침 검증 (동시 1건 제한)
            boolean userOverlap =
                    bookings.values().stream()
                            .filter(b -> b.userId.equals(userId) && "CONFIRMED".equals(b.status))
                            .anyMatch(
                                    b -> overlaps(b.startAt, b.endAt, cmd.startAt(), cmd.endAt()));
            if (userOverlap) {
                return failBooking(
                        m.balanceAmount,
                        "USER_OVERLAP_BOOKING",
                        "이용 시간이 겹치는 예약은 동시에 1건만 보유할 수 있습니다.");
            }

            boolean hasRoom = false;
            boolean hasEquipment = false;
            int totalAmount = 0;
            List<BookingItemDto> resolvedItems = new ArrayList<>();

            for (BookingItemRequest req : cmd.items()) {
                MockResource r = resources.get(req.resourceId());
                if (r == null || req.quantity() <= 0) {
                    return failBooking(
                            m.balanceAmount,
                            "RESOURCE_NOT_FOUND",
                            "존재하지 않는 자원입니다: " + req.resourceId());
                }
                if (r.type == ResourceType.ROOM) hasRoom = true;
                if (r.type == ResourceType.EQUIPMENT) hasEquipment = true;
                if (r.type != ResourceType.SEAT && minutes > 300) {
                    return failBooking(
                            m.balanceAmount,
                            "EXCEEDS_MAX_DURATION",
                            "회의실과 공용 장비는 1회 최대 5시간까지 이용 가능합니다.");
                }
                int used = countReservedQuantity(r.resourceId, cmd.startAt(), cmd.endAt());
                if (used + req.quantity() > r.totalQuantity) {
                    String code =
                            (r.type == ResourceType.EQUIPMENT)
                                    ? "INSUFFICIENT_STOCK"
                                    : "TIME_CONFLICT";
                    return failBooking(m.balanceAmount, code, r.name + "의 해당 시간대 잔여 수량이 부족합니다.");
                }

                // Pro 회원 1인 좌석 무료 정책 반영
                boolean isFreeProSeat = (m.tier == MemberTier.PRO && r.type == ResourceType.SEAT);
                int itemCost =
                        isFreeProSeat
                                ? 0
                                : (int) ((r.hourlyAmount * minutes) / 60L) * req.quantity();
                totalAmount += itemCost;
                resolvedItems.add(new BookingItemDto(r.resourceId, r.name, r.type, req.quantity()));
            }

            if (hasEquipment && !hasRoom) {
                return failBooking(
                        m.balanceAmount,
                        "EQUIPMENT_REQUIRES_ROOM",
                        "공용 장비는 회의실 예약 없이 단독 대여할 수 없습니다.");
            }
            if (cmd.expectedAmount() != null && cmd.expectedAmount() != totalAmount) {
                return failBooking(
                        m.balanceAmount, "PRICE_CHANGED", "예상 요금과 실제 요금이 다릅니다. 다시 확인해 주세요.");
            }
            if (m.balanceAmount < totalAmount) {
                return failBooking(m.balanceAmount, "INSUFFICIENT_BALANCE", "결제 잔액이 부족합니다.");
            }

            m.balanceAmount -= totalAmount;
            long newId = bookingIdSeq.incrementAndGet();
            bookings.put(
                    newId,
                    new MockBooking(
                            newId,
                            userId,
                            resolvedItems,
                            cmd.startAt(),
                            cmd.endAt(),
                            totalAmount,
                            "CONFIRMED"));

            BookingResultDto result =
                    new BookingResultDto(
                            true, newId, totalAmount, m.balanceAmount, null, "예약이 확정되었습니다.");
            if (cmd.idempotencyKey() != null) {
                createIdempotency.put(cmd.idempotencyKey(), result);
            }
            return result;
        } finally {
            txLock.unlock();
        }
    }

    @Override
    public CancelResultDto cancelBooking(Long userId, String idempotencyKey, Long bookingId) {
        txLock.lock();
        try {
            if (idempotencyKey != null && cancelIdempotency.containsKey(idempotencyKey)) {
                return cancelIdempotency.get(idempotencyKey);
            }
            CancelPreviewDto preview = previewCancel(userId, bookingId);
            MockMember m = members.get(userId);
            int balance = (m != null) ? m.balanceAmount : 0;

            if (!preview.cancellable()) {
                return new CancelResultDto(
                        false, bookingId, 0, balance, "CANCEL_NOT_ALLOWED", preview.reason());
            }

            MockBooking b = bookings.get(bookingId);
            b.status = "CANCELLED";
            if (m != null) {
                m.balanceAmount += preview.refundableAmount();
                balance = m.balanceAmount;
            }

            CancelResultDto result =
                    new CancelResultDto(
                            true,
                            bookingId,
                            preview.refundableAmount(),
                            balance,
                            null,
                            "예약이 취소되었습니다. " + preview.reason());
            if (idempotencyKey != null) {
                cancelIdempotency.put(idempotencyKey, result);
            }
            return result;
        } finally {
            txLock.unlock();
        }
    }

    private int countReservedQuantity(Long resourceId, LocalDateTime startAt, LocalDateTime endAt) {
        return bookings.values().stream()
                .filter(b -> "CONFIRMED".equals(b.status))
                .filter(b -> overlaps(b.startAt, b.endAt, startAt, endAt))
                .flatMap(b -> b.items.stream())
                .filter(item -> item.resourceId().equals(resourceId))
                .mapToInt(BookingItemDto::quantity)
                .sum();
    }

    private boolean overlaps(
            LocalDateTime s1, LocalDateTime e1, LocalDateTime s2, LocalDateTime e2) {
        return s1.isBefore(e2) && s2.isBefore(e1);
    }

    private BookingResultDto failBooking(int balance, String code, String msg) {
        return new BookingResultDto(false, null, 0, balance, code, msg);
    }

    private static class MockMember {
        final Long userId;
        final String name;
        final MemberTier tier;
        int balanceAmount;
        final int noShowCount;
        final LocalDateTime suspendedUntil;

        MockMember(
                Long userId,
                String name,
                MemberTier tier,
                int balanceAmount,
                int noShowCount,
                LocalDateTime suspendedUntil) {
            this.userId = userId;
            this.name = name;
            this.tier = tier;
            this.balanceAmount = balanceAmount;
            this.noShowCount = noShowCount;
            this.suspendedUntil = suspendedUntil;
        }
    }

    private record MockResource(
            Long resourceId,
            String name,
            ResourceType type,
            int capacity,
            int totalQuantity,
            int hourlyAmount) {}

    private static class MockBooking {
        final Long bookingId;
        final Long userId;
        final List<BookingItemDto> items;
        final LocalDateTime startAt;
        final LocalDateTime endAt;
        final int paidAmount;
        String status;

        MockBooking(
                Long bookingId,
                Long userId,
                List<BookingItemDto> items,
                LocalDateTime startAt,
                LocalDateTime endAt,
                int paidAmount,
                String status) {
            this.bookingId = bookingId;
            this.userId = userId;
            this.items = items;
            this.startAt = startAt;
            this.endAt = endAt;
            this.paidAmount = paidAmount;
            this.status = status;
        }
    }
}
