package mini_project_group6.office_space_reservation.domain.credit.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.auth.CustomUserDetails;
import mini_project_group6.office_space_reservation.domain.credit.dto.CreditBalanceResponse;
import mini_project_group6.office_space_reservation.domain.credit.dto.CreditChargeRequest;
import mini_project_group6.office_space_reservation.domain.credit.dto.CreditTransactionPageResponse;
import mini_project_group6.office_space_reservation.domain.credit.service.CreditService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "크레딧")
@RestController
@RequestMapping("/api/credits")
@RequiredArgsConstructor
public class CreditController {

    private final CreditService creditService;

    // 본인 크레딧 충전
    @Operation(summary = "크레딧 충전", description = "충전 후 보유 크레딧이 100,000을 초과할 수 없습니다.")
    @PostMapping("/charge")
    public CreditBalanceResponse chargeCredit(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @Valid @RequestBody CreditChargeRequest request) {

        return creditService.chargeCredit(userDetails.getMemberId(), request.amount());
    }

    // 본인 크레딧 잔액 조회
    @Operation(summary = "크레딧 잔액 조회")
    @GetMapping("/balance")
    public CreditBalanceResponse getBalance(
            @AuthenticationPrincipal CustomUserDetails userDetails) {

        return creditService.getBalance(userDetails.getMemberId());
    }

    // 본인 크레딧 거래 내역 페이징 조회
    @Operation(summary = "크레딧 거래 내역 조회", description = "본인의 크레딧 거래 내역을 최신순으로 조회합니다.")
    @GetMapping("/transactions")
    public CreditTransactionPageResponse getTransactions(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        return creditService.getTransactions(userDetails.getMemberId(), page, size);
    }
}
