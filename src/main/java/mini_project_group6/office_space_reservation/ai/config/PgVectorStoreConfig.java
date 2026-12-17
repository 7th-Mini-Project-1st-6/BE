package mini_project_group6.office_space_reservation.ai.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore.PgDistanceType;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore.PgIndexType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * PGvector 전용 Dual DataSource 격리 설정. - app.ai.vector-store.type=pgvector일 때만 활성화됩니다. - 전용
 * HikariDataSource와 JdbcTemplate을 Spring 기본 DataSource/JdbcTemplate 빈으로 노출하지 않고 전용 래퍼(Holder)로
 * 격리하므로, 메인 MariaDB/H2 JPA·JdbcTemplate 자동설정과 충돌이 전혀 발생하지 않습니다.
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.ai.vector-store.type", havingValue = "pgvector")
public class PgVectorStoreConfig {

    public record PgVectorJdbcHolder(JdbcTemplate jdbcTemplate) {}

    private final AiProperties aiProperties;
    private HikariDataSource pgVectorDataSource;

    @Bean
    public PgVectorJdbcHolder pgVectorJdbcHolder() {
        AiProperties.PgVectorProps props = aiProperties.getVectorStore().getPgvector();
        HikariConfig config = new HikariConfig();
        config.setPoolName("PgVectorHikariPool");
        config.setDriverClassName("org.postgresql.Driver");
        config.setJdbcUrl(props.getUrl());
        config.setUsername(props.getUsername());
        config.setPassword(props.getPassword());
        config.setMaximumPoolSize(5);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(5_000L);

        this.pgVectorDataSource = new HikariDataSource(config);
        log.info("[PGVECTOR] Initialized isolated HikariCP pool -> {}", props.getUrl());
        return new PgVectorJdbcHolder(new JdbcTemplate(this.pgVectorDataSource));
    }

    @Bean
    public VectorStore vectorStore(
            PgVectorJdbcHolder pgVectorJdbcHolder, EmbeddingModel embeddingModel) {
        AiProperties.PgVectorProps props = aiProperties.getVectorStore().getPgvector();
        log.info(
                "[PGVECTOR] Building PgVectorStore (table={}, dimensions={}, index=HNSW, distance=COSINE)",
                props.getTableName(),
                props.getDimensions());
        return PgVectorStore.builder(pgVectorJdbcHolder.jdbcTemplate(), embeddingModel)
                .vectorTableName(props.getTableName())
                .dimensions(props.getDimensions())
                .distanceType(PgDistanceType.COSINE_DISTANCE)
                .indexType(PgIndexType.HNSW)
                .initializeSchema(true)
                .build();
    }

    @PreDestroy
    public void shutdownPool() {
        if (this.pgVectorDataSource != null && !this.pgVectorDataSource.isClosed()) {
            this.pgVectorDataSource.close();
            log.info("[PGVECTOR] Closed isolated HikariCP pool");
        }
    }
}
