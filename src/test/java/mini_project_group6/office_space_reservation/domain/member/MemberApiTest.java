package mini_project_group6.office_space_reservation.domain.member;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:member-api-test;MODE=MariaDB",
            "app.auth.token-validity=1h"
        })
@AutoConfigureMockMvc
class MemberApiTest {

    private static final String PASSWORD = "password1234";
    private static final String PHONE = "010-1234-5678";

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("로그인한 회원은 자신의 정보를 조회할 수 있다")
    void getMyInfo() throws Exception {
        // given
        String username = uniqueUsername();
        String token = signupAndGetToken(username);

        // when
        ResultActions result =
                mockMvc.perform(get("/api/members/me").header("Authorization", "Bearer " + token));

        // then
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.name").value("김민지"))
                .andExpect(jsonPath("$.email").value(username + "@example.com"))
                .andExpect(jsonPath("$.grade").value("BASIC"))
                .andExpect(jsonPath("$.nickname").isEmpty())
                .andExpect(jsonPath("$.profileImageUrl").isEmpty());
    }

    @Test
    @DisplayName("로그인한 회원은 자신의 닉네임을 수정할 수 있다")
    void updateNickname() throws Exception {
        // given
        String username = uniqueUsername();
        String token = signupAndGetToken(username);

        // when
        ResultActions result =
                mockMvc.perform(
                        patch("/api/members/me")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                            "nickname": "현이"
                                        }
                                        """));

        // then
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("현이"))
                .andExpect(jsonPath("$.profileImageUrl").isEmpty());
    }

    @Test
    @DisplayName("로그인한 회원은 닉네임과 프로필 이미지 URL을 함께 수정할 수 있다")
    void updateProfile() throws Exception {
        // given
        String username = uniqueUsername();
        String token = signupAndGetToken(username);

        // when
        ResultActions result =
                mockMvc.perform(
                        patch("/api/members/me")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                            "nickname": "정현",
                                            "profileImageUrl": "https://example.com/profile.png"
                                        }
                                        """));

        // then
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("정현"))
                .andExpect(jsonPath("$.profileImageUrl").value("https://example.com/profile.png"))
                .andExpect(jsonPath("$.grade").value("BASIC"));
    }

    @Test
    @DisplayName("공백만 입력한 닉네임은 수정할 수 없다")
    void updateNicknameInvalid() throws Exception {
        // given
        String username = uniqueUsername();
        String token = signupAndGetToken(username);

        // when
        ResultActions result =
                mockMvc.perform(
                        patch("/api/members/me")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                            "nickname": "   "
                                        }
                                        """));

        // then
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("로그인한 회원은 자신의 등급을 PRO로 바꿀 수 있다")
    void changeGradeToPro() throws Exception {
        // given
        String token = signupAndGetToken(uniqueUsername());

        // when
        ResultActions result = changeGrade(token, "{\"grade\": \"PRO\"}");

        // then
        result.andExpect(status().isOk()).andExpect(jsonPath("$.grade").value("PRO"));
        mockMvc.perform(get("/api/members/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.grade").value("PRO"));
    }

    @Test
    @DisplayName("PRO 회원은 BASIC으로 되돌릴 수 있다")
    void changeGradeBackToBasic() throws Exception {
        // given
        String token = signupAndGetToken(uniqueUsername());
        changeGrade(token, "{\"grade\": \"PRO\"}").andExpect(status().isOk());

        // when
        ResultActions result = changeGrade(token, "{\"grade\": \"BASIC\"}");

        // then
        result.andExpect(status().isOk()).andExpect(jsonPath("$.grade").value("BASIC"));
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"{}", "{\"grade\": null}", "{\"grade\": \"GOLD\"}"})
    @DisplayName("등급을 보내지 않거나 없는 등급이면 400을 응답하고 등급을 바꾸지 않는다")
    void changeGradeInvalid(String body) throws Exception {
        // given
        String token = signupAndGetToken(uniqueUsername());

        // when
        ResultActions result = changeGrade(token, body);

        // then
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mockMvc.perform(get("/api/members/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.grade").value("BASIC"));
    }

    @Test
    @DisplayName("회원은 자기 정보만 조회하고 수정할 수 있다")
    void onlyOwnInfo() throws Exception {
        // given
        String usernameA = uniqueUsername();
        String usernameB = uniqueUsername();
        String tokenA = signupAndGetToken(usernameA);
        String tokenB = signupAndGetToken(usernameB);

        // when
        ResultActions updateA =
                mockMvc.perform(
                        patch("/api/members/me")
                                .header("Authorization", "Bearer " + tokenA)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"nickname\": \"에이\"}"));
        ResultActions infoA =
                mockMvc.perform(get("/api/members/me").header("Authorization", "Bearer " + tokenA));
        ResultActions infoB =
                mockMvc.perform(get("/api/members/me").header("Authorization", "Bearer " + tokenB));

        // then
        updateA.andExpect(status().isOk()).andExpect(jsonPath("$.username").value(usernameA));
        infoA.andExpect(jsonPath("$.username").value(usernameA))
                .andExpect(jsonPath("$.nickname").value("에이"));
        infoB.andExpect(jsonPath("$.username").value(usernameB))
                .andExpect(jsonPath("$.nickname").isEmpty());
    }

    @Test
    @DisplayName("로그인하지 않으면 내 정보를 조회하거나 수정할 수 없다")
    void myInfoWithoutLogin() throws Exception {
        // given
        String body = "{\"nickname\": \"익명\"}";

        // when
        ResultActions info = mockMvc.perform(get("/api/members/me"));
        ResultActions update =
                mockMvc.perform(
                        patch("/api/members/me")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body));
        ResultActions grade = changeGrade(null, "{\"grade\": \"PRO\"}");

        // then
        info.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        update.andExpect(status().isUnauthorized());
        grade.andExpect(status().isUnauthorized());
    }

    private ResultActions changeGrade(String token, String body) throws Exception {
        var request =
                patch("/api/members/me/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private String signupAndGetToken(String username) throws Exception {
        String body =
                """
                {
                    "username": "%s",
                    "password": "%s",
                    "name": "김민지",
                    "email": "%s@example.com",
                    "phone": "%s"
                }
                """
                        .formatted(username, PASSWORD, username, PHONE);

        ResultActions result =
                mockMvc.perform(
                        post("/api/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body));

        result.andExpect(status().isCreated());

        return JsonPath.read(
                result.andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private static String uniqueUsername() {
        return "member-" + UUID.randomUUID().toString().substring(0, 12);
    }
}
