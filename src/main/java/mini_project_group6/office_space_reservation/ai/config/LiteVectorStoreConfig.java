package mini_project_group6.office_space_reservation.ai.config;

import java.io.File;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "app.ai.vector-store.type",
        havingValue = "simple",
        matchIfMissing = true)
public class LiteVectorStoreConfig {

    private final AiProperties aiProperties;

    @Bean
    public VectorStore vectorStore(EmbeddingModel embeddingModel) {
        SimpleVectorStore store = SimpleVectorStore.builder(embeddingModel).build();
        File cacheFile = resolveStoreFile(aiProperties);
        if (cacheFile.exists() && cacheFile.length() > 0) {
            store.load(cacheFile);
            log.info(
                    "[VECTOR_STORE] Loaded cached SimpleVectorStore ({}) from {}",
                    aiProperties.getEvalMode(),
                    cacheFile.getPath());
        } else {
            log.info(
                    "[VECTOR_STORE] Initialized empty SimpleVectorStore (mode={})",
                    aiProperties.getEvalMode());
        }
        return store;
    }

    public static File resolveStoreFile(AiProperties props) {
        String basePath = props.getVectorStore().getSimpleFile();
        String cacheTag =
                (props.getEvalMode() == AiProperties.EvalMode.BASELINE) ? "BASELINE" : "V1";
        if (basePath.endsWith(".json")) {
            return new File(
                    basePath.substring(0, basePath.length() - 5) + "-" + cacheTag + ".json");
        }
        return new File(basePath + "-" + cacheTag + ".json");
    }
}
