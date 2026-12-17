package mini_project_group6.office_space_reservation.ai.rag;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mini_project_group6.office_space_reservation.ai.etl.PolicyIngestionService;
import mini_project_group6.office_space_reservation.ai.observability.AiTraceContext;
import mini_project_group6.office_space_reservation.ai.port.PolicyCategory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

/**
 * 정책 벡터 검색 서비스. - V0 (searchBaseline): 필터·Threshold·키워드 폴백·캐시 없는 단순 Top-4 검색 - V1 (searchV1): 1차
 * 카테고리 필터 Dense(0.50) -> 2차 필터 해제 Dense(0.45) + 키워드 폴백 -> NO_POLICY_FOUND - V2 (searchV2): V1 +
 * Caffeine 동기 캐시(TTL 15분) + 단기 Negative Cache(TTL 2분) + topK=3 토큰 다이어트
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PolicySearchService {

    public static final String NO_POLICY_FOUND =
            "검색된 관련 운영 규정이 없습니다. 추측하지 말고 '등록된 운영 정책에서 확인할 수 없습니다.'라고 안내하세요.";

    private final VectorStore vectorStore;
    private final PolicyIngestionService ingestionService;

    private final Cache<String, CachedSearchResult> positiveCache =
            Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(15)).maximumSize(500).build();

    private final Cache<String, Boolean> negativeCache =
            Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(2)).maximumSize(200).build();

    public void evictAllCache() {
        positiveCache.invalidateAll();
        negativeCache.invalidateAll();
        log.info("[RAG_CACHE] Evicted all policy search caches");
    }

    public String searchBaseline(String query, AiTraceContext trace) {
        long start = System.currentTimeMillis();
        List<Document> docs =
                vectorStore.similaritySearch(SearchRequest.builder().query(query).topK(4).build());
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
        return executeStructuredSearch(rawQuery, category, 4, false, false, trace);
    }

    public String searchV2(String rawQuery, PolicyCategory category, AiTraceContext trace) {
        return executeStructuredSearch(rawQuery, category, 3, true, false, trace);
    }

    /** V3 고속 검색: V2 캐시 + 다중 카테고리(ALL) topK=5 / 단일 카테고리 topK=3 + 0ms 로컬 키워드 폴백. */
    public String searchV3(String rawQuery, PolicyCategory category, AiTraceContext trace) {
        int topK = (category == null || category == PolicyCategory.ALL) ? 5 : 3;
        return executeStructuredSearch(rawQuery, category, topK, true, true, trace);
    }

    private String executeStructuredSearch(
            String rawQuery,
            PolicyCategory category,
            int topK,
            boolean useCache,
            boolean singleEmbedOnly,
            AiTraceContext trace) {
        long start = System.currentTimeMillis();
        String query = normalizeQuery(rawQuery);
        PolicyCategory cat = (category == null) ? PolicyCategory.ALL : category;
        String cacheKey = cat.name() + "::" + query;

        if (useCache) {
            CachedSearchResult hit = positiveCache.getIfPresent(cacheKey);
            if (hit != null) {
                long elapsed = System.currentTimeMillis() - start;
                if (trace != null) {
                    trace.recordRagSearch(
                            query, cat.name(), true, hit.fallbackUsed(), elapsed, hit.sections());
                }
                return hit.formattedContent();
            }
            if (Boolean.TRUE.equals(negativeCache.getIfPresent(cacheKey))) {
                long elapsed = System.currentTimeMillis() - start;
                if (trace != null) {
                    trace.recordRagSearch(query, cat.name(), true, true, elapsed, List.of());
                }
                return NO_POLICY_FOUND;
            }
        }

        // 1차 검색: singleEmbedOnly(V3)는 threshold 0.45로 1회 임베딩에서 최대한 회수
        double primaryThreshold = singleEmbedOnly ? 0.45 : 0.50;
        SearchRequest.Builder reqBuilder =
                SearchRequest.builder()
                        .query(query)
                        .topK(topK)
                        .similarityThreshold(primaryThreshold);
        if (cat != PolicyCategory.ALL) {
            reqBuilder.filterExpression("category == '" + cat.name() + "'");
        }

        List<Document> docs = safeSearch(reqBuilder.build());
        boolean fallbackUsed = false;

        // 2차 폴백: V3는 중복 임베딩 없이 0ms 키워드 폴백만 수행
        if (docs.isEmpty()) {
            fallbackUsed = true;
            List<Document> broadDocs =
                    singleEmbedOnly
                            ? List.of()
                            : safeSearch(
                                    SearchRequest.builder()
                                            .query(query)
                                            .topK(topK)
                                            .similarityThreshold(0.45)
                                            .build());
            List<Document> keywordDocs = keywordFallbackSearch(query, topK);
            docs = mergeUnique(broadDocs, keywordDocs, topK);
        }

        long elapsed = System.currentTimeMillis() - start;
        List<String> sections = extractSections(docs);
        if (trace != null) {
            trace.recordRagSearch(query, cat.name(), false, fallbackUsed, elapsed, sections);
        }

        if (docs.isEmpty()) {
            if (useCache) {
                negativeCache.put(cacheKey, Boolean.TRUE);
            }
            return NO_POLICY_FOUND;
        }

        String formatted =
                docs.stream().map(Document::getText).collect(Collectors.joining("\n\n---\n\n"));

        if (useCache) {
            positiveCache.put(cacheKey, new CachedSearchResult(formatted, sections, fallbackUsed));
        }
        return formatted;
    }

    private List<Document> safeSearch(SearchRequest request) {
        List<Document> result = vectorStore.similaritySearch(request);
        return result != null ? result : List.of();
    }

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

    private List<Document> mergeUnique(
            List<Document> primary, List<Document> secondary, int maxCount) {
        Map<String, Document> merged = new LinkedHashMap<>();
        for (Document d : primary) {
            merged.putIfAbsent(
                    String.valueOf(d.getMetadata().getOrDefault("section", d.getId())), d);
        }
        for (Document d : secondary) {
            if (merged.size() >= maxCount) break;
            merged.putIfAbsent(
                    String.valueOf(d.getMetadata().getOrDefault("section", d.getId())), d);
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

    private record CachedSearchResult(
            String formattedContent, List<String> sections, boolean fallbackUsed) {}
}
