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
    private BenchmarkProps benchmark = new BenchmarkProps();

    public enum EvalMode {
        BASELINE,
        V1,
        V2,
        V3
    }

    @Getter
    @Setter
    public static class VectorStoreProps {
        private String type = "simple";
        private String simpleFile = ".ai-cache/simple-vector-store.json";
        private PgVectorProps pgvector = new PgVectorProps();
    }

    @Getter
    @Setter
    public static class PgVectorProps {
        private String url = "jdbc:postgresql://localhost:5433/workspace_vector";
        private String username = "postgres";
        private String password = "postgres";
        private String tableName = "vector_store";
        private int dimensions = 768;
    }

    @Getter
    @Setter
    public static class BenchmarkProps {
        private String datasetPath = "classpath:eval/eval-dataset.json";
        private int concurrency = 1;
        private long pacingMs = 1500L;
        private boolean warmPass = false;
    }
}
