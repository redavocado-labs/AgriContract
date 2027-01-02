package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.access.ContractAction;
import com.agricontract.contract.application.dto.ContractReadViews.FileKind;
import com.agricontract.contract.application.usecase.ListMyContractTasksUseCase;
import com.agricontract.contract.application.usecase.ListMyDisputesUseCase;
import com.agricontract.contract.application.usecase.ListMyFilesUseCase;
import com.agricontract.contract.application.usecase.ListMyMilestonesUseCase;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.infrastructure.web.dto.MyWorkResponses;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** The caller's own work across contracts (#1051): BUYER and SELLER, always and only their own rows. */
@RestController
@RequestMapping("/api/v1/contracts")
@RequiredArgsConstructor
public class MyWorkController {
    private static final int MAX_TEXT = 100;

    private final ListMyContractTasksUseCase tasks;
    private final ListMyMilestonesUseCase milestones;
    private final ListMyDisputesUseCase disputes;
    private final ListMyFilesUseCase files;

    @GetMapping("/my-tasks")
    @Operation(operationId = "listMyContractTasks", summary = "Party: what I must do now")
    public ResponseEntity<MyWorkResponses.Tasks> listMyContractTasks(Authentication auth) {
        ContractAction.READ_OWN_WORK.requireAllowed(CallerRoles.of(auth));
        return ResponseEntity.ok(MyWorkResponses.Tasks.from(tasks.execute(auth.getName())));
    }

    @GetMapping("/my-milestones")
    @Operation(operationId = "listMyMilestones", summary = "Party: calendar of my deliveries and funding dates")
    public ResponseEntity<List<MyWorkResponses.MilestoneRow>> listMyMilestones(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) SignerRole role, Authentication auth) {
        ContractAction.READ_OWN_WORK.requireAllowed(CallerRoles.of(auth));
        return ResponseEntity.ok(milestones.execute(auth.getName(), from, to, role).stream()
                .map(MyWorkResponses.MilestoneRow::from).toList());
    }

    @GetMapping("/my-disputes")
    @Operation(operationId = "listMyDisputes", summary = "Party: my flags, breach cases and force majeure claims")
    public ResponseEntity<MyWorkResponses.Page<MyWorkResponses.DisputeRow>> listMyDisputes(
            @RequestParam(required = false) Boolean open, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, Authentication auth) {
        ContractAction.READ_OWN_WORK.requireAllowed(CallerRoles.of(auth));
        return ResponseEntity.ok(MyWorkResponses.Page.from(disputes.execute(auth.getName(), open, page, size),
                MyWorkResponses.DisputeRow::from));
    }

    @GetMapping("/my-files")
    @Operation(operationId = "listMyFiles", summary = "Party: the files of my contracts")
    public ResponseEntity<MyWorkResponses.Page<MyWorkResponses.FileRow>> listMyFiles(
            @RequestParam(required = false) String q, @RequestParam(required = false) FileKind kind,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        ContractAction.READ_OWN_WORK.requireAllowed(CallerRoles.of(auth));
        if (q != null && (q.isEmpty() || q.length() > MAX_TEXT)) {
            throw new IllegalArgumentException("q must be 1 to " + MAX_TEXT + " characters");
        }
        return ResponseEntity.ok(MyWorkResponses.Page.from(files.execute(auth.getName(), q, kind, page, size),
                MyWorkResponses.FileRow::from));
    }
}
