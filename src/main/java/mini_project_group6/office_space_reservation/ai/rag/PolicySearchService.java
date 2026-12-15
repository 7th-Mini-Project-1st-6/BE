package mini_project_group6.office_space_reservation.ai.rag;

import mini_project_group6.office_space_reservation.ai.etl.PolicyIngestionService;
import mini_project_group6.office_space_reservation.ai.observability.AiTraceContext;
import mini_project_group6.office_space_reservation.ai.port.PolicyCategory;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 정책 벡터 검색 서비스.
 * - V0 (searchBaseline): 필터·Threshold·키워드 폴백 없는 단순 Top-4 검색
 * - V1 (searchV1): 1차 카테고리 필터 Dense(0.50) -> 2차 필터 해제 Dense(0.45) + 키워드 폴백 -> NO_POLICY_FOUND 가드
 */
@Service
@RequiredArgsConstructor
public class PolicySearchService {

    public static final String NO_POLICY_FOUND =
            "NO_POLICY_FOUND: 등록된 운영 정책에서 해당 내용을 찾을 수 없습니다. 추측하지 말고 관리자에게 문의하도록 안내하세요.";

    private final VectorStore vectorStore;
    private final PolicyIngestionService ingestionService;

    public String searchBaseline(String query, AiTraceContext trace) {
        long start = System.currentTimeMillis();
        List<Document> docs = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(query)
                        .topK(4)
                        .build()
        );
        long elapsed = System.currentTimeMillis() - start;

        List<String> sections = extractSections(docs);
        if (trace != null) {
            trace.recordRagSearch(query, "ALL", false, false, elapsed, sections);
        }
        if (docs == null || docs.isEmpty()) {
            return "";
        }
        return docs.stream().map(Document::getText).collect(Collectors.joining("\n\n---\n\n"));
    }

    public String searchV1(String rawQuery, PolicyCategory category, AiTraceContext trace) {
        long start = System.currentTimeMillis();
        String query = normalizeQuery(rawQuery);
        PolicyCategory cat = (category == null) ? PolicyCategory.ALL : category;

        // 1차 검색: 카테고리 필터 + threshold 0.50
        SearchRequest.Builder reqBuilder = SearchRequest.builder()
                .query(query)
                .topK(4)
                .similarityThreshold(0.50);
        if (cat != PolicyCategory.ALL) {
            reqBuilder.filterExpression("category == '" + cat.name() + "'");
        }

        List<Document> docs = safeSearch(reqBuilder.build());
        boolean fallbackUsed = false;

        // 2차 폴백: 1차 결과 없으면 카테고리 필터 해제(0.45) + 키워드 매칭 병합
        if (docs.isEmpty()) {
            fallbackUsed = true;
            List<Document> broadDocs = safeSearch(SearchRequest.builder()
                    .query(query)
                    .topK(4)
                    .similarityThreshold(0.45)
                    .build());
            List<Document> keywordDocs = keywordFallbackSearch(query, 3);
            docs = mergeUnique(broadDocs, keywordDocs, 4);
        }

        long elapsed = System.currentTimeMillis() - start;
        List<String> sections = extractSections(docs);
        if (trace != null) {
            trace.recordRagSearch(query, cat.name(), false, fallbackUsed, elapsed, sections);
        }

        if (docs.isEmpty()) {
            return NO_POLICY_FOUND;
        }
        return docs.stream()
                .map(Document::getText)
                .collect(Collectors.joining("\n\n---\n\n"));
    }

    private List<Document> safeSearch(SearchRequest request) {
        List<Document> result = vectorStore.similaritySearch(request);
        return result != null ? result : List.of();
    }

    /**
     * 숫자·모델명·정확한 규정 용어 보강용 키워드 폴백 검색 (PGvector 전환 시 pg_trgm/ILIKE 쿼리로 대체)
     */
    private List<Document> keywordFallbackSearch(String query, int limit) {
        String[] tokens = query.toLowerCase().split("\\s+");
        List<String> meaningfulTokens = new ArrayList<>();
        for (String t : tokens) {
            if (t.length() >= 2) {
                meaningfulTokens.add(t);
            }
        }
        if (meaningfulTokens.isEmpty()) {
            return List.of();
        }

        record ScoredDoc(Document doc, int hits) {}
        return ingestionService.getIndexedChunks().stream()
                .map(doc -> {
                    String lower = doc.getText().toLowerCase();
                    int hits = 0;
                    for (String token : meaningfulTokens) {
                        if (lower.contains(token)) hits++;
                    }
                    return new ScoredDoc(doc, hits);
                })
                .filter(sd -> sd.hits() >= Math.min(2, meaningfulTokens.size()))
                .sorted(Comparator.comparingInt(ScoredDoc::hits).reversed())
                .limit(limit)
                .map(ScoredDoc::doc)
                .toList();
    }

    private List<Document> mergeUnique(List<Document> primary, List<Document> secondary, int maxCount) {
        Map<String, Document> merged = new LinkedHashMap<>();
        for (Document d : primary) {
            merged.putIfAbsent(String.valueOf(d.getMetadata().getOrDefault("section", d.getId())), d);
        }
        for (Document d : secondary) {
            if (merged.size() >= maxCount) break;
            merged.putIfAbsent(String.valueOf(d.getMetadata().getOrDefault("section", d.getId())), d);
        }
        return new ArrayList<>(merged.values()).subList(0, Math.min(merged.size(), maxCount));
    }

    private String normalizeQuery(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
    }

    private List<String> extractSections(List<Document> docs) {
        if (docs == null) return List.of();
        return docs.stream()
                .map(d -> String.valueOf(d.getMetadata().getOrDefault("section", "UNKNOWN")))
                .toList();
    }
}
