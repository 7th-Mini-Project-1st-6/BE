package mini_project_group6.office_space_reservation.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class SwaggerConfigTest {

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("로그인하지 않아도 Swagger 화면이 열린다")
    void swaggerUi() throws Exception {
        // given
        String url = "/swagger-ui/index.html";

        // when
        ResultActions result = mockMvc.perform(get(url));

        // then
        result.andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그인하지 않아도 API 문서를 조회할 수 있고 장비 API가 포함된다")
    void apiDocs() throws Exception {
        // given
        String url = "/v3/api-docs";

        // when
        ResultActions result = mockMvc.perform(get(url));

        // then
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("공유오피스 예약 API"))
                .andExpect(jsonPath("$.paths['/api/equipment'].post.summary").value("장비 등록"));
    }

    @Test
    @DisplayName("Swagger 화면과 API 문서도 보안 필터를 거쳐 보안 헤더가 붙는다")
    void swaggerSecurityHeaders() throws Exception {
        // given
        String[] urls = {"/swagger-ui/index.html", "/v3/api-docs"};

        for (String url : urls) {
            // when
            ResultActions result = mockMvc.perform(get(url));

            // then
            result.andExpect(status().isOk())
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        }
    }

    @Test
    @DisplayName("AI를 뺀 모든 API는 한글 묶음 이름과 한글 제목으로 표시된다")
    void koreanTagsAndSummaries() throws Exception {
        // given
        String url = "/v3/api-docs";

        // when
        String body = mockMvc.perform(get(url)).andReturn().getResponse().getContentAsString();

        // then
        Map<String, Map<String, Map<String, Object>>> paths = JsonPath.read(body, "$.paths");
        List<String> missing = new ArrayList<>();
        paths.forEach((path, operations) -> {
            if (path.contains("/ai/")) {
                return; // AI API는 AI 담당이 따로 관리한다.
            }
            operations.forEach((method, operation) -> {
                Object summary = operation.get("summary");
                List<?> tags = (List<?>) operation.get("tags");
                if (!isKorean(summary) || !tags.stream().allMatch(this::isKorean)) {
                    missing.add(method.toUpperCase() + " " + path);
                }
            });
        });
        assertThat(missing).isEmpty();
        assertThat(JsonPath.<String>read(body, "$.paths['/api/rooms/available'].get.summary"))
                .isEqualTo("빈 회의실 검색");
        assertThat(JsonPath.<List<String>>read(body, "$.paths['/api/members/me/grade'].patch.tags"))
                .containsExactly("회원");
    }

    private boolean isKorean(Object text) {
        return text instanceof String s && s.matches(".*[가-힣].*");
    }

    @Test
    @DisplayName("Swagger에서 토큰을 넣을 수 있고 인증 API는 토큰이 필요 없다고 표시한다")
    void authorize() throws Exception {
        // given
        String url = "/v3/api-docs";

        // when
        ResultActions result = mockMvc.perform(get(url));

        // then
        result.andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/auth/login'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/auth/signup'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/auth/find-id'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/auth/reset-password'].post.security").isEmpty());
    }

    @Test
    @DisplayName("로그인 없이 쓰는 회의실·장비 조회는 토큰이 필요 없다고 표시하고, 등록은 토큰이 필요하다고 표시한다")
    void publicReadApis() throws Exception {
        // given
        String url = "/v3/api-docs";

        // when
        ResultActions result = mockMvc.perform(get(url));

        // then
        result.andExpect(jsonPath("$.paths['/api/rooms'].get.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/rooms/available'].get.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/equipment'].get.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/rooms'].post.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/equipment'].post.security").doesNotExist());
    }
}
