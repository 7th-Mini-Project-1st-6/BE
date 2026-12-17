package mini_project_group6.office_space_reservation.ai.etl;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import lombok.extern.slf4j.Slf4j;
import mini_project_group6.office_space_reservation.ai.config.AiProperties;
import mini_project_group6.office_space_reservation.ai.config.LiteVectorStoreConfig;
import mini_project_group6.office_space_reservation.ai.config.PgVectorStoreConfig.PgVectorJdbcHolder;
import mini_project_group6.office_space_reservation.ai.port.PolicyCategory;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 정책 Markdown 문서를 VectorStore에 적재하는 ETL 서비스. - simple 모드: 로컬 .ai-cache/ 해시 비교로 증분 적재 - pgvector 모드:
 * PostgreSQL policy_ingestion_log 테이블 기반 해시 비교 + 기존 doc_id 청크 삭제 후 재적재
 */
@Slf4j
@Service
public class PolicyIngestionService {

    private final VectorStore vectorStore;
    private final AiProperties aiProperties;
    private final ResourceLoader resourceLoader;
    private final JdbcTemplate pgVectorJdbcTemplate;
    private final ReentrantLock reindexLock = new ReentrantLock();

    public PolicyIngestionService(
            VectorStore vectorStore,
            AiProperties aiProperties,
            ResourceLoader resourceLoader,
            @Autowired(required = false) PgVectorJdbcHolder pgVectorJdbcHolder) {
        this.vectorStore = vectorStore;
        this.aiProperties = aiProperties;
        this.resourceLoader = resourceLoader;
        this.pgVectorJdbcTemplate =
                (pgVectorJdbcHolder != null) ? pgVectorJdbcHolder.jdbcTemplate() : null;
    }

    /** 키워드 폴백 검색을 위해 최신 청크 목록을 메모리에 유지합니다. (PGvector 전환 시 pg_trgm/ILIKE로 대체) */
    private volatile List<Document> indexedChunks = List.of();

    @EventListener(ApplicationReadyEvent.class)
    public void ingestOnStartup() {
        try {
            IngestionResult result = ingestIfChanged(false);
            log.info(
                    "[ETL] Startup ingestion complete: skipped={} mode={} chunks={}",
                    result.skipped(),
                    result.mode(),
                    result.chunkCount());
        } catch (Exception e) {
            log.warn("[ETL] Startup ingestion skipped/failed: {}", e.getMessage());
        }
    }

    public List<Document> getIndexedChunks() {
        return indexedChunks;
    }

    public IngestionResult ingestIfChanged(boolean force) throws IOException {
        reindexLock.lock();
        try {
            Resource resource = resourceLoader.getResource(aiProperties.getPolicyPath());
            if (!resource.exists()) {
                throw new IllegalStateException(
                        "Policy file not found: " + aiProperties.getPolicyPath());
            }

            String content = resource.getContentAsString(StandardCharsets.UTF_8);
            String fileName =
                    resource.getFilename() != null ? resource.getFilename() : "operating-policy.md";
            AiProperties.EvalMode evalMode = aiProperties.getEvalMode();
            String mode = evalMode.name();

            List<Document> chunks =
                    (evalMode == AiProperties.EvalMode.BASELINE)
                            ? chunkBaseline(content, fileName)
                            : chunkStructuredV1(content, fileName);
            this.indexedChunks = Collections.unmodifiableList(chunks);

            String cacheTag = (evalMode == AiProperties.EvalMode.BASELINE) ? "BASELINE" : "V1";
            String currentHash = sha256(cacheTag + "::v1_chunker::" + content);

            // 1) PGvector 모드: PostgreSQL policy_ingestion_log 테이블 기반 멱등 적재
            if (pgVectorJdbcTemplate != null) {
                return ingestToPgVector(fileName, mode, chunks, currentHash, force);
            }

            // 2) SimpleVectorStore 모드: 로컬 파일 해시 기반 멱등 적재
            File storeFile = LiteVectorStoreConfig.resolveStoreFile(aiProperties);
            File hashFile = new File(storeFile.getParentFile(), "policy-hash-" + cacheTag + ".txt");

            if (!force && storeFile.exists() && hashFile.exists()) {
                String savedHash =
                        Files.readString(hashFile.toPath(), StandardCharsets.UTF_8).trim();
                if (currentHash.equals(savedHash)) {
                    log.info(
                            "[ETL] Policy hash unchanged (mode={}, hash={}). Skipping re-embedding.",
                            mode,
                            currentHash.substring(0, 8));
                    return new IngestionResult(true, mode, chunks.size(), currentHash);
                }
            }

            vectorStore.add(chunks);

            if (vectorStore instanceof SimpleVectorStore simpleStore) {
                if (storeFile.getParentFile() != null) {
                    storeFile.getParentFile().mkdirs();
                }
                simpleStore.save(storeFile);
                Files.writeString(hashFile.toPath(), currentHash, StandardCharsets.UTF_8);
                log.info(
                        "[ETL] Saved {} chunks (mode={}) to {}",
                        chunks.size(),
                        mode,
                        storeFile.getPath());
            }

            return new IngestionResult(false, mode, chunks.size(), currentHash);
        } finally {
            reindexLock.unlock();
        }
    }

