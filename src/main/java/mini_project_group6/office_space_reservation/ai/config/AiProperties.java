package mini_project_group6.office_space_reservation.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.ai")
public class AiProperties {

    private EvalMode evalMode = EvalMode.BASELINE;
    private String policyPath = "file:operating-policy.md";
    private int maxConcurrentRequests = 20;
    private int chatTimeoutSeconds = 15;
    private VectorStoreProps vectorStore = new VectorStoreProps();

    public enum EvalMode {
        BASELINE,
        V1,
        V2
    }

    @Getter
    @Setter
    public static class VectorStoreProps {
        private String type = "simple";
        private String simpleFile = ".ai-cache/simple-vector-store.json";
    }
}
