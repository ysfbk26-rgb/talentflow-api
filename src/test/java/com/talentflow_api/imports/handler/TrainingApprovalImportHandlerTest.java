package com.talentflow_api.imports.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.imports.domain.ImportBatch;
import com.talentflow_api.imports.domain.ImportDisposition;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.requests.domain.ApprovalDecision;
import com.talentflow_api.requests.domain.RequestState;
import com.talentflow_api.requests.domain.TrainingApproval;
import com.talentflow_api.requests.domain.TrainingRequest;
import com.talentflow_api.requests.repository.TrainingApprovalRepository;
import com.talentflow_api.requests.repository.TrainingRequestRepository;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TrainingApprovalImportHandlerTest {

    private final TrainingApprovalRepository approvals = mock(TrainingApprovalRepository.class);
    private final TrainingRequestRepository requests = mock(TrainingRequestRepository.class);
    private final TrainingApprovalImportHandler handler = new TrainingApprovalImportHandler(approvals, requests);

    private ImportContext context;
    private TrainingRequest request;

    @BeforeEach
    void importRun() {
        ImportBatch batch = new ImportBatch();
        batch.setFileName("approvals.csv");
        context = new ImportContext(batch);
        request = new TrainingRequest();
        request.setId(UUID.randomUUID());
        request.setRequestCode("REQ-1");
        request.setCostEur(BigDecimal.ZERO);
        request.setState(RequestState.PENDING);
        when(requests.findByRequestCode("REQ-1")).thenReturn(Optional.of(request));
        when(approvals.findByApprovalCode(any())).thenReturn(Optional.empty());
        when(approvals.findByRequestIdOrderBySequenceNo(request.getId())).thenReturn(List.of());
        when(requests.findById(request.getId())).thenReturn(Optional.of(request));
    }

    @Test
    void exposesApprovalsMetadata() {
        assertThat(handler.sourceType()).isEqualTo(ImportSourceType.APPROVALS);
        assertThat(handler.requiredHeaders()).contains("ApprovalID", "RequestID", "Sequence", "Role", "Decision");
    }

    @Test
    void duplicateApprovalIdIsSkipped() {
        RowOutcome first = handler.importRow(new SourceRecord(2, approvalRow()), context);
        RowOutcome second = handler.importRow(new SourceRecord(3, approvalRow()), context);

        assertThat(first.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        assertThat(second.disposition()).isEqualTo(ImportDisposition.DUPLICATE);
        assertThat(second.code()).isEqualTo(ImportDiagnosticCode.DUPLICATE_IN_FILE);
    }

    @Test
    void unknownRequestIdIsRejected() {
        when(requests.findByRequestCode("REQ-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, approvalRow()), context))
                .isInstanceOf(InvalidRowException.class)
                .hasFieldOrPropertyWithValue("code", ImportDiagnosticCode.REQUEST_NOT_FOUND)
                .hasMessageContaining("REQ-1");
    }

    @Test
    void invalidSequenceAndRoleAreRejected() {
        Map<String, String> values = approvalRow();
        values.put("Sequence", "3");
        values.put("Role", "Manager");

        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, values), context))
                .isInstanceOf(InvalidRowException.class)
                .hasFieldOrPropertyWithValue("code", ImportDiagnosticCode.OUT_OF_RANGE);
    }

    @Test
    void missingDecisionDateIsRejected() {
        Map<String, String> values = approvalRow();
        values.remove("DecisionDate");

        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, values), context))
                .isInstanceOf(InvalidRowException.class)
                .hasMessageContaining("DecisionDate is required");
    }

    @Test
    void importsValidManagerApproval() {
        RowOutcome outcome = handler.importRow(new SourceRecord(2, approvalRow()), context);

        assertThat(outcome.disposition()).isEqualTo(ImportDisposition.IMPORTED);
        assertThat(outcome.message()).contains("APP-1");
        verify(approvals).save(any());
    }

    @Test
    void completeWarnsWhenDerivedStateDisagrees() {
        TrainingApproval stored = new TrainingApproval();
        stored.setApprovalCode("APP-1");
        stored.setRequest(request);
        stored.setSequenceNo(1);
        stored.setRoleCode(AppRole.MANAGER);
        stored.setDecision(ApprovalDecision.APPROVED);
        when(approvals.findByRequestIdOrderBySequenceNo(request.getId())).thenReturn(List.of(stored));
        request.setState(RequestState.APPROVED);

        assertThatThrownBy(() -> handler.importRow(new SourceRecord(2, approvalRow()), context))
                .isInstanceOf(InvalidRowException.class);
    }

    @Test
    void roleParserRejectsUnknownRole() {
        assertThatThrownBy(() -> TrainingApprovalImportHandler.role("Legal"))
                .isInstanceOf(InvalidRowException.class)
                .hasMessageContaining("Unknown approval Role");
    }

    @Test
    void decisionParserRejectsUnknownDecision() {
        assertThatThrownBy(() -> TrainingApprovalImportHandler.decision("Deferred"))
                .isInstanceOf(InvalidRowException.class)
                .hasMessageContaining("Unknown Decision");
    }

    private static Map<String, String> approvalRow() {
        Map<String, String> values = new HashMap<>();
        values.put("ApprovalID", "APP-1");
        values.put("RequestID", "REQ-1");
        values.put("Sequence", "1");
        values.put("Role", "Manager");
        values.put("Decision", "Approved");
        values.put("DecisionDate", "2026-01-15");
        return values;
    }
}
