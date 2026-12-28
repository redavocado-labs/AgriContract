package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.usecase.ManageLevel2Organisations;
import com.agricontract.inspection.application.usecase.ReadLevel2Commissions;
import com.agricontract.inspection.infrastructure.web.Level2HttpDtos.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
public class Level2Controller {
    private static final String ORGANISATIONS = "/api/v1/inspections/level2-organisations";
    private final ManageLevel2Organisations organisations;
    private final ReadLevel2Commissions commissions;
    public Level2Controller(ManageLevel2Organisations organisations, ReadLevel2Commissions commissions) {
        this.organisations = organisations; this.commissions = commissions;
    }
    @GetMapping(ORGANISATIONS)
    public List<Organisation> listLevel2Organisations() {
        return organisations.list().stream().map(Organisation::from).toList();
    }
    @PostMapping(ORGANISATIONS) @ResponseStatus(HttpStatus.CREATED)
    public Organisation createLevel2Organisation(@RequestHeader("Idempotency-Key") String key,
            @RequestBody OrganisationCreate body) {
        return Organisation.from(organisations.create(key,body.command()));
    }
    @PatchMapping(ORGANISATIONS + "/{organisationId}")
    public Organisation updateLevel2Organisation(@PathVariable String organisationId,
            @RequestHeader("Idempotency-Key") String key, @RequestBody OrganisationUpdate body) {
        return Organisation.from(organisations.update(organisationId,key,body.command()));
    }
    @GetMapping("/internal/v1/inspections/level2-organisations/active")
    public ActiveOrganisation getActiveLevel2Organisation(@RequestParam String name) {
        return ActiveOrganisation.from(organisations.active(name));
    }
    @GetMapping("/api/v1/inspections/{contractId}/milestones/{milestoneId}/level2")
    public InspectionStatus getLevel2InspectionStatus(@PathVariable String contractId, @PathVariable String milestoneId) {
        return InspectionStatus.from(commissions.status(contractId,milestoneId));
    }
    @GetMapping("/api/v1/admin/inspections/level2/commissions")
    public List<Commission> listLevel2Commissions(@RequestParam(required=false) String status,
                                                @RequestParam(required=false) String q) {
        return commissions.list(status, q).stream().map(Commission::from).toList();
    }
}
