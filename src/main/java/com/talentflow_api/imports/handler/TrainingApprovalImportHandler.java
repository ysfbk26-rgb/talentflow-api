package com.talentflow_api.imports.handler;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.CellValues;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ChangeTracker;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.requests.domain.ApprovalDecision;
import com.talentflow_api.requests.domain.TrainingApproval;
import com.talentflow_api.requests.domain.TrainingRequest;
import com.talentflow_api.requests.repository.TrainingApprovalRepository;
import com.talentflow_api.requests.repository.TrainingRequestRepository;
import com.talentflow_api.requests.service.ApprovalWorkflow;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Training_Approvals.csv: role-level seeded decisions upserted by ApprovalID. The file names the role, not the person,
 * so {@code approver_user_id} stays empty. Sequence and role must follow the fixed order. Never creates notifications.
 */
@Component
public class TrainingApprovalImportHandler implements ImportSourceHandler {

    private final TrainingApprovalRepository repository;
    private final TrainingRequestRepository requests;

    public TrainingApprovalImportHandler(TrainingApprovalRepository repository, TrainingRequestRepository requests) {
        this.repository = repository;
        this.requests = requests;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.APPROVALS;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of("ApprovalID", "RequestID", "Sequence", "Role", "Decision", "DecisionDate");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String code = record.require("ApprovalID");
        if (!context.firstOccurrence(code)) {
            return RowOutcome.duplicate(ImportDiagnosticCode.DUPLICATE_IN_FILE, code + " repeated in file", null);
        }
        String requestCode = record.require("RequestID");
        TrainingRequest request = requests.findByRequestCode(requestCode)
                .orElseThrow(() -> new InvalidRowException(
                        ImportDiagnosticCode.REQUEST_NOT_FOUND,
                        "RequestID " + requestCode + " is unknown; import Training_Requests.csv first"));
        Integer sequence = CellValues.integer(record, "Sequence");
        AppRole role = role(record.require("Role"));
        if (sequence == null || !ApprovalWorkflow.validSeededStep(request.getCostEur(), sequence, role)) {
            throw new InvalidRowException(
                    ImportDiagnosticCode.OUT_OF_RANGE,
                    "Sequence " + sequence + " / role " + role + " does not follow the fixed order "
                            + ApprovalWorkflow.requiredStages(request.getCostEur()));
        }
        ApprovalDecision decision = decision(record.require("Decision"));
        LocalDate date = CellValues.date(record, "DecisionDate");
        if (date == null) {
            throw new InvalidRowException("DecisionDate is required");
        }
        TrainingApproval existing = repository.findByApprovalCode(code).orElse(null);
        if (existing == null) {
            for (TrainingApproval other : repository.findByRequestIdOrderBySequenceNo(request.getId())) {
                if (other.getSequenceNo().equals(sequence)) {
                    throw new InvalidRowException(
                            ImportDiagnosticCode.INVALID_ROW,
                            "Stage " + sequence + " of " + requestCode + " already decided by "
                                    + other.getApprovalCode());
                }
            }
        }
        boolean created = existing == null;
        TrainingApproval a = created ? new TrainingApproval() : existing;
        if (created) {
            a.setApprovalCode(code);
        }
        ChangeTracker c = new ChangeTracker();
        c.set(a::getRequest, a::setRequest, request);
        c.set(a::getSequenceNo, a::setSequenceNo, sequence);
        c.set(a::getRoleCode, a::setRoleCode, role);
        c.set(a::getDecision, a::setDecision, decision);
        c.set(a::getDecisionDate, a::setDecisionDate, date);
        String provenance = record.get("Provenance");
        c.set(
                a::getProvenance,
                a::setProvenance,
                provenance == null || provenance.length() <= 250 ? provenance : provenance.substring(0, 250));
        Map<UUID, List<Integer>> touched = context.state("approvals.requests", HashMap::new);
        touched.computeIfAbsent(request.getId(), k -> new java.util.ArrayList<>())
                .add(record.rowNumber());
        if (!created && !c.changed()) {
            return RowOutcome.unchanged("Approval " + code);
        }
        repository.save(a);
        return RowOutcome.imported((created ? "created " : "updated ") + code + " (" + role + " " + decision + ")");
    }

    /** Flags requests whose stored state disagrees with the state derived from the decision history. */
    @Override
    public void complete(ImportContext context) {
        Map<UUID, List<Integer>> touched = context.state("approvals.requests", HashMap::new);
        repository.flush();
        for (Map.Entry<UUID, List<Integer>> entry : touched.entrySet()) {
            TrainingRequest request = requests.findById(entry.getKey()).orElse(null);
            if (request == null) {
                continue;
            }
            var steps = repository.findByRequestIdOrderBySequenceNo(request.getId()).stream()
                    .map(a -> new ApprovalWorkflow.Step(a.getSequenceNo(), a.getRoleCode(), a.getDecision()))
                    .toList();
            var derived = ApprovalWorkflow.derive(request.getCostEur(), steps);
            if (derived != request.getState()) {
                for (Integer row : entry.getValue()) {
                    context.warn(
                            row,
                            ImportDiagnosticCode.INVALID_ROW,
                            "Request " + request.getRequestCode() + " is " + request.getState()
                                    + " but its decision history derives " + derived,
                            false);
                }
            }
        }
    }

    static AppRole role(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "manager" -> AppRole.MANAGER;
            case "training" -> AppRole.TRAINING;
            case "finance" -> AppRole.FINANCE;
            default -> throw new InvalidRowException("Unknown approval Role " + value);
        };
    }

    static ApprovalDecision decision(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "approved" -> ApprovalDecision.APPROVED;
            case "rejected" -> ApprovalDecision.REJECTED;
            default -> throw new InvalidRowException("Unknown Decision " + value);
        };
    }
}
