package mini_project_group6.office_space_reservation.exception;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@Slf4j
@RestControllerAdvice
public class DefaultExceptionAdvice extends ResponseEntityExceptionHandler {

    // 비즈니스 예외
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        ErrorCode ec = e.getErrorCode();
        return ResponseEntity.status(ec.getStatus()).body(ErrorResponse.of(ec));
    }

    // @Valid 검증 실패 (RequestBody)
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException e,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<ErrorResponse.FieldError> errors =
                e.getBindingResult().getFieldErrors().stream()
                        .map(f -> new ErrorResponse.FieldError(f.getField(), f.getDefaultMessage()))
                        .toList();
        ErrorResponse body = ErrorResponse.of(ErrorCode.VALIDATION_ERROR, errors);
        return ResponseEntity.status(status).headers(headers).body(body);
    }

    // ResponseStatusException과 그 외 Spring MVC 예외 (없는 URL, 잘못된 JSON, 지원하지 않는 메서드 등)
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception e,
            Object body,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        if (status.is5xxServerError()) {
            log.error("Spring MVC exception", e);
        }

        ErrorCode errorCode = toErrorCode(status);
        String message = errorCode.getMessage();
        if (e instanceof ResponseStatusException rse && rse.getReason() != null) {
            message = rse.getReason();
        }
        return ResponseEntity.status(status)
                .headers(headers)
                .body(ErrorResponse.of(errorCode, message));
    }

    // 그 외 모든 예외 (최후의 보루)
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnknown(Exception e) {
        log.error("Unhandled exception", e);
        return ResponseEntity.internalServerError()
                .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR));
    }

    private static ErrorCode toErrorCode(HttpStatusCode status) {
        return switch (status.value()) {
            case 401 -> ErrorCode.UNAUTHORIZED;
            case 403 -> ErrorCode.FORBIDDEN;
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            case 409 -> ErrorCode.CONFLICT;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            default ->
                    status.is5xxServerError()
                            ? ErrorCode.INTERNAL_ERROR
                            : ErrorCode.VALIDATION_ERROR;
        };
    }
}
