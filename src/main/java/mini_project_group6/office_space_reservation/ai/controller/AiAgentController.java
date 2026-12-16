package mini_project_group6.office_space_reservation.ai.controller;

import mini_project_group6.office_space_reservation.ai.etl.PolicyIngestionService;
import mini_project_group6.office_space_reservation.ai.etl.PolicyIngestionService.IngestionResult;
import mini_project_group6.office_space_reservation.ai.rag.PolicySearchService;
import mini_project_group6.office_space_reservation.ai.service.AiServingGuard.GuardRejectedException;
import mini_project_group6.office_space_reservation.ai.service.WorkspaceAgentService;
import mini_project_group6.office_space_reservation.ai.service.WorkspaceAgentService.AgentChatResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class AiAgentController {

    private final WorkspaceAgentService workspaceAgentService;
    private final PolicyIngestionService policyIngestionService;
    private final PolicySearchService policySearchService;

    @PostMapping("/api/v1/ai/chat")
    public AgentChatResult chat(
            @RequestHeader(value = "X-User-Id", defaultValue = "1") Long userId,
            @Valid @RequestBody ChatRequest request
    ) {
        return workspaceAgentService.chat(userId, request.conversationId(), request.message());
    }

    @PostMapping("/api/v1/admin/ai/reindex")
    public IngestionResult reindex(
            @RequestParam(defaultValue = "true") boolean force
    ) throws IOException {
        IngestionResult result = policyIngestionService.ingestIfChanged(force);
        policySearchService.evictAllCache();
        return result;
    }

    @ExceptionHandler(GuardRejectedException.class)
    public ResponseEntity<Map<String, String>> handleGuardRejected(GuardRejectedException ex) {
        return ResponseEntity.status(ex.getHttpStatus())
                .body(Map.of("errorCode", ex.getErrorCode(), "message", ex.getMessage()));
    }

    public record ChatRequest(
            String conversationId,
            @NotBlank @Size(max = 1000) String message
    ) {
    }
}
