package mini_project_group6.office_space_reservation.domain.room.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomPageResponse;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomResponse;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.service.RoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class RoomPaginationControllerTest {

    @Mock private RoomService roomService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new RoomController(roomService)).build();
    }

    @Test
    void getRoomsUsesDefaultPagination() throws Exception {

        when(roomService.getRooms(null, null, 0, 9)).thenReturn(createPageResponse(0, 9, 1));

        mockMvc.perform(get("/api/rooms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(9))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true));

        verify(roomService).getRooms(null, null, 0, 9);
    }

    @Test
    void getRoomsUsesRequestedPageAndSize() throws Exception {

        when(roomService.getRooms(null, null, 1, 5)).thenReturn(createPageResponse(1, 5, 6));

        mockMvc.perform(get("/api/rooms").param("page", "1").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.totalPages").value(2));

        verify(roomService).getRooms(null, null, 1, 5);
    }

    @Test
    void invalidPageReturnsBadRequest() throws Exception {

        when(roomService.getRooms(null, null, -1, 9))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST));

        mockMvc.perform(get("/api/rooms").param("page", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void invalidSizeReturnsBadRequest() throws Exception {

        when(roomService.getRooms(null, null, 0, 101))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST));

        mockMvc.perform(get("/api/rooms").param("size", "101")).andExpect(status().isBadRequest());
    }

    @Test
    void invalidParameterTypeReturnsBadRequest() throws Exception {

        mockMvc.perform(get("/api/rooms").param("page", "abc")).andExpect(status().isBadRequest());
    }

    @Test
    void getAvailableRoomsSupportsPagination() throws Exception {

        LocalDateTime startAt = LocalDateTime.of(2026, 12, 18, 10, 0);

        LocalDateTime endAt = startAt.plusHours(2);

        when(roomService.getAvailableRooms(startAt, endAt, 4, null, 0, 5))
                .thenReturn(createPageResponse(0, 5, 1));

        mockMvc.perform(
                        get("/api/rooms/available")
                                .param("startAt", startAt.toString())
                                .param("endAt", endAt.toString())
                                .param("headCount", "4")
                                .param("page", "0")
                                .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(5));

        verify(roomService).getAvailableRooms(startAt, endAt, 4, null, 0, 5);
    }

    @Test
    void getRoomsSupportsSearchFilters() throws Exception {

        when(roomService.getRooms(6, "회의실", 0, 9)).thenReturn(createPageResponse(0, 9, 1));

        mockMvc.perform(get("/api/rooms").param("headCount", "6").param("q", "회의실"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].capacity").value(6));

        verify(roomService).getRooms(6, "회의실", 0, 9);
    }

    @Test
    void getAvailableRoomsSupportsNameFilter() throws Exception {

        LocalDateTime startAt = LocalDateTime.of(2026, 12, 20, 10, 0);
        LocalDateTime endAt = startAt.plusHours(2);

        when(roomService.getAvailableRooms(startAt, endAt, 6, "회의실", 0, 9))
                .thenReturn(createPageResponse(0, 9, 1));

        mockMvc.perform(
                        get("/api/rooms/available")
                                .param("startAt", startAt.toString())
                                .param("endAt", endAt.toString())
                                .param("headCount", "6")
                                .param("q", "회의실"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        verify(roomService).getAvailableRooms(startAt, endAt, 6, "회의실", 0, 9);
    }

    private RoomPageResponse createPageResponse(int page, int size, long total) {

        RoomResponse room =
                new RoomResponse(
                        1L,
                        "6인 회의실",
                        1,
                        RoomType.MEETING_ROOM,
                        6,
                        2500L,
                        List.of(),
                        "테스트 회의실",
                        true,
                        LocalDateTime.now(),
                        LocalDateTime.now());

        return new RoomPageResponse(
                new PageImpl<>(List.of(room), PageRequest.of(page, size), total));
    }
}
