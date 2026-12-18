package mini_project_group6.office_space_reservation.domain.payment.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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
            "spring.datasource.url=jdbc:h2:mem:payment-api-test;MODE=MariaDB",
            "app.auth.token-validity=1h"
        })
@ActiveProfiles("test")
@AutoConfigureMockMvc
class PaymentApiTest {

    @Autowired private MockMvc mockMvc;

    @Autowired private MemberRepository memberRepository;

    @Autowired private RoomRepository roomRepository;

    private static final String PASSWORD = "password1234";
    private static final long INITIAL_CREDIT = 15000L;
    private static final long PAYMENT_AMOUNT = 10000L;
    // 운영정책 기준 시간대
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private String username;
    private String token;
    private Room room;
    private LocalDateTime startAt;

    @BeforeEach
    void setUp() throws Exception {

        username = uniqueUsername();
        token = signupAndGetToken(username);

        grantCredit(username, INITIAL_CREDIT);

        room =
                roomRepository.saveAndFlush(
                        new Room(
                                "payment-api-" + UUID.randomUUID(),
                                1,
                                RoomType.MEETING_ROOM,
                                4,
                                5000L,
                                List.of(),
                                "결제 API 테스트"));

        startAt =
                LocalDateTime.now(KST)
                        .plusDays(2)
                        .withHour(10)
                        .withMinute(0)
                        .withSecond(0)
                        .withNano(0);
    }

    private String uniqueUsername() {
        return "payment-" + UUID.randomUUID().toString().substring(0, 12);
    }

