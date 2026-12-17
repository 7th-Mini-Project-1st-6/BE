package mini_project_group6.office_space_reservation.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
                .andExpect(jsonPath("$.paths['/api/auth/reset-password'].post.security").isEmpty())
                // 로그인한 회원은 토큰에서 꺼내므로 입력값으로 표시하지 않는다.
                .andExpect(jsonPath("$.paths['/api/members/me'].get").exists())
                .andExpect(jsonPath("$.paths['/api/members/me'].get.parameters").doesNotExist());
    }
}
