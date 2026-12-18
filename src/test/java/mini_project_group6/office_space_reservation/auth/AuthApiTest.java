package mini_project_group6.office_space_reservation.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** 실제 Security 설정과 DB로 회원가입, 로그인, 권한을 검증한다. 다른 테스트와 섞이지 않게 전용 DB를 쓴다. */
@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:auth-api-test;MODE=MariaDB",
            "app.auth.token-validity=1h",
            "app.auth.admin.username=test-admin",
            "app.auth.admin.password=test-admin-password"
        })
@AutoConfigureMockMvc
class AuthApiTest {

    private static final String PASSWORD = "password1234";
    private static final String PHONE = "010-1234-5678";
    private static final String NICKNAME = "민지";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private JwtEncoder jwtEncoder;

    @Test
    @DisplayName("회원가입하면 201과 토큰, 일반 회원 정보를 응답하고 비밀번호는 암호화해 저장한다")
    void signup() throws Exception {
        // given
        String username = uniqueUsername();

        // when
        ResultActions result = signup(username, PASSWORD, username + "@Example.com");

        // then
        result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.member.id").isNumber())
                .andExpect(jsonPath("$.member.username").value(username))
                .andExpect(jsonPath("$.member.name").value("김민지"))
                .andExpect(jsonPath("$.member.nickname").value(NICKNAME))
                .andExpect(jsonPath("$.member.email").value(username + "@example.com"))
                .andExpect(jsonPath("$.member.grade").value("BASIC"))
                .andExpect(jsonPath("$.member.role").value("MEMBER"))
                .andExpect(jsonPath("$.member.password").doesNotExist());
        assertThat(column("password", username)).startsWith("$2").doesNotContain(PASSWORD);
        assertThat(column("phone", username)).isEqualTo("01012345678");
        assertThat(column("nickname", username)).isEqualTo(NICKNAME);
        call("GET", "/api/reservations", token(result)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("요청에 role을 넣어도 일반 회원으로 가입된다")
    void signupIgnoresRole() throws Exception {
        // given
        String username = uniqueUsername();
        String body =
                "{\"username\": \"%s\", \"password\": \"%s\", \"name\": \"김민지\", \"email\": \"%s@example.com\", \"phone\": \"010-1234-5678\", \"nickname\": \"민지\", \"role\": \"ADMIN\", \"grade\": \"PRO\"}"
                        .formatted(username, PASSWORD, username);

        // when
        mockMvc.perform(json("/api/auth/signup", body));

        // then
        assertThat(column("role", username)).isEqualTo("MEMBER");
        assertThat(column("grade", username)).isEqualTo("BASIC");
    }

    @Test
    @DisplayName("이미 사용 중인 아이디로 가입하면 409를 응답한다")
    void signupDuplicateUsername() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");

        // when
        ResultActions result = signup(username, PASSWORD, "other-" + username + "@example.com");

        // then
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_USERNAME"));
    }

    @Test
    @DisplayName("이미 사용 중인 이메일은 대소문자가 달라도 409를 응답한다")
    void signupDuplicateEmail() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");

        // when
        ResultActions result = signup(uniqueUsername(), PASSWORD, username + "@EXAMPLE.com");

        // then
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
    }

