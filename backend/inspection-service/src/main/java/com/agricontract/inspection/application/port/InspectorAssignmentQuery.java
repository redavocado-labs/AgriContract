package com.agricontract.inspection.application.port;

import com.agricontract.inspection.application.readmodel.InspectorAssignment;
import java.util.List;

/** Read-only assignment projection, always scoped by the authenticated inspector. */
public interface InspectorAssignmentQuery {
    List<InspectorAssignment> findForInspector(String inspectorId);
}