    // 실제 회원가입 API 호출 및 JWT 발급
    private String signupAndGetToken(String username) throws Exception {

        String body =
                """
                {
                    "username": "%s",
                    "password": "%s",
                    "confirmPassword": "%s",
                    "name": "결제 테스트",
                    "email": "%s@example.com",
                    "phone": "010-1234-5678",
                    "nickname": "결제"
                }
                """
                        .formatted(username, PASSWORD, PASSWORD, username);

        ResultActions result =
                mockMvc.perform(
                        post("/api/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body));

        result.andExpect(status().isCreated());

        return JsonPath.read(
                result.andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    // 테스트용 크레딧 지급
    private void grantCredit(String username, long amount) {

        var member = memberRepository.findByUsername(username).orElseThrow();

        member.restoreCredit(amount);

        memberRepository.saveAndFlush(member);
    }

    // 실제 DB 크레딧 잔액 조회
    private long getCreditBalance(String username) {

        return memberRepository.findByUsername(username).orElseThrow().getCreditBalance();
    }

    // 실제 예약 신청 API 호출
    private Long createReservation() throws Exception {

        String body =
                """
                {
                    "roomId": %d,
                    "title": "결제 API 테스트",
                    "attendeeCount": 2,
                    "startAt": "%s",
                    "endAt": "%s"
                }
                """
                        .formatted(room.getId(), startAt, startAt.plusHours(1));

        ResultActions result =
                mockMvc.perform(
                        post("/api/reservations")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body));

        result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.totalAmount").value(PAYMENT_AMOUNT));

        Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");

        return id.longValue();
    }

    // 결제 API 요청
    private ResultActions pay(Long reservationId, String accessToken) throws Exception {

        return mockMvc.perform(
                post("/api/reservations/{reservationId}/payment", reservationId)
                        .header("Authorization", "Bearer " + accessToken));
    }

    // 결제 내역 조회 API 요청
    private ResultActions getPayments(Long reservationId, String accessToken) throws Exception {

        return mockMvc.perform(
                get("/api/reservations/{reservationId}/payments", reservationId)
                        .header("Authorization", "Bearer " + accessToken));
    }

    // 정상 결제 및 예약 확정
    @Test
    void payReservationSuccess() throws Exception {

        Long reservationId = createReservation();

        pay(reservationId, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationId").value(reservationId))
                .andExpect(jsonPath("$.amount").value(PAYMENT_AMOUNT))
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.refundedAmount").value(0))
                .andExpect(jsonPath("$.paidAt").isNotEmpty());

        assertEquals(5000L, getCreditBalance(username));

        mockMvc.perform(
                        get("/api/reservations/{reservationId}", reservationId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    // 결제 내역 조회
    @Test
    void getPaymentsSuccess() throws Exception {

        Long reservationId = createReservation();

        pay(reservationId, token).andExpect(status().isOk());

        getPayments(reservationId, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("PAID"))
                .andExpect(jsonPath("$[0].amount").value(PAYMENT_AMOUNT));
    }

    // 아직 결제하지 않은 예약의 결제 내역 조회
    @Test
    void getEmptyPayments() throws Exception {

        Long reservationId = createReservation();

        getPayments(reservationId, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // 예약 취소 및 크레딧 자동 환불
    @Test
    void cancelReservationAndRefund() throws Exception {

        Long reservationId = createReservation();

        pay(reservationId, token).andExpect(status().isOk());

        assertEquals(5000L, getCreditBalance(username));

        mockMvc.perform(
                        delete("/api/reservations/{reservationId}", reservationId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertEquals(INITIAL_CREDIT, getCreditBalance(username));

        getPayments(reservationId, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("REFUNDED"))
                .andExpect(jsonPath("$[0].refundedAmount").value(PAYMENT_AMOUNT))
                .andExpect(jsonPath("$[0].refundedAt").isNotEmpty());

        mockMvc.perform(
                        get("/api/reservations/{reservationId}", reservationId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    // 크레딧 부족
    @Test
    void insufficientCredit() throws Exception {

        Long reservationId = createReservation();

        var member = memberRepository.findByUsername(username).orElseThrow();

        member.deductCredit(10000L);

        memberRepository.saveAndFlush(member);

        pay(reservationId, token)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        assertEquals(5000L, getCreditBalance(username));

        getPayments(reservationId, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // 중복 결제 방지
    @Test
    void preventDuplicatePayment() throws Exception {

        Long reservationId = createReservation();

        pay(reservationId, token).andExpect(status().isOk());

        pay(reservationId, token).andExpect(status().isConflict());

        assertEquals(5000L, getCreditBalance(username));

        getPayments(reservationId, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    // 다른 회원의 예약 결제 방지
    @Test
    void cannotPayOtherMembersReservation() throws Exception {

        Long reservationId = createReservation();

        String otherUsername = uniqueUsername();
        String otherToken = signupAndGetToken(otherUsername);

        grantCredit(otherUsername, INITIAL_CREDIT);

        pay(reservationId, otherToken).andExpect(status().isNotFound());

        assertEquals(INITIAL_CREDIT, getCreditBalance(username));
        assertEquals(INITIAL_CREDIT, getCreditBalance(otherUsername));

        getPayments(reservationId, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // 다른 회원의 결제 내역 조회 방지
    @Test
    void cannotGetOtherMembersPayments() throws Exception {

        Long reservationId = createReservation();

        pay(reservationId, token).andExpect(status().isOk());

        String otherToken = signupAndGetToken(uniqueUsername());

        getPayments(reservationId, otherToken).andExpect(status().isNotFound());
    }

    // 토큰 없는 요청 차단
    @Test
    void cannotAccessWithoutToken() throws Exception {

        Long reservationId = createReservation();

        mockMvc.perform(post("/api/reservations/{reservationId}/payment", reservationId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/reservations/{reservationId}/payments", reservationId))
                .andExpect(status().isUnauthorized());

        assertEquals(INITIAL_CREDIT, getCreditBalance(username));
    }

    // 잘못된 JWT 토큰 차단
    @Test
    void cannotAccessWithInvalidToken() throws Exception {

        Long reservationId = createReservation();

        pay(reservationId, "invalid-token").andExpect(status().isUnauthorized());

        getPayments(reservationId, "invalid-token").andExpect(status().isUnauthorized());

        assertEquals(INITIAL_CREDIT, getCreditBalance(username));
    }
}
