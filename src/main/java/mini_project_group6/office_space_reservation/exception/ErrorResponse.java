package mini_project_group6.office_space_reservation.exception;

import java.util.List;

/** 모든 에러 응답의 공통 형식. errors는 필드 검증 실패일 때만 채워지고, 그 외에는 빈 배열이다. */
public record ErrorResponse(String code, String message, List<FieldError> errors) {

    public record FieldError(String field, String message) {}

    public static ErrorResponse of(ErrorCode errorCode) {
        return of(errorCode, List.of());
    }

    public static ErrorResponse of(ErrorCode errorCode, String message) {
        return new ErrorResponse(errorCode.name(), message, List.of());
    }

    public static ErrorResponse of(ErrorCode errorCode, List<FieldError> errors) {
        return new ErrorResponse(errorCode.name(), errorCode.getMessage(), errors);
    }
}
