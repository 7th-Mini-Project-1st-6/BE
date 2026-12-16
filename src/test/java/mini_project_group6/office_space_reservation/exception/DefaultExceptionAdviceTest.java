package mini_project_group6.office_space_reservation.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(controllers = DefaultExceptionAdviceTest.ErrorTestController.class)
@AutoConfigureMockMvc(addFilters = false) // 예외 핸들러만 검증하므로 Security 필터는 끈다.
@Import(DefaultExceptionAdviceTest.ErrorTestController.class)
class DefaultExceptionAdviceTest {

    @Autowired private MockMvc mockMvc;

    @ParameterizedTest
    @EnumSource(ErrorCode.class)
    @DisplayName("BusinessException은 ErrorCode의 상태, 코드, 메시지로 응답한다")
    void businessException(ErrorCode errorCode) throws Exception {
        // given: errorCode로 BusinessException을 던지는 API

        // when
        ResultActions result = mockMvc.perform(get("/test/business/{errorCode}", errorCode));

        // then
        result.andExpect(status().is(errorCode.getStatus().value()))
                .andExpect(jsonPath("$.code").value(errorCode.name()))
                .andExpect(jsonPath("$.message").value(errorCode.getMessage()))
                .andExpect(jsonPath("$.errors").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
        "BAD_REQUEST, VALIDATION_ERROR",
        "UNAUTHORIZED, UNAUTHORIZED",
        "FORBIDDEN, FORBIDDEN",
        "NOT_FOUND, NOT_FOUND",
        "CONFLICT, CONFLICT"
    })
    @DisplayName("ResponseStatusException은 상태에 맞는 코드와 직접 작성한 메시지로 응답한다")
    void responseStatusException(HttpStatus status, String code) throws Exception {
        // given: status와 "직접 작성한 메시지"로 ResponseStatusException을 던지는 API

        // when
        ResultActions result = mockMvc.perform(get("/test/status/{status}", status.name()));

        // then
        result.andExpect(status().is(status.value()))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value("직접 작성한 메시지"));
    }

    @Test
    @DisplayName("@Valid 검증에 실패하면 VALIDATION_ERROR와 실패한 필드를 응답한다")
    void validationFailure() throws Exception {
        // given
        String body = "{\"name\": \"\"}";

        // when
        ResultActions result = mockMvc.perform(postJson(body));

        // then
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].message").value("이름은 필수입니다."));
    }

    @Test
    @DisplayName("JSON 형식이 잘못되면 400 VALIDATION_ERROR로 응답한다")
    void malformedJson() throws Exception {
        // given
        String body = "{\"name\": ";

        // when
        ResultActions result = mockMvc.perform(postJson(body));

        // then
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("없는 URL은 404 NOT_FOUND로 응답한다")
    void unknownUrl() throws Exception {
        // given
        String url = "/test/unknown";

        // when
        ResultActions result = mockMvc.perform(get(url));

        // then
        result.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("지원하지 않는 HTTP 메서드는 405 METHOD_NOT_ALLOWED로 응답한다")
    void unsupportedMethod() throws Exception {
        // given
        String postOnlyUrl = "/test/validation";

        // when
        ResultActions result = mockMvc.perform(get(postOnlyUrl));

        // then
        result.andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("지원하지 않는 Content-Type은 415 UNSUPPORTED_MEDIA_TYPE으로 응답한다")
    void unsupportedMediaType() throws Exception {
        // given
        MediaType unsupported = MediaType.TEXT_PLAIN;

        // when
        ResultActions result =
                mockMvc.perform(post("/test/validation").contentType(unsupported).content("name"));

        // then
        result.andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    @DisplayName("예상하지 못한 예외는 내부 메시지를 노출하지 않고 500 INTERNAL_ERROR로 응답한다")
    void unexpectedException() throws Exception {
        // given: "내부 정보"라는 메시지로 IllegalStateException을 던지는 API

        // when
        ResultActions result = mockMvc.perform(get("/test/unexpected"));

        // then
        result.andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("내부 정보"))));
    }

    private MockHttpServletRequestBuilder postJson(String body) {
        return post("/test/validation").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    /** 예외를 일부러 발생시키는 테스트 전용 컨트롤러. */
    @RestController
    static class ErrorTestController {

        @GetMapping("/test/business/{errorCode}")
        void business(@PathVariable ErrorCode errorCode) {
            throw new BusinessException(errorCode);
        }

        @GetMapping("/test/status/{status}")
        void status(@PathVariable HttpStatus status) {
            throw new ResponseStatusException(status, "직접 작성한 메시지");
        }

        @PostMapping("/test/validation")
        void validation(@Valid @RequestBody ValidationRequest request) {}

        @GetMapping("/test/unexpected")
        void unexpected() {
            throw new IllegalStateException("내부 정보");
        }
    }

    record ValidationRequest(@NotBlank(message = "이름은 필수입니다.") String name) {}
}
