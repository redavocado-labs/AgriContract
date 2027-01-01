package com.agricontract.contract.application.port;

import com.agricontract.contract.application.dto.ContractReadViews.TimelineEntry;
import com.agricontract.contract.domain.model.Contract;

import java.util.List;

/** Everything the service recorded with a time about one contract, in no particular order (#1052). */
public interface ContractTimelineReader {
    List<TimelineEntry> read(Contract contract);
}
