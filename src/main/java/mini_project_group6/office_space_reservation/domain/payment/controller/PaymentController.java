package mini_project_group6.office_space_reservation.domain.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.payment.dto.PaymentResponse;
import mini_project_group6.office_space_reservation.domain.payment.service.PaymentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Tag(name = "결제")
@RestController
@RequestMapping("/api/reservations")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final MemberRepository memberRepository;

    @Operation(summary = "예약 결제", description = "결제 대기 상태인 본인 예약의 요금을 보유 크레딧에서 차감하고 예약을 확정합니다.")
    @PostMapping("/{reservationId}/payment")
    public ResponseEntity<PaymentResponse> payReservation(
            @PathVariable Long reservationId, Authentication authentication) {

        Long memberId = getCurrentMemberId(authentication);

        return ResponseEntity.ok(paymentService.payReservation(memberId, reservationId));
    }

    @Operation(summary = "본인 예약의 결제 내역 조회")
    @GetMapping("/{reservationId}/payments")
    public List<PaymentResponse> getPayments(
            @PathVariable Long reservationId, Authentication authentication) {

        Long memberId = getCurrentMemberId(authentication);

        return paymentService.getPayments(memberId, reservationId);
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
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED, "인증된 회원 정보를 찾을 수 없습니다."))
                .getMemberId();
    }
}
