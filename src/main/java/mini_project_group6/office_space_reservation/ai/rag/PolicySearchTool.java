package mini_project_group6.office_space_reservation.ai.rag;

import mini_project_group6.office_space_reservation.ai.observability.AiTraceContext;
import mini_project_group6.office_space_reservation.ai.port.PolicyCategory;
import mini_project_group6.office_space_reservation.ai.tool.WorkspaceTools;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * Agentic RAG 진입점 Tool (V1+).
 * 단순 인사나 순수 DB 조회에는 호출되지 않고, 운영 규정·정책 확인이 필요할 때만 LLM이 선택 호출합니다.
 */
@Component
@RequiredArgsConstructor
public class PolicySearchTool {

    private final PolicySearchService policySearchService;

    @Tool(description = "공유 오피스 운영시간, 예약 단위/최대시간, 1인 좌석·회의실 요금, 공용 장비 대여, 취소·환불, 체크인·노쇼·예약 정지 등 공식 운영 규정을 검색합니다. 단순 인사나 개인 예약 목록/잔액만 묻는 질문에는 호출하지 마세요.")
    public String searchWorkspacePolicy(
            @ToolParam(description = "검색할 규정 핵심 질문 (예: 노쇼 정지 해제 후 초기화 기준)") String query,
            @ToolParam(description = "규정 카테고리: BOOKING(예약/운영시간), PAYMENT(요금/등급/환불), EQUIPMENT(공용장비), PENALTY(체크인/노쇼/정지), ALL(전체)", required = false) PolicyCategory category,
            ToolContext toolContext
    ) {
        AiTraceContext trace = null;
        if (toolContext != null && toolContext.getContext().get(WorkspaceTools.CTX_TRACE) instanceof AiTraceContext t) {
            trace = t;
        }
        return policySearchService.searchV1(query, category, trace);
    }
}
