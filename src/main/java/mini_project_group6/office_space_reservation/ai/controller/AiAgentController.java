package mini_project_group6.office_space_reservation.ai.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.ai.etl.PolicyIngestionService;
import mini_project_group6.office_space_reservation.ai.etl.PolicyIngestionService.IngestionResult;
import mini_project_group6.office_space_reservation.ai.rag.PolicySearchService;
import mini_project_group6.office_space_reservation.ai.service.AiServingGuard.GuardRejectedException;
import mini_project_group6.office_space_reservation.ai.service.WorkspaceAgentService;
import mini_project_group6.office_space_reservation.ai.service.WorkspaceAgentService.AgentChatResult;
import mini_project_group6.office_space_reservation.ai.tool.WorkspaceSafeTools.ConfirmActionResponse;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequiredArgsConstructor
public class AiAgentController {

    private final WorkspaceAgentService workspaceAgentService;
    private final PolicyIngestionService policyIngestionService;
    private final PolicySearchService policySearchService;
    private final CurrentUserResolver currentUserResolver;

    @PostMapping("/api/v1/ai/chat")
    public AgentChatResult chat(
            Authentication authentication,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody ChatRequest request) {
        Long userId = currentUserResolver.resolveUserId(authentication, headerUserId);
        return workspaceAgentService.chat(userId, request.conversationId(), request.message());
    }

    /**
     * Next.js 프론트엔드용 SSE 비동기 스트리밍 채팅 엔드포인트. - 프록시 버퍼링 방지를 위해 X-Accel-Buffering: no, Cache-Control:
     * no-cache 헤더를 설정합니다.
     */
    @PostMapping(value = "/api/v1/ai/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(
            Authentication authentication,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody ChatRequest request,
            HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
        Long userId = currentUserResolver.resolveUserId(authentication, headerUserId);
        return workspaceAgentService.chatStream(
                userId, request.conversationId(), request.message());
    }

    /** 프론트엔드 [예약 확정] / [취소 확정] 버튼 직결 API (LLM을 거치지 않고 1회성 토큰 즉시 실행). */
    @PostMapping("/api/v1/ai/actions/{token}/confirm")
    public ConfirmActionResponse confirmDirectAction(
            Authentication authentication,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(defaultValue = "default") String conversationId,
            @PathVariable String token) {
        Long userId = currentUserResolver.resolveUserId(authentication, headerUserId);
        return workspaceAgentService.confirmDirectAction(userId, conversationId, token);
    }

    @DeleteMapping("/api/v1/ai/conversations/{conversationId}")
    public ResponseEntity<Void> clearConversation(
            Authentication authentication,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @PathVariable String conversationId) {
        Long userId = currentUserResolver.resolveUserId(authentication, headerUserId);
        workspaceAgentService.clearConversation(userId, conversationId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/v1/admin/ai/reindex")
    public IngestionResult reindex(@RequestParam(defaultValue = "true") boolean force)
            throws IOException {
        IngestionResult result = policyIngestionService.ingestIfChanged(force);
        policySearchService.evictAllCache();
        return result;
    }

    @ExceptionHandler(GuardRejectedException.class)
    public ResponseEntity<Map<String, String>> handleGuardRejected(GuardRejectedException ex) {
        return ResponseEntity.status(ex.getHttpStatus())
                .body(Map.of("errorCode", ex.getErrorCode(), "message", ex.getMessage()));
    }

    public record ChatRequest(String conversationId, @NotBlank @Size(max = 1000) String message) {}
}