    private IngestionResult ingestToPgVector(
            String docId, String mode, List<Document> chunks, String currentHash, boolean force) {
        pgVectorJdbcTemplate.execute(
                """
                CREATE TABLE IF NOT EXISTS policy_ingestion_log (
                    doc_id VARCHAR(255) PRIMARY KEY,
                    content_hash VARCHAR(64) NOT NULL,
                    chunk_count INT NOT NULL,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """);

        if (!force) {
            List<String> existing =
                    pgVectorJdbcTemplate.query(
                            "SELECT content_hash FROM policy_ingestion_log WHERE doc_id = ?",
                            (rs, rowNum) -> rs.getString("content_hash"),
                            docId);
            if (!existing.isEmpty() && currentHash.equals(existing.get(0))) {
                log.info(
                        "[ETL][PGVECTOR] Policy hash unchanged (docId={}, hash={}). Skipping re-embedding.",
                        docId,
                        currentHash.substring(0, 8));
                return new IngestionResult(true, mode, chunks.size(), currentHash);
            }
        }

        String tableName = aiProperties.getVectorStore().getPgvector().getTableName();
        pgVectorJdbcTemplate.update(
                "DELETE FROM " + tableName + " WHERE metadata->>'doc_id' = ?", docId);

        vectorStore.add(chunks);

        pgVectorJdbcTemplate.update(
                """
                INSERT INTO policy_ingestion_log (doc_id, content_hash, chunk_count, updated_at)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (doc_id) DO UPDATE SET
                    content_hash = EXCLUDED.content_hash,
                    chunk_count = EXCLUDED.chunk_count,
                    updated_at = CURRENT_TIMESTAMP
                """,
                docId,
                currentHash,
                chunks.size());

        log.info(
                "[ETL][PGVECTOR] Upserted {} chunks into '{}' (docId={}, hash={})",
                chunks.size(),
                tableName,
                docId,
                currentHash.substring(0, 8));
        return new IngestionResult(false, mode, chunks.size(), currentHash);
    }

    private List<Document> chunkBaseline(String content, String fileName) {
        Document raw =
                new Document(
                        content,
                        Map.of(
                                "doc_id",
                                fileName,
                                "section",
                                "FULL_DOC_SPLIT",
                                "category",
                                PolicyCategory.ALL.name()));
        TokenTextSplitter splitter =
                new TokenTextSplitter(350, 50, 5, 10000, true, List.of('.', '?', '!', '\n'));
        return splitter.apply(List.of(raw));
    }

