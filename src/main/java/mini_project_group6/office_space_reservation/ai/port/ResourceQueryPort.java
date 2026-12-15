package mini_project_group6.office_space_reservation.ai.port;

import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.AvailableResourceDto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface ResourceQueryPort {

    List<AvailableResourceDto> findAvailableResources(
            LocalDate date,
            LocalTime startTime,
            LocalTime endTime,
            ResourceType typeFilter
    );
}
