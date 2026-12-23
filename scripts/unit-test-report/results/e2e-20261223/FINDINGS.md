# Findings

## BF01-040 Operator marks buyer KYC VERIFIED

- Request `POST http://localhost:8080/api/v1/admin/users/05e6b51f-da42-4824-93be-5c1db32142f9/verify`
- Expected behavior in [040-verify-buyer.bru](file://<home>/projects/AgriContract-st/tests/api/e2e/bf01-onboarding-kyc/040-verify-buyer.bru) and OpenAPI KYC decision and data-governance design §5.4.
- Actual HTTP response `409` with `{"code": "KYC_DOCUMENTS_MISSING", "message": "At least one READY BUSINESS_LICENSE is required before the profile can be verified", "status": 409}`
- Assertion or runner error `expected 409 to equal 200`
- Severity business flow
- Suspected source See service logs for the endpoint owner
- Evidence [bruno-bf01.json](bruno-bf01.json) and the corresponding service logs in `logs/`

## BF03-DLQ

Expected all DLQs present and empty. Nonempty queues: conversation-svc.contract.created.dlq. See [queues-bf03.json](queues-bf03.json).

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
