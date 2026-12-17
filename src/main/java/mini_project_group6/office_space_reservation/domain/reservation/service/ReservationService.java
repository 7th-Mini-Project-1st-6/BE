package mini_project_group6.office_space_reservation.domain.reservation.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.credit.service.CreditService;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.member.MemberStatus;
import mini_project_group6.office_space_reservation.domain.payment.entity.Payment;
import mini_project_group6.office_space_reservation.domain.payment.entity.PaymentStatus;
import mini_project_group6.office_space_reservation.domain.payment.repository.PaymentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationCreateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationEquipmentRequest;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationEquipmentResponse;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationResponse;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationUpdateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationEquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationEquipmentService.EquipmentSelection;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class ReservationService {

    private final ReservationRepository reservationRepository;
    private final RoomRepository roomRepository;
    private final MemberRepository memberRepository;
    private final ReservationEquipmentService reservationEquipmentService;
    private final ReservationEquipmentRepository reservationEquipmentRepository;
    private final PaymentRepository paymentRepository;
    private final CreditService creditService;

    // 운영 시간
    private static final LocalTime OPEN_TIME = LocalTime.of(9, 0);
    private static final LocalTime CLOSE_TIME = LocalTime.of(21, 0);
    // 운영정책 기준 시간대
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private static final int MAX_ADVANCE_DAYS = 14; // 최대 14일
    private static final int MAX_MEETING_MINUTES = 300; // 최대 5시간
    private static final int RESERVATION_UNIT = 30; // 30분 단위

    private static final List<ReservationStatus> OCCUPIED_STATUSES =
            List.of(ReservationStatus.CONFIRMED, ReservationStatus.CHECKED_IN);

    // 예약 신청
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReservationResponse createReservation(Long memberId, ReservationCreateRequest request) {

        Member member =
                memberRepository
                        .findMemberForUpdate(memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."));

        Room room =
                roomRepository
                        .findActiveRoomForUpdate(request.getRoomId())
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "회의실을 찾을 수 없습니다."));

        LocalDateTime now = LocalDateTime.now(KST);
        LocalDateTime startAt = request.getStartAt();
        LocalDateTime endAt = request.getEndAt();

        validateMember(member, now);
        validateReservationTime(room, startAt, endAt, now);
        validateCapacity(room, request.getAttendeeCount());

        validateOverlap(memberId, room.getId(), startAt, endAt);

        // 장비 대여 검증
        List<EquipmentSelection> equipmentSelections =
                reservationEquipmentService.validateEquipments(
                        room, request.getEquipments(), startAt, endAt, null);

        // 예약 신청 시점의 유효 회원 등급
        MemberGrade effectiveGrade = member.getEffectiveGrade(now);

        // 공간 이용 요금
        Long roomAmount = calculateAmount(effectiveGrade, room, startAt, endAt);

        // 장비 대여 요금
        Long equipmentAmount =
                reservationEquipmentService.calculateAmount(equipmentSelections, startAt, endAt);

        // 총 이용 요금
        Long totalAmount;
        try {
            totalAmount = Math.addExact(roomAmount, equipmentAmount);
        } catch (ArithmeticException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약 요금이 허용 범위를 초과했습니다.", e);
        }

        Reservation reservation =
                new Reservation(
                        member,
                        room,
                        request.getTitle(),
                        request.getAttendeeCount(),
                        startAt,
                        endAt,
                        effectiveGrade,
                        totalAmount);

        // 무료 예약은 결제 없이 확정
        if (totalAmount == 0L) {
            reservation.confirm(now);
        }

        // 예약 저장
        Reservation savedReservation = reservationRepository.saveAndFlush(reservation);

        // 대여 장비 저장
        for (EquipmentSelection selection : equipmentSelections) {

            ReservationEquipment reservationEquipment =
                    new ReservationEquipment(
                            savedReservation, selection.equipment(), selection.quantity());

            reservationEquipmentRepository.save(reservationEquipment);
        }

        return toResponse(savedReservation);
    }

    // 예약 변경
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReservationResponse updateReservation(
            Long memberId, Long reservationId, ReservationUpdateRequest request) {

        Member member =
                memberRepository
                        .findMemberForUpdate(memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."));

        Reservation reservation =
                reservationRepository
                        .findReservationForUpdate(reservationId, memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."));

        Long roomId = request.roomId() != null ? request.roomId() : reservation.getRoom().getId();

        Room room =
                roomRepository
                        .findActiveRoomForUpdate(roomId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "공간을 찾을 수 없습니다."));

        LocalDateTime now = LocalDateTime.now(KST);

        String title = request.title() != null ? request.title() : reservation.getTitle();

        Integer attendeeCount =
                request.attendeeCount() != null
                        ? request.attendeeCount()
                        : reservation.getAttendeeCount();

        LocalDateTime startAt =
                request.startAt() != null ? request.startAt() : reservation.getStartAt();

        LocalDateTime endAt = request.endAt() != null ? request.endAt() : reservation.getEndAt();

        // 회원 상태 및 이용 정지 여부 검증
        validateMember(member, now);

        // 예약 변경 가능 시간 검증
        validateReservationChangeTime(reservation.getStartAt(), startAt, now);

        // Pro 이용 종료 후 기존 무료 좌석 예약 변경 제한
        if (reservation.getStatus() == ReservationStatus.CONFIRMED
                && reservation.getPlanAtBooking() == MemberGrade.PRO
                && reservation.getRoom().getRoomType() == RoomType.SEAT
                && reservation.getTotalAmount() == 0L
                && !canUpdateProReservation(member, reservation, now)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Pro 이용 기간이 종료된 무료 좌석 예약은 변경할 수 없습니다. 취소만 가능합니다.");
        }

        validateReservationTime(room, startAt, endAt, now);
        validateCapacity(room, attendeeCount);

        validateUpdateOverlap(memberId, roomId, reservationId, startAt, endAt);

        // 변경된 장비 검증
        List<EquipmentSelection> equipmentSelections =
                reservationEquipmentService.validateUpdatedEquipments(
                        reservation, room, request.equipments(), startAt, endAt);

        boolean scheduleChanged =
                !roomId.equals(reservation.getRoom().getId())
                        || !startAt.equals(reservation.getStartAt())
                        || !endAt.equals(reservation.getEndAt());

        // 기존 장비 요금 계산
        long oldUnits =
                Duration.between(reservation.getStartAt(), reservation.getEndAt()).toMinutes() / 30;

        long oldEquipmentAmount =
                reservationEquipmentRepository.findAllByReservation_Id(reservationId).stream()
                        .map(item ->
                                Math.multiplyExact(
                                        Math.multiplyExact(
                                                item.getUnitPricePer30min(),
                                                item.getQuantity().longValue()),
                                        oldUnits))
                        .reduce(0L, Math::addExact);

        // 공간 이용 요금
        Long roomAmount;
        try {
            roomAmount =
                    scheduleChanged
                            ? calculateAmount(reservation.getPlanAtBooking(), room, startAt, endAt)
                            : Math.subtractExact(reservation.getTotalAmount(), oldEquipmentAmount);
        } catch (ArithmeticException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약 요금 계산 범위를 초과했습니다.", e);
        }

        // 변경된 장비 요금
        Long equipmentAmount =
                reservationEquipmentService.calculateAmount(equipmentSelections, startAt, endAt);

        // 총 이용 요금
        Long totalAmount;
        try {
            totalAmount = Math.addExact(roomAmount, equipmentAmount);
        } catch (ArithmeticException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약 요금이 허용 범위를 초과했습니다.", e);
        }

        // 예약 변경 전후 총 이용 요금은 동일해야 함
        if (!totalAmount.equals(reservation.getTotalAmount())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "요금이 달라지는 변경은 할 수 없습니다. 취소한 뒤 다시 예약해 주세요.");
        }

        try {
            reservation.update(room, title, attendeeCount, startAt, endAt, totalAmount, now);

            // 장비 변경사항 저장
            reservationEquipmentService.updateEquipments(reservation, equipmentSelections);

            if (reservation.getStatus() == ReservationStatus.PENDING_PAYMENT && totalAmount == 0L) {
                reservation.confirm(now);
            }
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }

        reservationRepository.flush();

        return toResponse(reservation);
    }

    // 예약 취소 및 환불
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelReservation(Long memberId, Long reservationId) {

        // 회원 잠금 및 조회
        Member member =
                memberRepository
                        .findMemberForUpdate(memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."));

        Reservation reservation =
                reservationRepository
                        .findReservationForUpdate(reservationId, memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."));

        LocalDateTime now = LocalDateTime.now(KST);

        ReservationStatus previousStatus = reservation.getStatus();

        try {
            // 예약 취소 가능 여부 확인 및 취소
            reservation.cancel(now);

        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }

        // 결제 완료된 유료 예약만 환불 검토
        if (previousStatus == ReservationStatus.CONFIRMED && reservation.getTotalAmount() > 0L) {

            Payment payment =
                    paymentRepository
                            .findByReservation_IdAndStatus(reservationId, PaymentStatus.PAID)
                            .orElseThrow(() ->
                                    new ResponseStatusException(
                                            HttpStatus.CONFLICT, "결제 완료 내역을 찾을 수 없습니다."));

            // 최초 예약 및 변경 이력 중 가장 이른 시작 시각 기준으로 환불
            if (isRefundEligible(reservation.getEarliestStartAt(), now)) {

                // 환불 요청
                payment.requestRefund();

                // 크레딧 반환 및 거래 원장 저장
                creditService.refundReservationCredit(member, reservation, payment.getAmount());

                // 환불 완료 처리
                payment.refund(now);
            }
        }
    }

    // 가장 이른 예약 시작 시각까지 24시간 이상 남은 경우 전액 반환
    static boolean isRefundEligible(LocalDateTime earliestStartAt, LocalDateTime now) {

        return !earliestStartAt.isBefore(now.plusHours(24));
    }

    // 체크인
    @Transactional
    public ReservationResponse checkInReservation(Long memberId, Long reservationId) {

        Reservation reservation =
                reservationRepository
                        .findReservationForUpdate(reservationId, memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."));

        try {
            reservation.checkIn(LocalDateTime.now(KST));
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }

        reservationRepository.flush();

        return toResponse(reservation);
    }

    // 본인 예약 목록 조회
    @Transactional(readOnly = true)
    public List<ReservationResponse> getReservations(Long memberId) {

        List<Reservation> reservations = reservationRepository.findReservationsByMemberId(memberId);

        if (reservations.isEmpty()) {
            return List.of();
        }

        List<Long> reservationIds = reservations.stream().map(Reservation::getId).toList();

        // 예약별 대여 장비 일괄 조회
        Map<Long, List<ReservationEquipment>> equipmentMap =
                reservationEquipmentRepository.findAllByReservation_IdIn(reservationIds).stream()
                        .collect(Collectors.groupingBy(item -> item.getReservation().getId()));

        return reservations.stream()
                .map(reservation ->
                        toResponse(
                                reservation,
                                equipmentMap.getOrDefault(reservation.getId(), List.of())))
                .toList();
    }

    // 본인 예약 상세 조회
    @Transactional(readOnly = true)
    public ReservationResponse getReservation(Long memberId, Long reservationId) {

        Reservation reservation =
                reservationRepository
                        .findOwnedReservation(reservationId, memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."));

        return toResponse(reservation);
    }

    // 결제 성공 전 예약 조건 재검증 및 확정
    @Transactional(propagation = Propagation.MANDATORY)
    public void confirmPaidReservation(Reservation reservation, Long memberId, LocalDateTime now) {

        if (reservation.getStatus() != ReservationStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "결제할 수 없는 예약 상태입니다.");
        }

        // 회원 잠금 및 조회
        Member member =
                memberRepository
                        .findMemberForUpdate(memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."));

        // 회의실 잠금 및 조회
        Room room =
                roomRepository
                        .findActiveRoomForUpdate(reservation.getRoom().getId())
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "회의실을 찾을 수 없습니다."));

        // 회원 상태 검증
        validateMember(member, now);

        // 예약 조건 재검증
        validateReservationTime(room, reservation.getStartAt(), reservation.getEndAt(), now);

        validateCapacity(room, reservation.getAttendeeCount());

        validateOverlap(memberId, room.getId(), reservation.getStartAt(), reservation.getEndAt());

        // 기존 예약에 신청된 장비 목록 조회
        List<ReservationEquipmentRequest> equipmentRequests =
                reservationEquipmentRepository.findAllByReservation_Id(reservation.getId()).stream()
                        .map(item ->
                                new ReservationEquipmentRequest(
                                        item.getEquipment().getId(), item.getQuantity()))
                        .toList();

        // 장비 재고 재검증 및 잠금
        List<EquipmentSelection> equipmentSelections =
                reservationEquipmentService.validateEquipments(
                        room,
                        equipmentRequests,
                        reservation.getStartAt(),
                        reservation.getEndAt(),
                        reservation.getId());

        // 예약 확정 시점의 유효 회원 등급
        MemberGrade confirmedGrade = member.getEffectiveGrade(now);

        // 확정 시점의 총 이용 요금 재계산
        Long confirmedAmount;

        try {
            Long roomAmount =
                    calculateAmount(
                            confirmedGrade, room, reservation.getStartAt(), reservation.getEndAt());

            Long equipmentAmount =
                    reservationEquipmentService.calculateAmount(
                            equipmentSelections, reservation.getStartAt(), reservation.getEndAt());

            confirmedAmount = Math.addExact(roomAmount, equipmentAmount);

        } catch (ArithmeticException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약 요금이 허용 범위를 초과했습니다.", e);
        }

        // 사용자에게 안내된 신청 금액과 확정 시점 요금 비교
        if (!confirmedAmount.equals(reservation.getTotalAmount())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "예약 요금이 변경되었습니다. 취소한 뒤 다시 예약해 주세요.");
        }

        // 기존 신청 장비의 단가와 현재 단가 비교
        Map<Long, Long> originalEquipmentPrices =
                reservationEquipmentRepository.findAllByReservation_Id(reservation.getId()).stream()
                        .collect(
                                Collectors.toMap(
                                        item -> item.getEquipment().getId(),
                                        ReservationEquipment::getUnitPricePer30min));

        for (EquipmentSelection selection : equipmentSelections) {

            Long originalPrice = originalEquipmentPrices.get(selection.equipment().getId());

            if (!selection.unitPricePer30min().equals(originalPrice)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "장비 이용 요금이 변경되었습니다. 취소한 뒤 다시 예약해 주세요.");
            }
        }

        // 확정 시점의 회원 등급을 저장하여 예약 확정
        reservation.confirm(now, confirmedGrade);

        reservationRepository.flush();
    }

    // 회원 상태 및 예약 정지 여부 검증
    private void validateMember(Member member, LocalDateTime now) {

        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "활성화된 회원만 예약할 수 있습니다.");
        }

        member.resetNoShowIfNeeded(now);

        if (member.getSuspendedUntil() != null && now.isBefore(member.getSuspendedUntil())) {

            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "예약 이용 정지 기간입니다.");
        }
    }

    // 예약 시간 검증
    private void validateReservationTime(
            Room room, LocalDateTime startAt, LocalDateTime endAt, LocalDateTime now) {

        if (startAt == null || endAt == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약 시작 및 종료 시각을 입력해야 합니다.");
        }

        if (!endAt.isAfter(startAt)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "종료 시각은 시작 시각보다 늦어야 합니다.");
        }

        if (!startAt.isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "이미 시작한 시간대는 예약할 수 없습니다.");
        }

        if (!startAt.toLocalDate().equals(endAt.toLocalDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약 시작일과 종료일은 같아야 합니다.");
        }

        if (startAt.toLocalDate().isAfter(now.toLocalDate().plusDays(MAX_ADVANCE_DAYS))) {

            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약은 최대 14일 전부터 가능합니다.");
        }

        if (startAt.toLocalTime().isBefore(OPEN_TIME) || endAt.toLocalTime().isAfter(CLOSE_TIME)) {

            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "운영시간은 09:00부터 21:00까지입니다.");
        }

        if (!isValidTimeUnit(startAt) || !isValidTimeUnit(endAt)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약은 30분 단위로 가능합니다.");
        }

        long durationMinutes = Duration.between(startAt, endAt).toMinutes();

        if (durationMinutes < RESERVATION_UNIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "최소 예약 시간은 30분입니다.");
        }

        if (room.getRoomType() == RoomType.MEETING_ROOM && durationMinutes > MAX_MEETING_MINUTES) {

            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "회의실은 최대 5시간까지 예약할 수 있습니다.");
        }
    }

    // 정각 또는 30분 단위 확인
    private boolean isValidTimeUnit(LocalDateTime dateTime) {

        return dateTime.getMinute() % RESERVATION_UNIT == 0
                && dateTime.getSecond() == 0
                && dateTime.getNano() == 0;
    }

    // 수용 인원 검증
    private void validateCapacity(Room room, Integer attendeeCount) {

        if (attendeeCount == null || attendeeCount <= 0 || attendeeCount > room.getCapacity()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "예약 인원이 공간의 수용 가능 인원 범위를 벗어났습니다.");
        }
    }

    // 회원 및 회의실 중복 예약 검증
    private void validateOverlap(
            Long memberId, Long roomId, LocalDateTime startAt, LocalDateTime endAt) {

        if (reservationRepository.existsOverlappingMemberReservation(
                memberId, startAt, endAt, OCCUPIED_STATUSES)) {

            throw new ResponseStatusException(HttpStatus.CONFLICT, "해당 시간대에 이미 예약한 내역이 있습니다.");
        }

        if (reservationRepository.existsOverlappingRoomReservation(
                roomId, startAt, endAt, OCCUPIED_STATUSES)) {

            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 예약된 공간입니다.");
        }
    }

    // 예약 변경 중복 검사
    private void validateUpdateOverlap(
            Long memberId,
            Long roomId,
            Long reservationId,
            LocalDateTime startAt,
            LocalDateTime endAt) {

        if (reservationRepository.existsMemberOverlapExcludingReservation(
                memberId, reservationId, startAt, endAt, OCCUPIED_STATUSES)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "해당 시간대에 이미 예약한 내역이 있습니다.");
        }

        if (reservationRepository.existsRoomOverlapExcludingReservation(
                roomId, reservationId, startAt, endAt, OCCUPIED_STATUSES)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 예약된 공간입니다.");
        }
    }

    // 예약 변경은 기존 및 변경 후 시작까지 모두 24시간 이상 남아야 함
    private void validateReservationChangeTime(
            LocalDateTime oldStartAt, LocalDateTime newStartAt, LocalDateTime now) {

        LocalDateTime deadline = now.plusHours(24);

        if (oldStartAt.isBefore(deadline) || newStartAt.isBefore(deadline)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "기존 예약과 변경 후 예약 모두 시작까지 24시간 이상 남아 있어야 합니다.");
        }
    }

    // 기존 무료 좌석 예약이 현재 Pro 이용 기간에 확정되었는지 검증
    private boolean canUpdateProReservation(
            Member member, Reservation reservation, LocalDateTime now) {

        if (!member.isProActive(now)) {
            return false;
        }

        LocalDateTime confirmedAt = reservation.getConfirmedAt();

        return confirmedAt != null
                && !confirmedAt.isBefore(member.getProStartedAt())
                && confirmedAt.isBefore(member.getProExpiresAt());
    }

    // 예약 요금 계산
    private Long calculateAmount(
            MemberGrade grade, Room room, LocalDateTime startAt, LocalDateTime endAt) {

        // PRO 회원은 1인 좌석 무료
        if (grade == MemberGrade.PRO && room.getRoomType() == RoomType.SEAT) {
            return 0L;
        }

        long durationMinutes = Duration.between(startAt, endAt).toMinutes();
        long units = durationMinutes / RESERVATION_UNIT;

        long amount;
        try {
            amount = Math.multiplyExact(room.getPricePer30min(), units);
        } catch (ArithmeticException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약 요금이 허용 범위를 초과했습니다.", e);
        }

        if (amount <= 0L) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "유료 공간의 이용 요금이 올바르게 설정되지 않았습니다.");
        }

        return amount;
    }

    // 단일 예약 응답 변환
    private ReservationResponse toResponse(Reservation reservation) {

        List<ReservationEquipment> items =
                reservationEquipmentRepository.findAllByReservation_Id(reservation.getId());

        return toResponse(reservation, items);
    }

    // Entity → Response DTO
    private ReservationResponse toResponse(
            Reservation reservation, List<ReservationEquipment> items) {

        List<ReservationEquipmentResponse> equipments =
                items.stream()
                        .map(item ->
                                new ReservationEquipmentResponse(
                                        item.getEquipment().getId(),
                                        item.getEquipment().getName(),
                                        item.getQuantity(),
                                        item.getUnitPricePer30min()))
                        .toList();

        return new ReservationResponse(
                reservation.getId(),
                reservation.getMember().getMemberId(),
                reservation.getRoom().getId(),
                reservation.getRoom().getName(),
                reservation.getRoom().getRoomType(),
                reservation.getTitle(),
                reservation.getAttendeeCount(),
                reservation.getStartAt(),
                reservation.getEndAt(),
                reservation.getStatus(),
                reservation.getPlanAtBooking(),
                reservation.getTotalAmount(),
                reservation.getConfirmedAt(),
                reservation.getCheckedInAt(),
                reservation.getCancelledAt(),
                reservation.getCreatedAt(),
                reservation.getUpdatedAt(),
                equipments);
    }
}
