package mini_project_group6.office_space_reservation.ai.rag;

import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.ai.config.AiProperties;
import mini_project_group6.office_space_reservation.ai.observability.AiTraceContext;
import mini_project_group6.office_space_reservation.ai.port.PolicyCategory;
import mini_project_group6.office_space_reservation.ai.tool.WorkspaceTools;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** Agentic RAG 진입점 Tool (V1 / V2). V2 토큰 다이어트: 간결한 Tool/Param 설명으로 매 요청 입력 토큰 오버헤드 최소화. */
@Component
@RequiredArgsConstructor
public class PolicySearchTool {

    private final PolicySearchService policySearchService;
    private final AiProperties aiProperties;

    @Tool(description = "공식 운영 규정(운영시간·예약제한·등급요금·장비·환불·체크인·노쇼·정지) 검색. 단순 인사나 개인 조회만 묻는 질문에는 호출 금지.")
    public String searchWorkspacePolicy(
            @ToolParam(description = "핵심 검색어") String query,
            @ToolParam(description = "BOOKING|PAYMENT|EQUIPMENT|PENALTY|ALL", required = false)
                    PolicyCategory category,
            ToolContext toolContext) {
        AiTraceContext trace = null;
        if (toolContext != null
                && toolContext.getContext().get(WorkspaceTools.CTX_TRACE)
                        instanceof AiTraceContext t) {
            trace = t;
            trace.emitStatus("TOOL", "searchWorkspacePolicy", "운영 규정을 검색하고 있습니다...");
        }
        return switch (aiProperties.getEvalMode()) {
            case V3 -> policySearchService.searchV3(query, category, trace);
            case V2 -> policySearchService.searchV2(query, category, trace);
            default -> policySearchService.searchV1(query, category, trace);
        };
    }
}
