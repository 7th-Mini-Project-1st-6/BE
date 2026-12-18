package mini_project_group6.office_space_reservation.ai.rag;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

    private static final int TWO_CATEGORY_TOP_K = 3;
    private static final int MULTI_CATEGORY_TOP_K = 2;
    private static final int MAX_MULTI_CATEGORY_CHUNKS = 8;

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

    /**
     * 초복합 질문용 다중 카테고리 병렬 분할 검색 (Java 21 Virtual Thread). - 2개 이상 카테고리가 감지되면 카테고리별 힌트 키워드를 덧붙여
     * topK=2로 병렬 검색하고, 중복 제거 후 최대 8개 청크를 병합합니다. - 단일 카테고리 이하는 기존 searchV3 경로를 그대로 유지합니다.
     */
    public String searchMultiCategory(
            String rawQuery, List<PolicyCategory> categories, AiTraceContext trace) {
        List<PolicyCategory> effectiveCategories =
                (categories == null)
                        ? List.of()
                        : categories.stream()
                                .filter(c -> c != null && c != PolicyCategory.ALL)
                                .distinct()
                                .toList();

        if (effectiveCategories.isEmpty()) {
            return searchV3(rawQuery, PolicyCategory.ALL, trace);
        }
        if (effectiveCategories.size() == 1) {
            return searchV3(rawQuery, effectiveCategories.get(0), trace);
        }

        long start = System.currentTimeMillis();
        String query = normalizeQuery(rawQuery);
        String sortedCatKey =
                effectiveCategories.stream()
                        .map(Enum::name)
                        .sorted()
                        .collect(Collectors.joining("+"));
        String cacheKey = "MULTI:" + sortedCatKey + "::" + query;

        CachedSearchResult hit = positiveCache.getIfPresent(cacheKey);
        if (hit != null) {
            long elapsed = System.currentTimeMillis() - start;
            if (trace != null) {
                trace.recordRagSearch(
                        query, sortedCatKey, true, hit.fallbackUsed(), elapsed, hit.sections());
            }
            return hit.formattedContent();
        }
        if (Boolean.TRUE.equals(negativeCache.getIfPresent(cacheKey))) {
            long elapsed = System.currentTimeMillis() - start;
            if (trace != null) {
                trace.recordRagSearch(query, sortedCatKey, true, true, elapsed, List.of());
            }
            return NO_POLICY_FOUND;
        }

        record CategorySliceResult(List<Document> docs, boolean fallbackUsed) {}

        List<Document> mergedDocs = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        Set<Integer> seenTextHashes = new HashSet<>();
        boolean anyFallbackUsed = false;

        int perCategoryTopK =
                (effectiveCategories.size() == 2) ? TWO_CATEGORY_TOP_K : MULTI_CATEGORY_TOP_K;

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<CategorySliceResult>> futures = new ArrayList<>();
            for (PolicyCategory cat : effectiveCategories) {
                futures.add(
                        executor.submit(() -> {
                            String hintedQuery = query + categoryHintSuffix(cat);
                            SearchRequest req =
                                    SearchRequest.builder()
                                            .query(hintedQuery)
                                            .topK(perCategoryTopK)
                                            .similarityThreshold(0.45)
                                            .filterExpression("category == '" + cat.name() + "'")
                                            .build();
                            List<Document> docs = safeSearch(req);
                            boolean fallback = false;
                            if (docs.isEmpty()) {
                                fallback = true;
                                docs = keywordFallbackSearch(hintedQuery, perCategoryTopK);
                            }
                            return new CategorySliceResult(docs, fallback);
                        }));
            }

            for (Future<CategorySliceResult> future : futures) {
                try {
                    CategorySliceResult slice = future.get();
                    if (slice.fallbackUsed()) {
                        anyFallbackUsed = true;
                    }
                    for (Document doc : slice.docs()) {
                        if (mergedDocs.size() >= MAX_MULTI_CATEGORY_CHUNKS) {
                            break;
                        }
                        if (isUniqueDocument(doc, seenIds, seenTextHashes)) {
                            mergedDocs.add(doc);
                        }
                    }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    log.warn("[RAG_MULTI] Interrupted while awaiting category search", ie);
                } catch (ExecutionException ee) {
                    log.warn(
                            "[RAG_MULTI] Category search task failed: {}",
                            ee.getCause() != null ? ee.getCause().getMessage() : ee.getMessage());
                }
            }
        }

        long elapsed = System.currentTimeMillis() - start;
        List<String> sections = extractSections(mergedDocs);
        if (trace != null) {
            trace.recordRagSearch(query, sortedCatKey, false, anyFallbackUsed, elapsed, sections);
        }

        if (mergedDocs.isEmpty()) {
            negativeCache.put(cacheKey, Boolean.TRUE);
            return NO_POLICY_FOUND;
        }

        String formatted =
                mergedDocs.stream()
                        .map(Document::getText)
                        .collect(Collectors.joining("\n\n---\n\n"));
        positiveCache.put(cacheKey, new CachedSearchResult(formatted, sections, anyFallbackUsed));
        return formatted;
    }

    private boolean isUniqueDocument(
            Document doc, Set<String> seenIds, Set<Integer> seenTextHashes) {
        if (doc == null) {
            return false;
        }
        String id = doc.getId();
        if (id != null && !id.isBlank() && !seenIds.add(id)) {
            return false;
        }
        String text = doc.getText();
        int textHash = Objects.hashCode(text != null ? text.trim() : "");
        return seenTextHashes.add(textHash);
    }

    private String categoryHintSuffix(PolicyCategory category) {
        return switch (category) {
            case BOOKING -> " 예약 시간 운영";
            case PAYMENT -> " 요금 결제 환불 위약금 등급";
            case EQUIPMENT -> " 회의실 장비 좌석 시설";
            case PENALTY -> " 노쇼 체크인 정지 패널티";
            case ALL -> "";
        };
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
