package mini_project_group6.office_space_reservation.domain.reservation.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationCreateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationResponse;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationUpdateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationService;
import mini_project_group6.office_space_reservation.member.MemberRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/reservations")
@RequiredArgsConstructor
public class ReservationController {

    private final ReservationService reservationService;
    private final MemberRepository memberRepository;

    // 예약 신청
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse createReservation(
            Authentication authentication, @Valid @RequestBody ReservationCreateRequest request) {

        Long memberId = getCurrentMemberId(authentication);

        return reservationService.createReservation(memberId, request);
    }

    // 예약 변경
    @PatchMapping("/{reservationId}")
    public ResponseEntity<ReservationResponse> updateReservation(
            @PathVariable Long reservationId,
            @Valid @RequestBody ReservationUpdateRequest request,
            Authentication authentication) {

        Long memberId = getCurrentMemberId(authentication);

        return ResponseEntity.ok(
                reservationService.updateReservation(memberId, reservationId, request));
    }

    // 예약 취소
    @DeleteMapping("/{reservationId}")
    public ResponseEntity<Void> cancelReservation(
            @PathVariable Long reservationId, Authentication authentication) {

        Long memberId = getCurrentMemberId(authentication);

        reservationService.cancelReservation(memberId, reservationId);

        return ResponseEntity.noContent().build();
    }

    // 체크인
    @PostMapping("/{reservationId}/check-in")
    public ResponseEntity<ReservationResponse> checkInReservation(
            @PathVariable Long reservationId, Authentication authentication) {

        Long memberId = getCurrentMemberId(authentication);

        return ResponseEntity.ok(reservationService.checkInReservation(memberId, reservationId));
    }

    // 본인 예약 목록 조회
    @GetMapping
    public List<ReservationResponse> getReservations(Authentication authentication) {

        Long memberId = getCurrentMemberId(authentication);

        return reservationService.getReservations(memberId);
    }

    // 본인 예약 상세 조회
    @GetMapping("/{reservationId}")
    public ReservationResponse getReservation(
            Authentication authentication, @PathVariable Long reservationId) {

        Long memberId = getCurrentMemberId(authentication);

        return reservationService.getReservation(memberId, reservationId);
    }

    // 로그인한 회원 ID 조회
    private Long getCurrentMemberId(Authentication authentication) {

        if (authentication == null
                || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {

            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다.");
        }

        return memberRepository
                .findByUsername(authentication.getName())
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.UNAUTHORIZED, "인증된 회원 정보를 찾을 수 없습니다."))
                .getMemberId();
    }
}
