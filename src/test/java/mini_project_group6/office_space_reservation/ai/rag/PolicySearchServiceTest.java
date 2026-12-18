package mini_project_group6.office_space_reservation.ai.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import mini_project_group6.office_space_reservation.ai.etl.PolicyIngestionService;
import mini_project_group6.office_space_reservation.ai.observability.AiTraceContext;
import mini_project_group6.office_space_reservation.ai.port.PolicyCategory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

class PolicySearchServiceTest {

    private VectorStore vectorStore;
    private PolicyIngestionService ingestionService;
    private PolicySearchService searchService;

    @BeforeEach
    void setUp() {
        vectorStore = mock(VectorStore.class);
        ingestionService = mock(PolicyIngestionService.class);
        when(ingestionService.getIndexedChunks()).thenReturn(List.of());
        searchService = new PolicySearchService(vectorStore, ingestionService);
    }

    @Test
    @DisplayName("다중 카테고리 분할 검색은 카테고리별 topK=2 병렬 검색, 중복 제거, 캐시 적중 및 트레이스 기록을 수행한다")
    void searchMultiCategory_runsParallelPerCategoryDedupsAndCaches() {
        Document eqDoc =
                Document.builder()
                        .id("doc-eq-1")
                        .text("공용 장비는 회의실 예약 시에만 대여 가능합니다.")
                        .metadata(Map.of("section", "EQUIPMENT-1"))
                        .build();
        Document sharedDoc =
                Document.builder()
                        .id("doc-shared")
                        .text("노쇼 3회 누적 시 7일간 예약이 정지됩니다.")
                        .metadata(Map.of("section", "PENALTY-1"))
                        .build();
        Document duplicateTextDoc =
                Document.builder()
                        .id("doc-shared-copy")
                        .text("노쇼 3회 누적 시 7일간 예약이 정지됩니다.")
                        .metadata(Map.of("section", "PENALTY-1-DUP"))
                        .build();
        Document payDoc =
                Document.builder()
                        .id("doc-pay-1")
                        .text("예약 시작 24시간 전 취소 시 100% 환불됩니다.")
                        .metadata(Map.of("section", "PAYMENT-1"))
                        .build();

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenAnswer(invocation -> {
                    SearchRequest req = invocation.getArgument(0);
                    String q = req.getQuery();
                    if (q.contains("회의실 장비")) {
                        return List.of(eqDoc, sharedDoc);
                    }
                    if (q.contains("노쇼 체크인")) {
                        return List.of(sharedDoc, duplicateTextDoc);
                    }
                    if (q.contains("요금 결제")) {
                        return List.of(payDoc);
                    }
                    return List.of();
                });

        List<PolicyCategory> cats =
                List.of(PolicyCategory.EQUIPMENT, PolicyCategory.PENALTY, PolicyCategory.PAYMENT);

        try (AiTraceContext trace1 = AiTraceContext.start(1L, "1:multi-1")) {
            String result1 = searchService.searchMultiCategory("빔프로젝터 노쇼 환불 규정 알려줘", cats, trace1);

            assertThat(result1).contains("공용 장비는 회의실 예약 시에만");
            assertThat(result1).contains("노쇼 3회 누적 시");
            assertThat(result1).contains("예약 시작 24시간 전 취소 시");
            // 중복 청크(동일 ID 및 동일 본문)는 1번만 포함되어야 함
            assertThat(result1.split("---")).hasSize(3);

            assertThat(trace1.isRagCalled()).isTrue();
            assertThat(trace1.isRagCacheHit()).isFalse();
            assertThat(trace1.getRetrievedSections())
                    .containsExactly("EQUIPMENT-1", "PENALTY-1", "PAYMENT-1");
        }

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore, times(3)).similaritySearch(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(req -> assertThat(req.getTopK()).isEqualTo(2));

        // 카테고리 순서가 달라도 정렬된 캐시 키로 캐시 적중해야 함
        List<PolicyCategory> reorderedCats =
                List.of(PolicyCategory.PAYMENT, PolicyCategory.EQUIPMENT, PolicyCategory.PENALTY);
        try (AiTraceContext trace2 = AiTraceContext.start(1L, "1:multi-2")) {
            String result2 =
                    searchService.searchMultiCategory("빔프로젝터 노쇼 환불 규정 알려줘", reorderedCats, trace2);

            assertThat(result2).contains("공용 장비는 회의실 예약 시에만");
            assertThat(trace2.isRagCalled()).isTrue();
            assertThat(trace2.isRagCacheHit()).isTrue();
        }
        verify(vectorStore, times(3)).similaritySearch(any(SearchRequest.class));
    }

    @Test
    @DisplayName("유효 카테고리가 2개일 때는 카테고리당 topK=3으로 병렬 검색한다")
    void searchMultiCategory_usesTopK3WhenTwoCategories() {
        Document doc =
                Document.builder()
                        .id("doc-two")
                        .text("운영시간 및 환불 규정")
                        .metadata(Map.of("section", "MIXED-1"))
                        .build();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(doc));

        try (AiTraceContext trace = AiTraceContext.start(1L, "1:two-cats")) {
            searchService.searchMultiCategory(
                    "운영시간과 환불 규정 알려줘",
                    List.of(PolicyCategory.BOOKING, PolicyCategory.PAYMENT),
                    trace);
        }

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore, times(2)).similaritySearch(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(req -> assertThat(req.getTopK()).isEqualTo(3));
    }

    @Test
    @DisplayName("단일 카테고리는 기존 topK=3 검색을, 빈 카테고리는 ALL(topK=5) 검색을 유지한다")
    void searchMultiCategory_delegatesSingleAndEmptyCategoriesToSearchV3() {
        Document doc =
                Document.builder()
                        .id("doc-1")
                        .text("운영시간은 09:00~21:00입니다.")
                        .metadata(Map.of("section", "BOOKING-1"))
                        .build();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(doc));

        try (AiTraceContext trace = AiTraceContext.start(1L, "1:single")) {
            searchService.searchMultiCategory("운영시간 알려줘", List.of(PolicyCategory.BOOKING), trace);
            searchService.searchMultiCategory("전체 규정 알려줘", List.of(), trace);
        }

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore, times(2)).similaritySearch(captor.capture());
        assertThat(captor.getAllValues().get(0).getTopK()).isEqualTo(3);
        assertThat(captor.getAllValues().get(1).getTopK()).isEqualTo(5);
    }
}
