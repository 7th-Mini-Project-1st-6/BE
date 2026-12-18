package mini_project_group6.office_space_reservation.domain.room.dto;

import java.util.List;
import lombok.Getter;
import org.springframework.data.domain.Page;

@Getter
public class RoomPageResponse {

    private final List<RoomResponse> content;
    private final int page;
    private final int size;
    private final long totalElements;
    private final int totalPages;
    private final boolean first;
    private final boolean last;

    public RoomPageResponse(Page<RoomResponse> result) {
        this.content = result.getContent();
        this.page = result.getNumber();
        this.size = result.getSize();
        this.totalElements = result.getTotalElements();
        this.totalPages = result.getTotalPages();
        this.first = result.isFirst();
        this.last = result.isLast();
    }
}
