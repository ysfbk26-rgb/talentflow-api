package com.talentflow_api.common.audit;

public interface AuditTrail {

    void record(AuditRecord record);
}
