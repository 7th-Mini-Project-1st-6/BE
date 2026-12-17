package mini_project_group6.office_space_reservation.domain.equipment.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentAvailabilityResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentResponse;
import mini_project_group6.office_space_reservation.domain.equipment.service.EquipmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(EquipmentController.class)
@AutoConfigureMockMvc(addFilters = false) // 요청 처리만 검증하므로 Security 필터는 끈다.
class EquipmentControllerTest {

    private static final EquipmentResponse RESPONSE =
            new EquipmentResponse(
                    1L,
                    "빔프로젝터",
                    1000L,
                    3,
                    LocalDateTime.of(2026, 12, 16, 10, 0),
                    LocalDateTime.of(2026, 12, 16, 10, 0));

    @Autowired private MockMvc mockMvc;
    @MockitoBean private EquipmentService equipmentService;

    @Test
    @DisplayName("장비를 등록하면 201과 장비 정보를 응답한다")
    void create() throws Exception {
        // given
        given(equipmentService.createEquipment(any())).willReturn(RESPONSE);
        String body = "{\"name\": \"빔프로젝터\", \"pricePer30min\": 1000, \"totalQuantity\": 3}";

        // when
        ResultActions result = mockMvc.perform(json(post("/api/equipment"), body));

        // then
        result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("빔프로젝터"))
                .andExpect(jsonPath("$.pricePer30min").value(1000))
                .andExpect(jsonPath("$.totalQuantity").value(3));
    }

    @ParameterizedTest
    @DisplayName("등록 값이 올바르지 않으면 400으로 응답한다")
    @ValueSource(
            strings = {
                "{\"pricePer30min\": 1000, \"totalQuantity\": 3}",
                "{\"name\": \" \", \"pricePer30min\": 1000, \"totalQuantity\": 3}",
                "{\"name\": \"캠\", \"totalQuantity\": 3}",
                "{\"name\": \"캠\", \"pricePer30min\": -1, \"totalQuantity\": 3}",
                "{\"name\": \"캠\", \"pricePer30min\": 1.001, \"totalQuantity\": 3}",
                "{\"name\": \"캠\", \"pricePer30min\": 1000}",
                "{\"name\": \"캠\", \"pricePer30min\": 1000, \"totalQuantity\": -1}"
            })
    void createInvalid(String invalidBody) throws Exception {
        // given: 올바르지 않은 요청 본문 (invalidBody)

        // when
        ResultActions result = mockMvc.perform(json(post("/api/equipment"), invalidBody));

        // then
        result.andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("장비명이 100자를 넘으면 400으로 응답한다")
    void createTooLongName() throws Exception {
        // given
        String body =
                "{\"name\": \"%s\", \"pricePer30min\": 1000, \"totalQuantity\": 3}"
                        .formatted("a".repeat(101));

        // when
        ResultActions result = mockMvc.perform(json(post("/api/equipment"), body));

        // then
        result.andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("장비 목록을 조회하면 200과 목록을 응답한다")
    void getList() throws Exception {
        // given
        given(equipmentService.getEquipmentList()).willReturn(List.of(RESPONSE));

        // when
        ResultActions result = mockMvc.perform(get("/api/equipment"));

        // then
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("빔프로젝터"));
    }

    @Test
    @DisplayName("일부 값만 보내도 장비를 수정하고 200으로 응답한다")
    void update() throws Exception {
        // given
        given(equipmentService.updateEquipment(eq(1L), any())).willReturn(RESPONSE);
        String body = "{\"totalQuantity\": 3}";

        // when
        ResultActions result = mockMvc.perform(json(patch("/api/equipment/1"), body));

        // then
        result.andExpect(status().isOk()).andExpect(jsonPath("$.id").value(1));
    }

    @ParameterizedTest
    @DisplayName("수정 값이 올바르지 않으면 400으로 응답한다")
    @ValueSource(
            strings = {
                "{\"name\": \" \"}",
                "{\"pricePer30min\": -1}",
                "{\"pricePer30min\": 1.001}",
                "{\"totalQuantity\": -1}"
            })
    void updateInvalid(String invalidBody) throws Exception {
        // given: 올바르지 않은 요청 본문 (invalidBody)

        // when
        ResultActions result = mockMvc.perform(json(patch("/api/equipment/1"), invalidBody));

        // then
        result.andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("장비를 삭제하면 204로 응답한다")
    void deleteEquipment() throws Exception {
        // given
        Long equipmentId = 1L;

        // when
        ResultActions result = mockMvc.perform(delete("/api/equipment/{id}", equipmentId));

        // then
        result.andExpect(status().isNoContent());
        then(equipmentService).should().deleteEquipment(equipmentId);
    }

    @Test
    @DisplayName("빈 장비 검색은 시간과 수량을 서비스로 넘기고 남은 수량을 함께 응답한다")
    void available() throws Exception {
        // given
        LocalDateTime startAt = LocalDateTime.of(2026, 12, 19, 10, 0);
        LocalDateTime endAt = LocalDateTime.of(2026, 12, 19, 11, 0);
        given(equipmentService.getAvailableEquipment(startAt, endAt, 2))
                .willReturn(List.of(new EquipmentAvailabilityResponse(1L, "빔프로젝터", 1000L, 3, 2)));

        // when
        ResultActions result =
                mockMvc.perform(
                        get("/api/equipment/available")
                                .param("startAt", "2026-12-19T10:00:00")
                                .param("endAt", "2026-12-19T11:00:00")
                                .param("quantity", "2"));

        // then
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("빔프로젝터"))
                .andExpect(jsonPath("$[0].pricePer30min").value(1000))
                .andExpect(jsonPath("$[0].totalQuantity").value(3))
                .andExpect(jsonPath("$[0].availableQuantity").value(2));
    }

    @ParameterizedTest
    @DisplayName("빈 장비 검색에 시간이나 수량이 없으면 400으로 응답한다")
    @ValueSource(
            strings = {
                "endAt=2026-12-19T11:00:00&quantity=1",
                "startAt=2026-12-19T10:00:00&quantity=1",
                "startAt=2026-12-19T10:00:00&endAt=2026-12-19T11:00:00"
            })
    void availableMissingParam(String query) throws Exception {
        // given
        String url = "/api/equipment/available?" + query;

        // when
        ResultActions result = mockMvc.perform(get(url));

        // then
        result.andExpect(status().isBadRequest());
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
