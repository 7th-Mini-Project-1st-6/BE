package mini_project_group6.office_space_reservation.ai.port;

import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.MemberStatusDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.PenaltyRecordDto;

import java.util.List;

public interface MemberStatusPort {

    MemberStatusDto getMemberStatus(Long userId);

    List<PenaltyRecordDto> getPenaltyHistory(Long userId, int limit);
}
