package mini_project_group6.office_space_reservation.ai.port;

import java.util.List;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.MemberStatusDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.PenaltyRecordDto;

public interface MemberStatusPort {

    MemberStatusDto getMemberStatus(Long userId);

    List<PenaltyRecordDto> getPenaltyHistory(Long userId, int limit);
}
