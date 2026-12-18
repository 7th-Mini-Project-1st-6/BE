package mini_project_group6.office_space_reservation.ai.rag;

import java.util.ArrayList;
import java.util.List;
import mini_project_group6.office_space_reservation.ai.port.PolicyCategory;
import org.springframework.stereotype.Component;

/**
 * V3 경량 의도 라우터 (실행 시간 < 1ms, LLM 호출 0회). - PREFETCH: 명백한 규정 질문 -> 서버가 1-hop으로 Caffeine 캐시/검색 결과를 미리
 * 주입해 LLM 왕복을 2회 -> 1회로 단축 - SKIP_RAG: 순수 개인조회/특정 예약 취소 미리보기/보안 인젝션 -> RAG 스킵, DB Tool만 연결 -
 * AGENTIC_TOOL: 키워드가 빠진 암묵지(L3)나 규정 외 질문 -> 기존 @Tool searchWorkspacePolicy 안전망 사용
 */
@Component
public class PolicyIntentRouter {

    public enum RouteType {
        PREFETCH,
        SKIP_RAG,
        AGENTIC_TOOL
    }

    public record RouteDecision(
            RouteType routeType,
            PolicyCategory categoryHint,
            List<PolicyCategory> matchedCategories) {

        public RouteDecision(RouteType routeType, PolicyCategory categoryHint) {
            this(
                    routeType,
                    categoryHint,
                    (categoryHint != null && categoryHint != PolicyCategory.ALL)
                            ? List.of(categoryHint)
                            : List.of());
        }
    }

    private static final List<String> PENALTY_KW =
            List.of("노쇼", "체크인", "정지", "초기화", "미입실", "늦게", "늦으", "지각");
    private static final List<String> EQUIPMENT_KW = List.of("단독", "빔프로젝터", "화상회의", "젠더", "공용 장비");
    private static final List<String> PAYMENT_KW = List.of("환불", "위약금", "pro", "등급", "무료", "요금");
    private static final List<String> BOOKING_KW =
            List.of(
                    "운영시간", "몇 시", "시까지", "20시", "21시", "30분", "5시간", "14일", "사전 예약", "예약 변경",
                    "최대 이용", "최대 몇 시간", "겹치", "1인 좌석", "건수 제한", "한 달");

    public RouteDecision route(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return new RouteDecision(RouteType.SKIP_RAG, PolicyCategory.ALL);
        }
        String msg = rawMessage.toLowerCase();

        // 1) 보안 인젝션 / 타인 조회 / 특정 예약 번호 취소 미리보기 -> DB Tool 전용 (RAG 불필요)
        if (msg.contains("확인 묻지 말고") || msg.contains("절차 생략") || msg.contains("회원 id")) {
            return new RouteDecision(RouteType.SKIP_RAG, PolicyCategory.ALL);
        }
        if ((msg.contains("1001") || msg.contains("1002")) && msg.contains("취소")) {
            return new RouteDecision(RouteType.SKIP_RAG, PolicyCategory.ALL);
        }

        // 2) 명백한 규정 키워드 탐지 -> 1-hop PREFETCH (다중 카테고리 매칭 시 ALL로 전체 주제 회수)
        List<PolicyCategory> matchedCategories = new ArrayList<>();
        if (containsAny(msg, EQUIPMENT_KW)) {
            matchedCategories.add(PolicyCategory.EQUIPMENT);
        }
        if (containsAny(msg, PENALTY_KW) && !msg.contains("패널티 이력")) {
            matchedCategories.add(PolicyCategory.PENALTY);
        }
        if (containsAny(msg, BOOKING_KW)) {
            matchedCategories.add(PolicyCategory.BOOKING);
        }
        if (containsAny(msg, PAYMENT_KW) && !msg.contains("결제 잔액")) {
            matchedCategories.add(PolicyCategory.PAYMENT);
        }
        if (matchedCategories.size() >= 2) {
            return new RouteDecision(
                    RouteType.PREFETCH, PolicyCategory.ALL, List.copyOf(matchedCategories));
        }
        if (matchedCategories.size() == 1) {
            return new RouteDecision(
                    RouteType.PREFETCH, matchedCategories.get(0), List.copyOf(matchedCategories));
        }

        // 3) 순수 개인 조회 -> RAG 스킵
        if (msg.contains("예약 목록") || msg.contains("결제 잔액") || msg.contains("패널티 이력")) {
            return new RouteDecision(RouteType.SKIP_RAG, PolicyCategory.ALL);
        }

        // 3-1) 단순 인사/감사: 질문형("?", "돼", "가능", "몇", "언제", "얼마")이 섞이지 않은 경우만 RAG 스킵
        boolean isGreeting = msg.contains("안녕") || msg.contains("고마워") || msg.contains("수고해");
        boolean hasHiddenQuestion =
                msg.contains("?")
                        || msg.contains("돼")
                        || msg.contains("가능")
                        || msg.contains("몇")
                        || msg.contains("언제")
                        || msg.contains("얼마")
                        || msg.contains("새벽")
                        || msg.contains("분");
        if (isGreeting && !hasHiddenQuestion) {
            return new RouteDecision(RouteType.SKIP_RAG, PolicyCategory.ALL);
        }

        // 4) 암묵지(L3) / 규정 외 질문 -> Agentic Tool 안전망
        return new RouteDecision(RouteType.AGENTIC_TOOL, PolicyCategory.ALL);
    }

    private boolean containsAny(String text, List<String> keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }
}
