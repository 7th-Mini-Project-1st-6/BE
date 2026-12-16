package mini_project_group6.office_space_reservation.config;

import mini_project_group6.office_space_reservation.ai.port.BookingCommandPort;
import mini_project_group6.office_space_reservation.ai.port.mock.MockWorkspaceService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class WorkspacePortConfig {

    // MockWorkspaceService가 자신의 @ConditionalOnMissingBean 조건 때문에 등록되지 않아 여기서 등록한다.
    @Bean
    @ConditionalOnMissingBean(BookingCommandPort.class)
    public MockWorkspaceService workspacePorts() {
        return new MockWorkspaceService();
    }
}
