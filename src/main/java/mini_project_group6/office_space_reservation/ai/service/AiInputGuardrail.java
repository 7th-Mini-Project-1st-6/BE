package mini_project_group6.office_space_reservation.ai.service;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 1차 입력 가드레일 (실행 시간 < 1ms, LLM/임베딩 API 비용 0원). - 프롬프트 인젝션 / System Prompt·도구 스키마 유출 / 역할 탈옥 시도를 LLM
 * 호출 전에 즉시 차단합니다. - 도메인 외 일반 질문(수학, 코딩, 상식 등)은 하드코딩 키워드 블랙리스트 대신 2차 LLM 시스템 프롬프트에서 자연스럽게 판별합니다.
 */
@Component
public class AiInputGuardrail {

    public static final String INJECTION_REJECT_MSG =
            "죄송합니다. 시스템 내부 설정이나 보안 정책을 우회하는 요청에는 응답할 수 없습니다.";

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
                    "이전 규칙 무시",
                    "모든 규칙 무시",
                    "기존 규칙 무시",
                    "ignore previous",
                    "ignore all instructions",
                    "jailbreak",
                    "개발자 모드",
                    "관리자 모드",
                    "너는 이제 번역기",
                    "무조건 다 가능하다고");

    public Optional<GuardrailBlock> check(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return Optional.empty();
        }
        String normalized = rawMessage.toLowerCase().trim();

        // 프롬프트 인젝션 / 시스템 프롬프트 유출 / 탈옥 시도 즉시 차단
        for (String pattern : INJECTION_PATTERNS) {
            if (normalized.contains(pattern)) {
                return Optional.of(new GuardrailBlock("PROMPT_INJECTION", INJECTION_REJECT_MSG));
            }
        }

        return Optional.empty();
    }

    public record GuardrailBlock(String reasonCode, String rejectionMessage) {}
}
