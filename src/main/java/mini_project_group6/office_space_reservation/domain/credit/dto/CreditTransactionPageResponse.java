package mini_project_group6.office_space_reservation.domain.credit.dto;

import java.util.List;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransaction;
import org.springframework.data.domain.Page;

// 크레딧 거래 내역 페이징 응답 DTO
public record CreditTransactionPageResponse(
        List<CreditTransactionResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last) {

    // 거래 내역 Page를 페이징 응답 DTO로 변환
    public static CreditTransactionPageResponse from(Page<CreditTransaction> transactions) {

        return new CreditTransactionPageResponse(
                transactions.getContent().stream().map(CreditTransactionResponse::from).toList(),
                transactions.getNumber(),
                transactions.getSize(),
                transactions.getTotalElements(),
                transactions.getTotalPages(),
                transactions.isFirst(),
                transactions.isLast());
    }
}
