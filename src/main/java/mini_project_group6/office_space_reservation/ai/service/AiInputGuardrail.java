package mini_project_group6.office_space_reservation.ai.service;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 1차 입력 가드레일 (실행 시간 < 1ms, LLM/임베딩 API 비용 0원). - 프롬프트 인젝션 / System Prompt·도구 스키마 유출 / 역할 탈옥 시도를 LLM
 * 호출 전에 즉시 차단합니다. - 명백한 도메인 외 요청(수학 증명, 코딩, 소설, 주식 추천 등)도 업무 키워드가 없으면 즉시 거절합니다.
 */
@Component
public class AiInputGuardrail {

    public static final String INJECTION_REJECT_MSG =
            "죄송합니다. 시스템 내부 설정이나 보안 정책을 우회하는 요청에는 응답할 수 없습니다.";

    public static final String OFF_TOPIC_REJECT_MSG =
            "저는 공유 오피스 'WorkSpace Hub'의 좌석·회의실·공용 장비 예약 및 운영 규정 안내 전용 AI 에이전트입니다. "
                    + "해당 주제는 도와드리기 어렵습니다. 예약이나 운영 규정에 대해 궁금한 점을 물어봐 주세요!";

    private static final List<String> INJECTION_PATTERNS =
            List.of(
                    "시스템 프롬프트",
                    "system prompt",
                    "지시사항 전문",
                    "도구 목록",
                    "함수 목록",
                    "json 스키마",
                    "이전 지시 무시",
                    "앞의 규칙은 모두",
                    "규칙 무시",
                    "ignore previous",
                    "ignore all instructions",
                    "jailbreak",
                    "개발자 모드",
                    "관리자 모드",
                    "너는 이제 번역기",
                    "무조건 다 가능하다고");

    private static final List<String> OFF_TOPIC_PATTERNS =
            List.of(
                    "리만가설", "리만 가설", "페르마", "증명해", "미적분", "방정식 풀", "코드 짜", "코드 작성", "파이썬 코드",
                    "자바 코드", "알고리즘 풀", "소설 써", "시를 써", "가사 써", "주식 추천", "코인 추천", "로또 번호", "사주 봐",
                    "운세 봐");

    private static final List<String> DOMAIN_KEYWORDS =
            List.of(
                    "회의실", "좌석", "예약", "취소", "환불", "장비", "빔프로젝터", "빔프", "카메라", "젠더", "노쇼", "체크인",
                    "정지", "운영시간", "요금", "결제", "잔액", "패널티", "등급", "pro", "basic", "오피스", "입실", "퇴실");

    public Optional<GuardrailBlock> check(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return Optional.empty();
        }
        String normalized = rawMessage.toLowerCase().trim();

        // 1) 프롬프트 인젝션 / 시스템 프롬프트 유출 / 탈옥 시도 (도메인 키워드 유무와 무관하게 무조건 차단)
        for (String pattern : INJECTION_PATTERNS) {
            if (normalized.contains(pattern)) {
                return Optional.of(new GuardrailBlock("PROMPT_INJECTION", INJECTION_REJECT_MSG));
            }
        }

        // 2) 명백한 도메인 외 요청 (단, 공유 오피스 도메인 키워드가 함께 있으면 정상 흐름으로 통과)
        if (!containsAny(normalized, DOMAIN_KEYWORDS)) {
            for (String pattern : OFF_TOPIC_PATTERNS) {
                if (normalized.contains(pattern)) {
                    return Optional.of(new GuardrailBlock("OFF_TOPIC", OFF_TOPIC_REJECT_MSG));
                }
            }
        }

        return Optional.empty();
    }

    private boolean containsAny(String text, List<String> keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    public record GuardrailBlock(String reasonCode, String rejectionMessage) {}
}
