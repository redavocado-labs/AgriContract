# Findings

## BF01-040 Operator marks buyer KYC VERIFIED

- Request `POST http://localhost:8080/api/v1/admin/users/57308ca2-5dda-40e8-abb4-267d7fc34104/verify`
- Expected behavior in [040-verify-buyer.bru](file://<home>/projects/AgriContract-st/tests/api/e2e/bf01-onboarding-kyc/040-verify-buyer.bru) and OpenAPI KYC decision and data-governance design §5.4.
- Actual HTTP response `409` with `{"code": "KYC_DOCUMENTS_MISSING", "message": "At least one READY BUSINESS_LICENSE is required before the profile can be verified", "status": 409}`
- Assertion or runner error `expected 409 to equal 200`
- Severity business flow
- Suspected source See service logs for the endpoint owner
- Evidence [bruno-bf01.json](bruno-bf01.json) and the corresponding service logs in `logs/`

## BF03-DLQ

Expected all DLQs present and empty. Nonempty queues: conversation-svc.contract.created.dlq. See [queues-bf03.json](queues-bf03.json).

## BF04-180 Assigned inspector uploads report evidence

- Request `POST {{base_url}}/api/v1/inspections/{{contract_id}}/milestones/{{milestone_id}}/report-files`
- Expected behavior in [080-inspection-file.bru](file://<home>/projects/AgriContract-st/tests/api/e2e/bf04-milestone-delivery-settlement/dispute/080-inspection-file.bru) and Inspection design §4 and ReportFileUploadController. Polls the assignment through the upload permission on the real service.
- Actual HTTP response `error` with `null`
- Assertion or runner error `Timed out waiting for Level 1.5 assignment after 30 attempts`
- Severity business flow
- Suspected source See service logs for the endpoint owner
- Evidence [bruno-bf04.json](bruno-bf04.json) and the corresponding service logs in `logs/`

## BF04-DLQ

Expected all DLQs present and empty. Nonempty queues: conversation-svc.contract.created.dlq. See [queues-bf04.json](queues-bf04.json).

## BF05-DLQ

Expected all DLQs present and empty. Nonempty queues: conversation-svc.contract.created.dlq. See [queues-bf05.json](queues-bf05.json).

## BF06-DLQ

Expected all DLQs present and empty. Nonempty queues: conversation-svc.contract.created.dlq. See [queues-bf06.json](queues-bf06.json).

## BF07-DLQ

Expected all DLQs present and empty. Nonempty queues: conversation-svc.contract.created.dlq. See [queues-bf07.json](queues-bf07.json).

## Security-DLQ

Expected all DLQs present and empty. Nonempty queues: conversation-svc.contract.created.dlq. See [queues-security.json](queues-security.json).
