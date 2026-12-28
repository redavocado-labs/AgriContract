package com.agricontract.inspection.application.port;

import com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand;

public interface InspectionSnapshots {
    /** Replace pending context for a newly accepted request, under the milestone lock and receipt transaction. */
    void retain(Level15AssignmentRequestedCommand command);
}