    @Test
    @DisplayName("닉네임은 다른 회원과 같아도 가입할 수 있다")
    void signupSameNickname() throws Exception {
        // given
        String first = uniqueUsername();
        signup(first, PASSWORD, first + "@example.com");

        // when
        String second = uniqueUsername();
        ResultActions result = signup(second, PASSWORD, second + "@example.com");

        // then
        result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.member.nickname").value(NICKNAME));
        assertThat(column("nickname", first)).isEqualTo(column("nickname", second));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"아이디, true, DUPLICATE_USERNAME", "이메일, false, DUPLICATE_EMAIL"})
    @DisplayName("같은 값으로 동시에 가입하면 한 명만 성공하고 나머지는 409를 응답한다")
    void signupConcurrently(String target, boolean sameUsername, String code) throws Exception {
        // given
        int count = 6;
        String shared = uniqueUsername();
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();

        // when
        try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
            for (int i = 0; i < count; i++) {
                String unique = uniqueUsername();
                futures.add(
                        executor.submit(() -> {
                            start.await();
                            return body(
                                    signup(
                                            sameUsername ? shared : unique,
                                            PASSWORD,
                                            (sameUsername ? unique : shared) + "@example.com"));
                        }));
            }
            start.countDown();
        }

        // then
        List<String> bodies = new ArrayList<>();
        for (Future<String> future : futures) {
            bodies.add(future.get());
        }
        assertThat(bodies).filteredOn(b -> b.contains("\"role\":\"MEMBER\"")).hasSize(1);
        assertThat(bodies).filteredOn(b -> b.contains(code)).hasSize(count - 1);
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
        "username, ''",
        "password, short",
        "name, ''",
        "email, not-an-email",
        "email, ''",
        "phone, ''",
        "phone, 02-123-4567",
        "phone, 010-1234-567a",
        "nickname, ''",
        "nickname, '   '",
        "nickname, 가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가가",
    })
    @DisplayName("입력값이 올바르지 않으면 400과 해당 필드를 응답한다")
    void signupInvalid(String field, String value) throws Exception {
        // given
        String username = uniqueUsername();
        String body =
                "{\"username\": \"%s\", \"password\": \"%s\", \"name\": \"%s\", \"email\": \"%s\", \"phone\": \"%s\", \"nickname\": \"%s\"}"
                        .formatted(
                                field.equals("username") ? value : username,
                                field.equals("password") ? value : PASSWORD,
                                field.equals("name") ? value : "김민지",
                                field.equals("email") ? value : username + "@example.com",
                                field.equals("phone") ? value : PHONE,
                                field.equals("nickname") ? value : NICKNAME);

        // when
        ResultActions result = mockMvc.perform(json("/api/auth/signup", body));

        // then
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    @Test
    @DisplayName("비밀번호는 72바이트까지 쓸 수 있고 한글은 한 글자를 3바이트로 계산한다")
    void signupPasswordBytes() throws Exception {
        // given
        String max = "가".repeat(24);
        String over = "가".repeat(25);
        String username = uniqueUsername();

        // when
        ResultActions allowed = signup(username, max, username + "@example.com");
        ResultActions rejected = signup(uniqueUsername(), over, uniqueUsername() + "@example.com");

        // then
        allowed.andExpect(status().isCreated());
        rejected.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"));
    }

    @Test
    @DisplayName("로그인하면 토큰을 응답하고 그 토큰으로 내 예약을 조회할 수 있다")
    void login() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");

        // when
        ResultActions result = login(username, PASSWORD);

        // then
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.member.username").value(username))
                .andExpect(jsonPath("$.member.role").value("MEMBER"));
        String token = JsonPath.read(body(result), "$.accessToken");
        mockMvc.perform(get("/api/reservations").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("비밀번호가 틀리거나 없는 아이디면 구분하지 않고 401을 응답한다")
    void loginInvalid() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");

        // when
        ResultActions wrongPassword = login(username, "wrong-password");
        ResultActions tooLongPassword = login(username, "a".repeat(200));
        ResultActions unknownUsername = login(uniqueUsername(), PASSWORD);

        // then
        for (ResultActions result : List.of(wrongPassword, tooLongPassword, unknownUsername)) {
            result.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
    }

    @Test
    @DisplayName("탈퇴한 회원은 로그인할 수 없고 이용 정지된 회원은 로그인할 수 있다")
    void loginByStatus() throws Exception {
        // given
        String withdrawn = uniqueUsername();
        signup(withdrawn, PASSWORD, withdrawn + "@example.com");
        jdbcTemplate.update("update member set status = 'WITHDRAWN' where username = ?", withdrawn);
        String suspended = uniqueUsername();
        signup(suspended, PASSWORD, suspended + "@example.com");
        jdbcTemplate.update(
                "update member set suspended_until = timestamp '2999-01-01 00:00:00' where username = ?",
                suspended);

        // when
        ResultActions withdrawnLogin = login(withdrawn, PASSWORD);
        ResultActions suspendedLogin = login(suspended, PASSWORD);

        // then
        withdrawnLogin
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        suspendedLogin.andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{0} {1}: 비로그인 {2}, 회원 {3}, 관리자 {4}")
    @CsvSource({
        "GET,    /api/rooms,                          200, 200, 200",
        "GET,    /api/equipment,                      200, 200, 200",
        "GET,    /api/rooms/available,                400, 400, 400",
        "GET,    /api/equipment/available,            400, 400, 400",
        "GET,    /api/reservations,                   401, 200, 200",
        "GET,    /api/reservations/999999/payments,   401, 404, 404",
        "GET,    /api/members/me,                     401, 200, 200",
        "PATCH,  /api/members/me/grade,               401, 400, 400",
        "POST,   /api/v1/ai/chat,                     400, 400, 400",
        "POST,   /api/v1/ai/chat/stream,              400, 400, 400",
        "POST,   /api/v1/ai/actions/tok_test/confirm, 401, 200, 200",
        "POST,   /api/rooms,               401, 403, 400",
        "PATCH,  /api/rooms/999999,        401, 403, 404",
        "DELETE, /api/rooms/999999,        401, 403, 404",
        "POST,   /api/equipment,           401, 403, 400",
        "PATCH,  /api/equipment/999999,    401, 403, 404",
        "DELETE, /api/equipment/999999,    401, 403, 404",
        "POST,   /api/v1/admin/unknown,    401, 403, 404",
        "GET,    /api/admin/unknown,       401, 403, 404",
        "GET,    /unknown,                 401, 404, 404",
    })
    @DisplayName("API마다 로그인 여부와 역할에 맞게 접근을 제한한다")
    void access(String method, String url, int anonymous, int member, int admin) throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");
        String memberToken = JsonPath.read(body(login(username, PASSWORD)), "$.accessToken");
        String adminToken =
                JsonPath.read(body(login("test-admin", "test-admin-password")), "$.accessToken");

        // when
        ResultActions anonymousResult = call(method, url, null);
        ResultActions memberResult = call(method, url, memberToken);
        ResultActions adminResult = call(method, url, adminToken);

        // then
        anonymousResult.andExpect(status().is(anonymous));
        if (anonymous == 401) {
            anonymousResult
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                    .andExpect(jsonPath("$.errors").isArray());
        }
        memberResult.andExpect(status().is(member));
        if (member == 403) {
            memberResult
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                    .andExpect(jsonPath("$.errors").isArray());
        }
        adminResult.andExpect(status().is(admin));
    }

    @Test
    @DisplayName("위조되거나 형식이 잘못된 토큰이면 401을 우리 에러 형식으로 응답한다")
    void invalidToken() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");
        String token = JsonPath.read(body(login(username, PASSWORD)), "$.accessToken");
        String[] parts = token.split("\\.");
        String forged = parts[0] + "." + parts[1] + "." + "A".repeat(parts[2].length());

        // when
        ResultActions forgedResult = call("GET", "/api/rooms", forged);
        ResultActions malformedResult = call("GET", "/api/rooms", "not-a-token");

        // then
        for (ResultActions result : List.of(forgedResult, malformedResult)) {
            result.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                    .andExpect(jsonPath("$.message").value("인증이 필요합니다."));
        }
    }

    @Test
    @DisplayName("로그인한 뒤 탈퇴하면 기존 토큰으로 더 이상 접근할 수 없다")
    void withdrawnAfterLogin() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");
        String token = JsonPath.read(body(login(username, PASSWORD)), "$.accessToken");
        jdbcTemplate.update("update member set status = 'WITHDRAWN' where username = ?", username);

        // when
        ResultActions result = call("GET", "/api/rooms", token);

        // then
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("로그인한 뒤 회원이 DB에서 삭제되면 기존 토큰으로 접근할 수 없다")
    void deletedAfterLogin() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");
        String token = JsonPath.read(body(login(username, PASSWORD)), "$.accessToken");
        jdbcTemplate.update("delete from member where username = ?", username);

        // when
        ResultActions result = call("GET", "/api/rooms", token);

        // then
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("로그인한 뒤 역할이 바뀌면 다시 로그인하지 않아도 바로 반영된다")
    void roleChangedAfterLogin() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");
        String token = JsonPath.read(body(login(username, PASSWORD)), "$.accessToken");

        // when
        ResultActions asMember = call("DELETE", "/api/equipment/999999", token);
        jdbcTemplate.update("update member set role = 'ADMIN' where username = ?", username);
        ResultActions asAdmin = call("DELETE", "/api/equipment/999999", token);
        jdbcTemplate.update("update member set role = 'MEMBER' where username = ?", username);
        ResultActions asMemberAgain = call("DELETE", "/api/equipment/999999", token);

        // then
        asMember.andExpect(status().isForbidden());
        asAdmin.andExpect(status().isNotFound());
        asMemberAgain.andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("토큰 버전이 없는 예전 토큰은 쓸 수 없다")
    void tokenWithoutVersion() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .subject(username)
                        .expiresAt(Instant.now().plusSeconds(600))
                        .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String oldToken =
                jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        // when
        ResultActions result = call("GET", "/api/reservations", oldToken);

        // then
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"minji, mi***", "abcd, ab**", "abc, a**", "ab, a*", "z, *"})
    @DisplayName("이메일과 전화번호가 일치하면 일부를 가린 아이디를 응답한다")
    void findId(String username, String masked) throws Exception {
        // given
        signup(username, PASSWORD, username + "@find-id.com");

        // when
        ResultActions result = requestFindId(username + "@FIND-ID.com", "01012345678");

        // then
        result.andExpect(status().isOk()).andExpect(jsonPath("$.username").value(masked));
    }

    @Test
    @DisplayName("이메일과 전화번호가 일치하지 않거나 탈퇴한 회원이면 아이디 찾기에 404를 응답한다")
    void findIdNotFound() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");
        String withdrawn = uniqueUsername();
        signup(withdrawn, PASSWORD, withdrawn + "@example.com");
        withdraw(withdrawn);
        String noPhone = uniqueUsername();
        signup(noPhone, PASSWORD, noPhone + "@example.com");
        jdbcTemplate.update("update member set phone = null where username = ?", noPhone);

        // when
        List<ResultActions> results =
                List.of(
                        requestFindId(username + "@example.com", "010-9999-9999"),
                        requestFindId(uniqueUsername() + "@example.com", PHONE),
                        requestFindId(withdrawn + "@example.com", PHONE),
                        requestFindId(noPhone + "@example.com", PHONE));

        // then
        for (ResultActions result : results) {
            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
        }
    }

    @ParameterizedTest(name = "{2}: {0}, {1}")
    @CsvSource({
        "not-an-email, 010-1234-5678, email",
        "minji@example.com, '', phone",
        "minji@example.com, 1234, phone",
    })
    @DisplayName("이메일이나 전화번호 형식이 올바르지 않으면 아이디 찾기에 400을 응답한다")
    void findIdInvalid(String email, String phone, String field) throws Exception {
        // given: 잘못된 값은 파라미터로 받는다.

        // when
        ResultActions result = requestFindId(email, phone);

        // then
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
    }

    @Test
    @DisplayName("비밀번호를 재설정하면 새 비밀번호로만 로그인되고 기존 토큰은 쓸 수 없다")
    void resetPassword() throws Exception {
        // given
        String username = uniqueUsername();
        String oldToken = token(signup(username, PASSWORD, username + "@example.com"));

        // when
        ResultActions result =
                resetPassword(username + "@EXAMPLE.com", "01012345678", "new-password");

        // then
        result.andExpect(status().isNoContent());
        login(username, PASSWORD).andExpect(status().isUnauthorized());
        login(username, "new-password").andExpect(status().isOk());
        call("GET", "/api/reservations", oldToken).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("이메일과 전화번호가 일치하지 않거나 탈퇴한 회원이면 재설정하지 않고 404를 응답한다")
    void resetPasswordNotFound() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");
        String withdrawn = uniqueUsername();
        signup(withdrawn, PASSWORD, withdrawn + "@example.com");
        withdraw(withdrawn);
        String noPhone = uniqueUsername();
        signup(noPhone, PASSWORD, noPhone + "@example.com");
        jdbcTemplate.update("update member set phone = null where username = ?", noPhone);

        // when
        List<ResultActions> results =
                List.of(
                        resetPassword(username + "@example.com", "010-9999-9999", "new-password"),
                        resetPassword(uniqueUsername() + "@example.com", PHONE, "new-password"),
                        resetPassword(withdrawn + "@example.com", PHONE, "new-password"),
                        resetPassword(noPhone + "@example.com", PHONE, "new-password"));

        // then
        for (ResultActions result : results) {
            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
        }
        login(username, PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("새 비밀번호도 회원가입과 같은 조건을 지켜야 한다")
    void resetPasswordInvalid() throws Exception {
        // given
        String username = uniqueUsername();
        signup(username, PASSWORD, username + "@example.com");

        // when
        ResultActions tooShort = resetPassword(username + "@example.com", PHONE, "short");
        ResultActions tooLong = resetPassword(username + "@example.com", PHONE, "가".repeat(25));

        // then
        for (ResultActions result : List.of(tooShort, tooLong)) {
            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("newPassword"));
        }
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"http://localhost:3000", "http://127.0.0.1:3000"})
    @DisplayName("허용한 프론트 주소의 사전 요청이면 200과 CORS 허용 헤더를 응답한다")
    void corsAllowedOrigin(String origin) throws Exception {
        // given: 허용한 프론트 주소

        // when
        ResultActions result = preflight(origin);

        // then
        result.andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin));
    }

    @Test
    @DisplayName("허용하지 않은 주소의 사전 요청이면 403을 응답하고 CORS 허용 헤더를 보내지 않는다")
    void corsDisallowedOrigin() throws Exception {
        // given
        String origin = "http://evil.com";

        // when
        ResultActions result = preflight(origin);

        // then
        result.andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    // 브라우저가 실제 요청 전에 보내는 사전 요청(preflight)
    private ResultActions preflight(String origin) throws Exception {
        return mockMvc.perform(
                options("/api/reservations")
                        .header(HttpHeaders.ORIGIN, origin)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(
                                HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,
                                "authorization,content-type"));
    }

    private ResultActions requestFindId(String email, String phone) throws Exception {
        return mockMvc.perform(
                json(
                        "/api/auth/find-id",
                        "{\"email\": \"%s\", \"phone\": \"%s\"}".formatted(email, phone)));
    }

    private ResultActions resetPassword(String email, String phone, String newPassword)
            throws Exception {
        return mockMvc.perform(
                json(
                        "/api/auth/reset-password",
                        "{\"email\": \"%s\", \"phone\": \"%s\", \"newPassword\": \"%s\"}"
                                .formatted(email, phone, newPassword)));
    }

    private void withdraw(String username) {
        jdbcTemplate.update("update member set status = 'WITHDRAWN' where username = ?", username);
    }

    private static String token(ResultActions result) throws Exception {
        return JsonPath.read(body(result), "$.accessToken");
    }

    private ResultActions signup(String username, String password, String email) throws Exception {
        return mockMvc.perform(
                json(
                        "/api/auth/signup",
                        "{\"username\": \"%s\", \"password\": \"%s\", \"name\": \"김민지\", \"email\": \"%s\", \"phone\": \"%s\", \"nickname\": \"%s\"}"
                                .formatted(username, password, email, PHONE, NICKNAME)));
    }

    private ResultActions login(String username, String password) throws Exception {
        return mockMvc.perform(
                json(
                        "/api/auth/login",
                        "{\"username\": \"%s\", \"password\": \"%s\"}"
                                .formatted(username, password)));
    }

    private ResultActions call(String method, String url, String token) throws Exception {
        var request =
                MockMvcRequestBuilders.request(HttpMethod.valueOf(method), url)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}");
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private static MockHttpServletRequestBuilder json(String url, String body) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private static String uniqueUsername() {
        return "user-" + UUID.randomUUID().toString().substring(0, 12);
    }

    private String column(String column, String username) {
        return jdbcTemplate.queryForObject(
                "select " + column + " from member where username = ?", String.class, username);
    }
}
