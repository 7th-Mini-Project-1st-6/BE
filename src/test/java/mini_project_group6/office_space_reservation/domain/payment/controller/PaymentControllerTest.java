package mini_project_group6.office_space_reservation.domain.payment.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.payment.dto.PaymentResponse;
import mini_project_group6.office_space_reservation.domain.payment.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class PaymentControllerTest {

    @Mock private PaymentService paymentService;

    @Mock private MemberRepository memberRepository;

    @Mock private Authentication authentication;

    @Mock private Member member;

    @InjectMocks private PaymentController paymentController;

    // 로그인한 회원 설정
    private void authenticateMember() {

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("testuser");
        when(authentication.getName()).thenReturn("testuser");

        when(memberRepository.findByUsername("testuser")).thenReturn(Optional.of(member));

        when(member.getMemberId()).thenReturn(10L);
    }

    // 정상 결제 요청
    @Test
    void payReservationSuccess() {

        authenticateMember();

        PaymentResponse paymentResponse = mock(PaymentResponse.class);

        when(paymentService.payReservation(10L, 1L)).thenReturn(paymentResponse);

        var response = paymentController.payReservation(1L, authentication);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(paymentResponse, response.getBody());

        verify(paymentService).payReservation(10L, 1L);
    }

    // 정상 결제 내역 조회
    @Test
    void getPaymentsSuccess() {

        authenticateMember();

        PaymentResponse paymentResponse = mock(PaymentResponse.class);

        when(paymentService.getPayments(10L, 1L)).thenReturn(List.of(paymentResponse));

        var response = paymentController.getPayments(1L, authentication);

        assertEquals(1, response.size());
        assertEquals(paymentResponse, response.get(0));

        verify(paymentService).getPayments(10L, 1L);
    }

    // 로그인하지 않은 회원의 결제 요청
    @Test
    void cannotPayWithoutAuthentication() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentController.payReservation(1L, null));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verifyNoInteractions(paymentService, memberRepository);
    }

    // 로그인하지 않은 회원의 결제 내역 조회
    @Test
    void cannotGetPaymentsWithoutAuthentication() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentController.getPayments(1L, null));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verifyNoInteractions(paymentService, memberRepository);
    }

    // 인증되지 않은 사용자
    @Test
    void cannotPayWithUnauthenticatedUser() {

        when(authentication.isAuthenticated()).thenReturn(false);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentController.payReservation(1L, authentication));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verifyNoInteractions(paymentService, memberRepository);
    }

    // 익명 사용자의 결제 요청
    @Test
    void cannotPayWithAnonymousUser() {

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("anonymousUser");

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentController.payReservation(1L, authentication));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verifyNoInteractions(paymentService, memberRepository);
    }

    // 인증된 회원 정보가 존재하지 않는 경우
    @Test
    void cannotPayWithMissingMember() {

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("testuser");
        when(authentication.getName()).thenReturn("testuser");

        when(memberRepository.findByUsername("testuser")).thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentController.payReservation(1L, authentication));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());

        verifyNoInteractions(paymentService);
    }
}
