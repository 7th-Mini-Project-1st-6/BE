package mini_project_group6.office_space_reservation.domain.credit.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Tag("integration")
@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:credit-api-test;MODE=MariaDB",
            "app.auth.token-validity=1h"
        })
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Isolated
class CreditApiTest {

    @Autowired private MockMvc mockMvc;

    private String token;

    // 테스트 회원가입 및 인증 토큰 발급
    @BeforeEach
    void setUp() throws Exception {

        token = signupAndGetToken();
    }

    // 신규 회원가입 및 JWT 발급
    private String signupAndGetToken() throws Exception {

        String username = "credit-" + UUID.randomUUID().toString().substring(0, 12);

        String body =
                """
                {
                    "username": "%s",
                    "password": "password1234",
                    "name": "크레딧 테스트",
                    "email": "%s@example.com",
                    "phone": "010-1234-5678",
                    "nickname": "크레딧"
                }
                """
                        .formatted(username, username);

        ResultActions result =
                mockMvc.perform(
                        post("/api/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body));

        result.andExpect(status().isCreated());

        return JsonPath.read(
                result.andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    // 크레딧 충전 API 요청
    private ResultActions charge(String accessToken, long amount) throws Exception {

        return mockMvc.perform(
                post("/api/credits/charge")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"amount": %d}
                                """
                                        .formatted(amount)));
    }

    // 신규 회원의 초기 크레딧 잔액 조회
    @Test
    void getInitialBalance() throws Exception {

        mockMvc.perform(get("/api/credits/balance").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditBalance").value(0))
                .andExpect(jsonPath("$.maxChargeBalance").value(100000))
                .andExpect(jsonPath("$.chargeableAmount").value(100000));
    }

    // 정상 크레딧 충전
    @Test
    void chargeCreditSuccess() throws Exception {

        charge(token, 50000L)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditBalance").value(50000))
                .andExpect(jsonPath("$.chargeableAmount").value(50000));
    }

    // 충전 한도 초과 요청 거부
    @Test
    void rejectsChargeOverLimit() throws Exception {

        charge(token, 90000L).andExpect(status().isOk());

        charge(token, 10001L).andExpect(status().isConflict());

        mockMvc.perform(get("/api/credits/balance").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditBalance").value(90000));
    }

    // 0 이하 및 최대 충전량 초과 요청 거부
    @Test
    void rejectsInvalidChargeAmount() throws Exception {

        charge(token, 0L).andExpect(status().isBadRequest());

        charge(token, -1000L).andExpect(status().isBadRequest());

        charge(token, 100001L).andExpect(status().isBadRequest());
    }

    // 충전 거래 내역 응답 검증
    @Test
    void getTransactionsSuccess() throws Exception {

        charge(token, 30000L).andExpect(status().isOk());

        mockMvc.perform(get("/api/credits/transactions").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].transactionType").value("CHARGE"))
                .andExpect(jsonPath("$.content[0].amount").value(30000))
                .andExpect(jsonPath("$.content[0].balanceBefore").value(0))
                .andExpect(jsonPath("$.content[0].balanceAfter").value(30000));
    }

    // 다른 회원의 크레딧 및 거래 내역 노출 방지
    @Test
    void onlyReturnsOwnCreditTransactions() throws Exception {

        String otherToken = signupAndGetToken();

        charge(token, 30000L).andExpect(status().isOk());

        charge(otherToken, 50000L).andExpect(status().isOk());

        mockMvc.perform(get("/api/credits/transactions").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].amount").value(30000));

        mockMvc.perform(get("/api/credits/balance").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditBalance").value(30000));
    }

    // 잘못된 거래 내역 페이징 요청 거부
    @Test
    void rejectsInvalidPagination() throws Exception {

        mockMvc.perform(
                        get("/api/credits/transactions")
                                .header("Authorization", "Bearer " + token)
                                .param("page", "-1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        get("/api/credits/transactions")
                                .header("Authorization", "Bearer " + token)
                                .param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    // 비로그인 사용자의 크레딧 API 접근 차단
    @Test
    void requiresAuthentication() throws Exception {

        mockMvc.perform(get("/api/credits/balance")).andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/credits/transactions")).andExpect(status().isUnauthorized());

        mockMvc.perform(
                        post("/api/credits/charge")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"amount": 10000}
                                        """))
                .andExpect(status().isUnauthorized());
    }
}
