# Testing rounds

| Round | Flow | TC ID | Description | Kind | Result | Evidence | Issue |
| --- | --- | --- | --- | --- | --- | --- | --- |
| run-20261223-1802 | BF04 | BF04-010 | Wait for a locked milestone | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-015 | Confirm the batch lock | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-017 | Assert audit record contract.signed | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-020 | Upload evidence as seller | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-030 | Record seller weight | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-035 | Assert audit record milestone.seller_weighed | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-040 | Upload evidence as buyer | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-050 | Record buyer weight | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-055 | Assert audit record milestone.buyer_received | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-060 | Buyer confirms clean receipt | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-065 | Assert audit record milestone.buyer_confirmed | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-070 | Wait for clean settlement | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-085 | Assert audit record milestone.settled | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-090 | Verify WEIGHED and CONFIRMED mail recipients | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-091 | Record the final ledger before retrying confirmation | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-092 | Retry clean confirmation with its original idempotency key | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-093 | Confirm the exact retry leaves the bank ledger intact | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-110 | Wait for a locked milestone | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-115 | Confirm the batch lock | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-117 | Assert audit record contract.signed | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-120 | Upload evidence as seller | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-130 | Record seller weight | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-135 | Assert audit record milestone.seller_weighed | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-140 | Upload evidence as buyer | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-150 | Record buyer weight | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-155 | Assert audit record milestone.buyer_received | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-160 | Buyer flags a quality issue | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-170 | Seller contests the reported quality defect | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-175 | Assert audit record breach.reported | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-180 | Assigned inspector uploads report evidence | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-190 | Inspector submits a Level 1.5 report | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-195 | Assert audit record inspection.report_confirmed | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-200 | Arbitrator reads the computed quality remedy | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-210 | Arbitrator opens the breach review | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-220 | Arbitrator finalizes the no-fault remedy | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-225 | Assert audit record remedy.finalized | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-230 | Confirm the disputed contract settled without a clean settlement event | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-240 | Verify seller proceeds and buyer refund | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-250 | Advance a separate fixture receipt and wait for system confirmation | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-310 | Wait for final contract settlement | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-320 | Verify the seller was paid and both deposits returned | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-330 | Verify completion events in the party audit trail | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-340 | Verify the final chain is intact | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-350 | Check anchor queue topology and empty DLQ | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-360 | Check anchor routing and retired flag binding | IT-DIRECT | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-390 | Read the final party audit trail through the gateway | IT-GW | Passed | bruno-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-DLQ | RabbitMQ dead-letter queues are empty | IT-DIRECT | Failed | queues-bf04.json |  |
| run-20261223-1802 | BF04 | BF04-260 | Seller silence and fault-based contest expiry | IT-GW | Pending | Time-dependent cases not exercised. |  |
| run-20261223-1802 | BF04 | BF04-270 | OTP concession and agreed dispute settlement | IT-GW | Pending | D92 subflows not exercised. |  |
| run-20261223-1802 | BF04 | BF04-280 | Funding reminder and funding failure mail | IT-GW | Pending | Future funding schedule and failure fixture not exercised. | #239 |
| run-20261223-1802 | BF04 | BF04-290 | Pre-receipt reminder email | IT-GW | Pending | Time-dependent case not exercised. |  |
| run-20261223-1802 | BF04 | BF04-370 | Milestone settlement email with .ots | IT-GW | N/A | Audit-service has not implemented publishing notification.milestone_anchor_requested. |  |
| run-20261223-1802 | BF04 | BF04-380 | Other audit and security notifications | IT-GW | Pending | Notification consumer work is pending. | #278 |

## Totals

| Flow | Passed | Failed | Pending | N/A |
| --- | ---: | ---: | ---: | ---: |
| BF04 | 46 | 1 | 5 | 1 |
| Total | 46 | 1 | 5 | 1 |