    /**
     * V1 구조화 섹션 청킹: 1) YAML Frontmatter 제거 2) ## / ### 헤더 단위로 분리 (마크다운 표는 절대 분할하지 않음) 3) "11. AI 챗봇
     * 답변 기준"은 내부 지침이므로 RAG 노이즈 방지를 위해 제외 4) 각 청크 상단에 [카테고리 | 상위섹션 > 하위섹션] Breadcrumb 헤더 주입
     */
    private List<Document> chunkStructuredV1(String content, String fileName) {
        String cleaned = stripFrontmatter(content);
        String[] lines = cleaned.split("\\R");

        List<Document> result = new ArrayList<>();
        String currentH2 = "일반 운영 정책";
        String currentH3 = null;
        StringBuilder body = new StringBuilder();

        for (String line : lines) {
            if (line.startsWith("## ")) {
                flushSection(result, fileName, currentH2, currentH3, body);
                currentH2 = line.substring(3).trim();
                currentH3 = null;
                body.setLength(0);
            } else if (line.startsWith("### ")) {
                flushSection(result, fileName, currentH2, currentH3, body);
                currentH3 = line.substring(4).trim();
                body.setLength(0);
            } else if (!line.startsWith("# ")) {
                body.append(line).append('\n');
            }
        }
        flushSection(result, fileName, currentH2, currentH3, body);
        return result;
    }

    private void flushSection(
            List<Document> out, String fileName, String h2, String h3, StringBuilder body) {
        String text = body.toString().trim();
        if (text.isEmpty()) {
            return;
        }
        // 11. AI 챗봇 답변 기준은 System Prompt 역할이므로 RAG 인덱스에서 제외
        if (h2.contains("AI 챗봇")) {
            return;
        }

        String sectionPath = (h3 == null) ? h2 : (h2 + " > " + h3);
        PolicyCategory category = classifyCategory(h2, h3, text);

        String enrichedText =
                """
                [카테고리: %s | 섹션: %s]
                %s
                """
                        .formatted(category.name(), sectionPath, text)
                        .trim();

        out.add(
                new Document(
                        enrichedText,
                        Map.of(
                                "doc_id", fileName,
                                "section", sectionPath,
                                "category", category.name())));
    }

    private PolicyCategory classifyCategory(String h2, String h3, String body) {
        String title = (h2 + " " + (h3 != null ? h3 : "")).toLowerCase();
        if (title.contains("노쇼") || title.contains("체크인") || title.contains("정지")) {
            return PolicyCategory.PENALTY;
        }
        if (title.contains("장비") || title.contains("빔프로젝터") || title.contains("재고")) {
            return PolicyCategory.EQUIPMENT;
        }
        if (title.contains("요금")
                || title.contains("결제")
                || title.contains("환불")
                || title.contains("취소")
                || title.contains("등급")
                || title.contains("pro")) {
            return PolicyCategory.PAYMENT;
        }
        // FAQ 섹션은 질문 본문 키워드로 정밀 분류
        if (h2.contains("자주 묻는 질문")) {
            String full = (title + " " + body).toLowerCase();
            if (full.contains("노쇼") || full.contains("정지") || full.contains("체크인"))
                return PolicyCategory.PENALTY;
            if (full.contains("장비") || full.contains("빔프로젝터")) return PolicyCategory.EQUIPMENT;
            if (full.contains("환불")
                    || full.contains("무료")
                    || full.contains("결제")
                    || full.contains("취소")) return PolicyCategory.PAYMENT;
        }
        return PolicyCategory.BOOKING;
    }

    private String stripFrontmatter(String content) {
        if (content.startsWith("---")) {
            int end = content.indexOf("---", 3);
            if (end > 0) {
                return content.substring(end + 3).trim();
            }
        }
        return content;
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 calculation failed", e);
        }
    }

    public record IngestionResult(
            boolean skipped, String mode, int chunkCount, String contentHash) {}
}
