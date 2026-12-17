package mini_project_group6.office_space_reservation.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    // 공통
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다."), // 400
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다."), // 401
    FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."), // 403
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 경로를 찾을 수 없습니다."), // 404
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 HTTP 메서드입니다."), // 405
    CONFLICT(HttpStatus.CONFLICT, "현재 상태와 충돌하여 처리할 수 없습니다."), // 409
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 Content-Type입니다."), // 415
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다."), // 500

    // 회원
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "로그인 ID 또는 비밀번호가 올바르지 않습니다."), // 401
    MEMBER_SUSPENDED(HttpStatus.FORBIDDEN, "정지된 회원입니다."), // 403
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "일치하는 회원을 찾을 수 없습니다."), // 404
    DUPLICATE_USERNAME(HttpStatus.CONFLICT, "이미 사용 중인 로그인 ID입니다."), // 409
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."), // 409

    // 회의실·장비
    ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "회의실을 찾을 수 없습니다."), // 404
    EQUIPMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "장비를 찾을 수 없습니다."), // 404
    DUPLICATE_ROOM(HttpStatus.CONFLICT, "이미 존재하는 회의실입니다."), // 409
    DUPLICATE_EQUIPMENT(HttpStatus.CONFLICT, "이미 존재하는 장비입니다."), // 409

    // 예약
    INVALID_TIME_RANGE(HttpStatus.BAD_REQUEST, "예약 시간 범위가 올바르지 않습니다."), // 400
    CAPACITY_EXCEEDED(HttpStatus.BAD_REQUEST, "회의실 수용 인원을 초과했습니다."), // 400
    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."), // 404
    ROOM_ALREADY_BOOKED(HttpStatus.CONFLICT, "해당 시간에 이미 예약된 회의실입니다."), // 409
    EQUIPMENT_OUT_OF_STOCK(HttpStatus.CONFLICT, "장비 재고가 부족합니다."), // 409
    INVALID_RESERVATION_STATUS(HttpStatus.CONFLICT, "현재 예약 상태에서는 처리할 수 없습니다."), // 409
    CHECK_IN_NOT_ALLOWED(HttpStatus.CONFLICT, "체크인할 수 없는 상태입니다."), // 409
    VERSION_CONFLICT(HttpStatus.CONFLICT, "다른 요청에 의해 데이터가 변경되었습니다. 다시 시도해 주세요."); // 409

    private final HttpStatus status;
    private final String message;
}
