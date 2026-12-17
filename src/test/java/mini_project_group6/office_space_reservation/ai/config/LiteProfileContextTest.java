package mini_project_group6.office_space_reservation.ai.config;

import static org.assertj.core.api.Assertions.assertThat;

import mini_project_group6.office_space_reservation.ai.port.MemberStatusPort;
import mini_project_group6.office_space_reservation.ai.port.mock.MockWorkspaceService;
import mini_project_group6.office_space_reservation.ai.service.WorkspaceAgentService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** lite 프로필이 백엔드 도메인 빈들과 충돌 없이 기동되고 MockWorkspaceService + SimpleVectorStore를 사용하는지 검증합니다. */
@SpringBootTest
@ActiveProfiles("lite")
class LiteProfileContextTest {

    @Autowired private WorkspaceAgentService workspaceAgentService;
    @Autowired private MemberStatusPort memberStatusPort;
    @Autowired private VectorStore vectorStore;

    @Test
    void liteProfileBootsCleanlyWithMockAndSimpleVectorStore() {
        assertThat(workspaceAgentService).isNotNull();
        assertThat(memberStatusPort).isInstanceOf(MockWorkspaceService.class);
        assertThat(vectorStore).isInstanceOf(SimpleVectorStore.class);
    }
}
