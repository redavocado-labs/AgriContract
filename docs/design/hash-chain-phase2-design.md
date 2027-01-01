---
name: hash-chain-phase2-design
description: "Audit Trail Hash Chain — chi tiết hoá services.md mục 5, 7, 8. Nguồn: design session 02/07/2026."
status: DESIGNED — chưa code.
metadata:
    type: design
    phase: 2
    extends: "services.md § Security gaps (mục 4-9)"
    related: "milestone-escrow-phase2-design.md §7; notification-service-phase2-design.md §4/§8; api-gateway-phase2-design.md §3.4"
---

## 1. Bối cảnh & Scope

`services.md` mục 5 chốt nguyên tắc chung (append-only, `previousHash`/`recordHash`), mục 7-8 chốt 2 lớp bảo vệ bổ sung (multi-location, email anchor) nhưng ở mức khái niệm, chưa đủ chi tiết để code. Doc này chốt phần **thiết kế cụ thể tầng `audit-service`**: event nào vào chain, cấu trúc chain thật sự, verify chạy khi nào, và alert routing khi phát hiện tampering.

**Không detail lại** mục 4 (`signedContentHash` ở `contract-service`) và mục 6 (`reportHash` ở `inspection-service`) — 2 cơ chế đó đã tồn tại như nguồn phát sinh hash, doc này chỉ định nghĩa cách `audit-service` **nhận và nối** các hash đó vào chain, dùng chung 1 schema `AuditRecord` cho mọi nguồn.

---

## 2. Event Catalog vào Hash Chain

**Chốt (02/07/2026):** không phải mọi event đều vào chain. Tiêu chí: event phải mang theo **số liệu/quyết định có thể bị tranh chấp làm bằng chứng sau này**, hoặc là input để tính ra 1 con số sẽ bị tranh chấp — không chỉ riêng event dịch chuyển tiền.

### 2.1 Từ Milestone Escrow (`milestone-escrow-phase2-design.md` §7) — 6/8

| Event                                          | Vào chain? | Lý do                                                                                                             |
| ---------------------------------------------- | ---------- | ----------------------------------------------------------------------------------------------------------------- |
| `milestone.seller_weighed`                     | ✅         | Mang `sellerDeclaredWeight` — input gốc để tính Delta 1/Delta 2, cần chứng minh không bị sửa sau khi cân          |
| `milestone.buyer_received` (**24/11/2026, D98**) | ✅ | Mang `buyerReceivedWeight` — input gốc tính Delta 2 (D76: buyer nhận 2 bước, số cân nằm ở bước nhận, không ở bước xác nhận) |
| `milestone.buyer_confirmed` | ✅ | **Sửa 24/11/2026 (D98):** không mang số cân (chỉ `confirmedBy` BUYER/SYSTEM_TIMEOUT) — vào chain vì là mốc buyer chấp nhận lô hàng không lỗi, căn cứ tất toán sạch |
| `milestone.force_majeure_claimed`              | ✅         | Bằng chứng bất khả kháng seller nộp — cơ sở miễn/không miễn penalty, giá trị pháp lý cao (Điều 156/351 BLDS 2015) |
| `milestone.force_majeure_resolved`             | ✅         | Quyết định APPROVE/REJECT của Admin/Level 1.5 — kết quả tranh chấp, bắt buộc immutable                            |
| `milestone.settled`                            | ✅         | Kết quả cuối, số tiền release — bắt buộc                                                                          |
| `milestone.cancelled_with_penalty`             | ✅         | Căn cứ tính `lockDurationDays`, penalty debt — có giá trị làm bằng chứng theo Luật TM 2005 Điều 302               |
| `milestone.settled.local-check` (Local Outbox) | ❌         | Không phải domain event — chỉ là cơ chế sync nội bộ `Milestone`→`Contract`, không có ý nghĩa pháp lý              |

**Bổ sung 02/12/2026 (D136):** `consent.changed` (user-service) ✅ vào chain — bằng chứng "lúc gửi tin/chia sẻ giấy tờ này, người đó đã đồng ý câu chữ phiên bản nào". **D135:** audit-service tự ghi bản ghi `EUDR_PACKAGE_FROZEN` (lúc ký) và `EUDR_PACKAGE_FINALIZED` (lúc SETTLED) mang hash gói bằng chứng EUDR (§8) ✅ — không cần event qua broker vì chính audit-service tạo gói.

### 2.2 Nguồn khác (đã có sẵn ở mục 4, 6 — chỉ liệt kê, không thiết kế lại)

| Nguồn                        | Trigger                 | Publisher                    |
| ---------------------------- | ----------------------- | ---------------------------- |
| `Contract.signedContentHash` | `sign()` được gọi       | `contract-service` (mục 4)   |
| `reportHash`                 | INSPECTOR submit report | `inspection-service` (mục 6) |

Cả 2 dùng chung schema `AuditRecord` ở §3 — không cần thiết kế pipeline riêng. **Transport (chốt 17/07/2026):** `Contract.signedContentHash` vào chain qua chính domain event `contract.signed` (payload mở rộng mang `signedContentHash`, audit-service là consumer — bỏ "đường push riêng" chưa đặt tên ở signature §6 bước 5 bản cũ); `reportHash` vào chain qua `inspection.report_confirmed` (inspection §4). Danh sách đầy đủ — §2.4.

### 2.3 Sự kiện bảo mật External Verifier (mới, 08/07/2026 — đi kèm bank-service §3.5)

| Event / `source_type`               | Trigger                                             | Vì sao vào chain                                                                                              |
| ----------------------------------- | --------------------------------------------------- | ------------------------------------------------------------------------------------------------------------- |
| `EXTERNAL_VERIFIER_KEY_REGISTERED`  | Đăng ký/đổi public key của External Verifier        | Root-of-trust của kill switch — phải tamper-evident để Admin không lén swap key (bank-service §3.5.6 lớp 2)     |
| `SECURITY_LOCK_TRIGGERED`           | External Verifier ký lệnh emergency-lock            | Quyết định đóng băng toàn hệ thống — bằng chứng ai ra lệnh, lúc nào, lý do gì (bank-service §3.5.7)             |
| `SECURITY_UNLOCK_TRIGGERED`         | External Verifier ký lệnh emergency-unlock          | Quyết định mở băng — cùng lý do, kill switch tự nó phải tamper-evident                                         |

Cả 3 dùng chung schema `AuditRecord` §3 — `content` mang payload đã ký (không mang private key). Chúng đi vào **cả** dual-chain (global + per-subject: `subject_type = SYSTEM` cho key-registration/emergency lock — **sửa 18/07/2026**, bỏ sentinel, xem §3) **và** được OTS-anchor như event ✅ (§4.3), vì đây là loại quyết định giá trị pháp lý cao nhất — không được để rơi ngoài anchor.

---

### 2.4 Audit Ingestion Catalog — cơ chế thống nhất + danh sách đầy đủ `source_type` (mới, 17/07/2026)

**Vấn đề:** các doc khác lần lượt thêm `source_type` mới ("ghi hash vào audit-service") nhưng không doc nào chốt *đi bằng đường nào*, và catalog ở §2/§3 bị lệch so với tổng các doc (thiếu `STRUCTURING_REPORT` của bank §3.4b, thiếu source_type cho quyết định gỡ `ELEVATED_RISK` của reputation §8). Chốt cơ chế thống nhất: **mọi nguồn vào chain là 1 domain event RabbitMQ, audit-service là consumer và là writer DUY NHẤT của `audit_record`** — không service nào INSERT thẳng, không có internal API ghi hộ. Danh sách đầy đủ:

| `source_type` | Event nguồn | Publisher |
|---|---|---|
| `MILESTONE_EVENT` | các `milestone.*` ✅ theo §2.1 | contract-service |
| `CONTRACT_SIGNED` | `contract.signed` (payload mang `signedContentHash` — 17/07/2026) | contract-service |
| `CONTRACT_DOCUMENT_GENERATED` | `contract.document_generated` (mang `sourceContentHash` + `documentFileHash`) | contract-service |
| `INSPECTION_REPORT` | `inspection.report_confirmed` (tier = LEVEL_1_5) | inspection-service |
| `EXTERNAL_INSPECTION_REPORT` | `inspection.report_confirmed` (tier = LEVEL_2) | inspection-service |
| `LEVEL2_INSPECTION_COMMISSIONED` | `inspection.level2_commissioned` | inspection-service |
| `EXTERNAL_VERIFIER_KEY_REGISTERED` | `bank.verifier_key_registered` | bank-service |
| `SECURITY_LOCK_TRIGGERED` / `SECURITY_UNLOCK_TRIGGERED` | `bank.security_lock_changed {action}` | bank-service |
| `STRUCTURING_REPORT` | `bank.suspicious_report_created` | bank-service (bank §3.4b) |
| `LARGE_TRANSACTION_FLAGGED` (**mới 22/12/2026, D163**) | `bank.large_transaction_flagged` | bank-service (bank §3.4 — chuyển tiền ≥ 500 triệu; bằng chứng cho nghĩa vụ báo cáo khi nối ngân hàng thật); subject `CONTRACT` |
| `AML_RISK_CLEARED` | `reputation.elevated_risk_cleared` | reputation-service (reputation §8 mục 6 — quyết định gỡ `ELEVATED_RISK` phải defensible). D116: thêm `clearReason`, 3 id người nullable khi tự hết hạn |
| `REPUTATION_GOVERNANCE_ACTION` (**mới 30/11/2026, D116**) | `reputation.governance_action_recorded` | reputation-service — mỗi bước maker-checker (đề xuất, duyệt, từ chối); subject `USER` cho `UNLOCK_EARLY`, `ORGANIZATION_PAIR` cho `CLEAR_ELEVATED_RISK` khi event có đủ id 2 tổ chức, thiếu thì `USER_PAIR` (D132, #847) |
| `BREACH_REPORTED` (**mới 19/07/2026**) | `breach.reported` | contract-service (milestone-escrow §6.4 — thời điểm mở cáo buộc + notice là bằng chứng then chốt khi tranh cãi wrongful termination / cure deadline; mốc cáo buộc là evidence bắt buộc; event `milestone.flagged` đã bỏ 26/11/2026, D101) |
| `REMEDY_FINALIZED` (**mới 19/07/2026**) | `remedy.finalized` | contract-service (kết luận attribution + remedyLegs — chính là RemedyDecision mà escrow/reputation thực thi theo; phải bất biến + timestamp độc lập để defensible trước VIAC/toà) |
| `CONTRACT_TERMINATED` (**mới 19/07/2026**) | `contract.terminated` | contract-service (terminationType + finalBreachingRole — gồm cả `MUTUAL_REPLACEMENT` với cặp con trỏ supersede: chain chứng minh được hợp đồng cũ đóng sạch và hợp đồng mới nối đúng) |
| `CONTRACT_SETTLED` (**mới 24/11/2026, D98**) | `contract.settled` | contract-service (hợp đồng hoàn tất sau khi tiền về hết — §6.8 milestone-escrow; đối xứng `CONTRACT_TERMINATED`, dòng cuối của chuỗi hợp đồng) |
| `STAFF_ACCOUNT_CHANGED` (**mới 03/12/2026, D141**) | `user.staff_account_changed` (`CREATED \| LOCKED \| UNLOCKED \| LICENCE_SHORTENED`) | user-service — ADMIN tạo / khoá nhân viên không cần người thứ 2 duyệt, nên mỗi lần phải để dấu không xoá được (user-service §13); `subject_type = USER`; OTS-anchor như event ✅ |
| `CONVERSATION_CHAIN_HEAD` (**mới 09/12/2026, D151**) | `conversation.chain_head_recorded` | conversation-service — mỗi giờ, hash đầu chuỗi tin của mỗi cuộc chat hợp đồng có tin mới (conversation §2.4); `subject_type = CONTRACT` theo `contractId` của cuộc. Người có quyền DB viết lại cả chuỗi chat thì lệch hash đã neo |
| `DOCUMENT_SIGNING_KEY_REGISTERED` (**mới 03/12/2026, D141; sửa 16/12/2026, D154**) | không có event — audit-service tự ghi **một lần**, lúc khởi động khi chain chưa có record khoá ký PDF nào (§4.7) | audit-service; `subject_type = SYSTEM`; OTS-anchor như event ✅ |
| `AUDIT_VIEWED` (**mới 24/11/2026, D97**) | không có event — audit-service tự ghi khi ADMIN lấy bản ghi qua `/api/v1/admin/audit/**` (§4.6); `subject_type = SYSTEM`, không OTS-anchor riêng | audit-service |

`STRUCTURING_REPORT` và `AML_RISK_CLEARED` là 2 giá trị trước đây chỉ được nhắc ở bank/reputation mà chưa vào catalog này — đã gom về. `CONTRACT_DOCUMENT_GENERATED` commit tách biệt hash nội dung pháp lý (`sourceContentHash`) và hash bytes PDF (`documentFileHash`); audit-service không coi hai hash là cùng một giá trị. Record cấp hệ thống/cấp cặp (key registration, security lock, AML) dùng `subject_type = SYSTEM | USER_PAIR | ORGANIZATION_PAIR` (**sửa 18/07/2026** — bỏ hẳn contractId sentinel; sentinel làm per-contract chain lẫn semantic, giờ mỗi subject có chain riêng sạch sẽ qua `prev_hash_subject`). OTS policy: 2 nhóm security (`EXTERNAL_VERIFIER_*`, `SECURITY_*`) anchor như event ✅ (§2.3); `STRUCTURING_REPORT`/`AML_RISK_CLEARED` cũng anchor — cùng tiêu chí "quyết định có thể bị tranh chấp". **3 source_type attribution (19/07/2026)** — `BREACH_REPORTED`/`REMEDY_FINALIZED`/`CONTRACT_TERMINATED` — anchor như event ✅ theo đúng tiêu chí đó: đây là các mốc sẽ bị tranh chấp trực diện nhất (ai cáo buộc lúc nào, kết luận ra sao, hợp đồng chấm dứt kiểu gì); `subject_type = CONTRACT`.

---


## 3. Cấu trúc Chain — Dual Chain trên cùng 1 bảng

**Chốt (02/07/2026):** **không** tách 2 bảng riêng cho global chain và per-contract chain — tốn kém, trùng lặp, đi ngược lập luận "blockchain không thực tế" đã chốt cuối `services.md`. Dùng **1 bảng duy nhất**, 2 cột `previousHash` khác mục đích:

```sql
CREATE TABLE audit_record (
    record_id           CHAR(36) PRIMARY KEY,
    subject_type        VARCHAR(20) NOT NULL,   -- CONTRACT | USER_PAIR | SYSTEM | USER | ORGANIZATION_PAIR (sửa 18/07/2026 —
                                                -- thay contract_id NOT NULL + sentinel: key registration,
                                                -- emergency lock, AML cấp cặp không phải contract;
                                                -- sentinel làm per-contract chain lẫn semantic)
    subject_id          VARCHAR(100) NOT NULL,  -- contractId | "buyerId:sellerId" | "SYSTEM"
    source_type         VARCHAR(50) NOT NULL,   -- danh sách đầy đủ ở §2.4, gồm CONTRACT_DOCUMENT_GENERATED
    source_event_type   VARCHAR(100) NOT NULL,  -- vd: 'milestone.settled', 'remedy.finalized'
    source_event_id     CHAR(36) NOT NULL UNIQUE,  -- MỚI 19/07 lần 3: dedup theo domain event — RabbitMQ redeliver
                                                   -- cùng remedy.finalized/contract.terminated mà không có UNIQUE này
                                                   -- sẽ tạo 2 audit record + 2 anchor + 2 email evidence khác recordHash:
                                                   -- chain vẫn "toán học hợp lệ" nhưng lịch sử nghiệp vụ bị nhân đôi.
                                                   -- Duplicate → trả record hiện có / no-op, KHÔNG nối node mới
    causation_id        CHAR(36) NULL,             -- 19/07 lần 3: trace event gây ra record
    correlation_id      CHAR(36) NULL,             -- 19/07 lần 3: trace theo luồng nghiệp vụ
    source_hash         VARCHAR(64) NULL,       -- SỬA 18/07/2026 (round 2): hash của BẢN THỂ NGUỒN —
                                                -- signedContentHash (CONTRACT_SIGNED), reportHash
                                                -- (INSPECTION_*)... Đây mới là giá trị 3-way match với
                                                -- contract-service DB + email (§4.1); record_hash là
                                                -- chain-integrity hash, verify RIÊNG. NULL cho event
                                                -- không có source hash. Cột riêng để query/reconcile,
                                                -- không moi từ content JSON
    content              JSON NOT NULL,          -- MySQL 8 JSON (sửa dialect 18/07/2026 — JSONB là Postgres). MINIMAL HOÁ (governance §6): chỉ ID (UUID
                                             -- pseudonymous), số liệu cần verify và metadata sự kiện;
                                             -- KHÔNG contact info/tên tổ chức/địa chỉ — xoá/ẩn danh bản
                                             -- gốc ở service DB không đứt chain (quyền xoá vs immutability)
    record_hash          VARCHAR(64) NOT NULL,   -- công thức canonical — xem ngay dưới (sửa 18/07/2026)
    prev_hash_global      VARCHAR(64),            -- NULL nếu là record đầu tiên toàn hệ thống
    prev_hash_subject     VARCHAR(64),            -- NULL nếu là record đầu tiên của subject này (đổi tên từ prev_hash_contract)
    created_at           TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_record_subject ON audit_record(subject_type, subject_id, created_at);

-- TÁCH BẢNG (sửa 18/07/2026): ots_proof cũ nằm trong audit_record buộc UPDATE sau khi
-- có proof — mâu thuẫn trực tiếp với DB user chỉ INSERT+SELECT. Anchor là sự kiện
-- append-only riêng:
CREATE TABLE audit_anchor (
    anchor_id       CHAR(36) PRIMARY KEY,
    record_id        CHAR(36) NOT NULL REFERENCES audit_record(record_id),
    anchored_hash    VARCHAR(64) NOT NULL,      -- record_hash tại thời điểm anchor
    anchor_type      VARCHAR(20) NOT NULL,      -- 'OTS' (Phase 2); mở cho anchor khác
    proof            TEXT NOT NULL,             -- .ots bytes (base64)
    created_at       TIMESTAMP NOT NULL DEFAULT now()
);
-- Weekly anchor (§4.3 tầng 2) cũng INSERT vào bảng này. DB user: INSERT+SELECT cho CẢ 2 bảng.
```

**DB permission (mục 5 gốc):** DB user của `audit-service` chỉ có `INSERT` + `SELECT`, không có `UPDATE`/`DELETE` — giữ nguyên, không đổi.

**Cách tính lúc insert 1 record mới:**

```
prev_hash_global   = record_hash của row có created_at lớn nhất TOÀN BẢNG (bất kể subject)
prev_hash_subject  = record_hash của row có created_at lớn nhất CÙNG (subject_type, subject_id)
record_hash        = SHA256(canonicalJson({
                       recordId, subjectType, subjectId, sourceType, sourceEventType,
                       sourceEventId, causationId, correlationId,   -- 19/07 sync: 3 cột mới (dedup §3)
                                                                    -- VÀO canonical — nguyên tắc 18/07
                                                                    -- "mọi field đều commit" (test 11d);
                                                                    -- null giữ key theo chuẩn dưới
                       content, prevHashGlobal, prevHashSubject, createdAt
                     }))
-- SỬA P0 (18/07/2026): công thức cũ SHA256(content + prev_hash_global) KHÔNG commit
-- subject/source metadata và đặc biệt không commit prev_hash_subject — per-subject chain
-- khi đó chỉ là pointer thường, sửa được mà không gãy hash. Giờ mọi field đều được
-- cryptographically committed.
-- canonicalJson BẮT BUỘC chốt format, cấm object.toString():
--   key sort tăng dần, UTF-8, không whitespace; timestamp = ISO-8601 UTC milli;
--   số thập phân serialize dạng chuỗi cố định scale (tiền: 2 số lẻ); null giữ nguyên key.
```

**Lưu ý concurrency:** tính `prev_hash_global` cần đọc record cuối cùng toàn bảng — với nhiều contract insert đồng thời, cần `SELECT ... FOR UPDATE` trên row cuối hoặc 1 sequence riêng để tránh 2 insert cùng lúc tính ra cùng 1 `prev_hash_global` (race condition làm gãy chain ngay từ đầu). Với scale B2B forward contract thật (không phải giao dịch tần suất cao), serialize ở mức này không phải bottleneck.

**Ví dụ minh hoạ (đã thống nhất trong session):**

| Seq | subjectId (CONTRACT) | Event                              | recordHash | prevHashGlobal | prevHashSubject |
| --- | -------------------- | ---------------------------------- | ---------- | -------------- | --------------- |
| 1   | A                    | `milestone.settled`                | h1         | null           | null            |
| 2   | B                    | `milestone.settled`                | h2         | h1             | null            |
| 3   | A                    | `milestone.cancelled_with_penalty` | h3         | h2             | h1              |
| 4   | B                    | `milestone.settled`                | h4         | h3             | h2              |

- **Verify per-subject** (`WHERE subject_type='CONTRACT' AND subject_id = A`, theo `prevHashSubject` — tên cột đồng bộ schema mới, sửa 18/07/2026): dùng để export bằng chứng gọn cho riêng 1 vụ (VIAC/toà), tự-đủ-bằng-chứng, không cần giải thích gì về subject khác.
- **Verify global** (theo `prevHashGlobal`, đọc toàn bảng theo `created_at`): dùng để phát hiện **xoá nguyên cụm record của 1 contract** — per-contract chain đứng một mình không phát hiện được kiểu tấn công này, vì chain đó tự nó biến mất sạch không để lại dấu vết.

---

## 4. Multi-location Hash Storage (chi tiết mục 7 + 8)

**Cập nhật (06/10/2026):** email hợp đồng final được gửi sau document READY, không còn nằm trong transaction `sign()`. Email inspection/report giữ timing theo owner flow riêng.

### 4.1 Ba nơi lưu, phải khớp nhau

**SỬA SEMANTIC (06/10/2026) — ba hash khác vai:** `signedContentHash/sourceContentHash` commit canonical legal content; `documentFileHash` commit bytes PDF; `audit_record.record_hash` commit record + chain links. `Contract.signedContentHash = CONTRACT_SIGNED.source_hash = CONTRACT_DOCUMENT_GENERATED.content.sourceContentHash = hash nội dung trong email final`. `documentFileHash` chỉ so với bytes file-service/PDF attachment. `record_hash` luôn verify riêng và không bao giờ so trực tiếp với hai hash kia.

| #   | Nơi lưu                                                                           | Ai kiểm soát                                      | Giá trị bảo vệ                                                             |
| --- | --------------------------------------------------------------------------------- | ------------------------------------------------- | -------------------------------------------------------------------------- |
| 1   | `contract-service` DB (`Contract.signedContentHash`)                              | Platform                                          | Nguồn gốc — nơi hash được tính ra đầu tiên                                 |
| 2   | `audit-service` DB (**`audit_record.source_hash`**, `source_type = 'CONTRACT_SIGNED'`) | Platform | Bản sao thứ 2 của signedContentHash, nằm trong record đã được chain bảo vệ |
| 3   | Email final gửi buyer + seller sau `contract.document_generated`                  | **Ngoài platform** — hộp thư cá nhân buyer/seller | Ngoài tầm với của bất kỳ ai trong platform, kể cả Admin có full quyền root |

**Nội dung email (mục 7 — "có bản sao ở ngoài"):** sau `contract.document_generated`, notification-service gửi final PDF kèm `signedContentHash/sourceContentHash`, `documentFileHash`, template code/version và timestamp. `contract.signed` vẫn vào chain ngay khi chữ ký thứ hai commit; việc email/PDF bị trễ hoặc retry không làm thay đổi trạng thái ký.

**Giá trị timestamp (mục 8 — "có mốc thời gian độc lập"):** thời điểm gửi do hệ thống email bên thứ 3 (Gmail/Outlook) ghi lại, không phải đồng hồ do platform kiểm soát — platform không tự "lùi ngày" được mốc này sau khi email đã gửi.

**Bổ sung (08/07/2026) — email anchor cho External Verifier key (bank-service §3.5.6 lớp 2):** khi đăng ký/đổi public key của External Verifier, gửi email fingerprint của key đó thẳng vào hộp thư External Verifier — cùng cơ chế "bản sao ngoài platform" như email final contract cho buyer/seller. Đây là nơi lưu thứ 3 (ngoài config platform + record `EXTERNAL_VERIFIER_KEY_REGISTERED` trong chain) cho root-of-trust của kill switch: Admin lén đổi public key trong config → lệch với record đã anchor (bắt bởi `VerifyChainJob`) **và** lệch với fingerprint External Verifier tự giữ trong mail của họ.

### 4.2 Verify logic

Ba bản sao của content hash (contract-service DB, audit record và email final) phải khớp tuyệt đối vì cùng bắt nguồn từ snapshot tại chữ ký thứ hai. PDF bytes được verify thêm bằng `documentFileHash`; nó không tham gia phép so content-hash ba bên. Attacker muốn qua mặt phải sửa được cả dữ liệu nội bộ, blob/hash PDF và email đã rời platform.

### 4.3 OpenTimestamps Anchor — bổ sung (03/07/2026)

**Vấn đề mục 4.2 chưa cover:** verify logic ở trên chứng minh 3 nơi lưu khớp nhau tại đúng 1 thời điểm `sign()` — nhưng không chứng minh được **global chain hiện tại** (toàn bộ `audit_record`, không riêng 1 hợp đồng) chưa từng bị **cascade tampering**: Admin có quyền root DB xoá 1 record ở giữa/cuối chain, rồi sửa lại `prev_hash_global`/`record_hash` của toàn bộ record phía sau để chain vẫn tự-nhất-quán. `VerifyChainJob` (§5) chỉ đọc và so snapshot **hiện tại** với chính nó — một chain đã bị cascade sạch sẽ pass verify y hệt chain chưa từng bị đụng, vì không có gì để so sánh với quá khứ. Xoá ở cuối chain (record mới nhất) rẻ nhất cho attacker — không ai đang trỏ `prev_hash_global` về nó, nên không cần cascade gì cả.

**Giải pháp:** neo `record_hash` của các event quan trọng lên Bitcoin qua **OpenTimestamps (OTS)** — dịch vụ mã nguồn mở, dùng calendar server công khai miễn phí gom hash của nhiều người dùng thành 1 giao dịch Bitcoin duy nhất, chia phí ra gần như 0 đồng mỗi lần dùng. Không cần ví crypto, không cần thẻ thanh toán — chỉ gọi REST API bình thường. Verify sau này (`ots verify`, chạy offline) không phụ thuộc platform còn sống hay hợp tác hay không — đúng tinh thần multi-location đã chốt ở §4.1, thêm 1 nơi lưu nằm hẳn ngoài mọi hệ thống do platform kiểm soát.

**Trigger — 2 tầng, không chỉ theo sự kiện (sửa lại 03/07/2026, phát hiện gap so với bản đầu):** event-triggered (mỗi event ✅ trong Event Catalog) không đủ tự nó — quy mô B2B forward contract tần suất thấp (§3), hoàn toàn có thể có 1 tuần không phát sinh event ✅ nào cả, lúc đó không có OTS nào được tạo suốt tuần, cửa sổ tấn công mở toang dù cơ chế event-triggered vẫn tồn tại trên giấy. Nên `VerifyChainJob` (§5.1) **luôn** tự tạo thêm 1 OTS độc lập cho head hiện tại mỗi Chủ Nhật, không phụ thuộc tuần đó có event ✅ hay không — đảm bảo trần cứng: cửa sổ tấn công không bao giờ vượt quá 7 ngày, bất kể platform có giao dịch hay ế.

_Tầng 1 (event-triggered; **durable hoá 19/07 lần 3 — gọi API "ngay lập tức" có crash window**):_ mỗi khi 1 event thuộc danh sách ✅ ở Event Catalog (§2.1) được ghi vào `audit_record`, **cùng transaction** insert 1 row `anchor_request_outbox(record_id UNIQUE, status, retry_count, next_attempt_at)`; worker riêng đọc outbox → gọi OTS API lấy `.ots` → insert `audit_anchor` → đánh dấu DONE, retry với backoff khi OTS timeout. Đây là đúng bài Local Outbox milestone-escrow đã dùng, không phải cơ chế mới. Bản cũ gọi OTS inline sau commit: app chết/OTS timeout giữa chừng → audit_record tồn tại nhưng không anchor, không email proof — weekly anchor về sau chỉ neo head toàn hệ, KHÔNG khôi phục được proof/email riêng đã hứa cho milestone đó. Worker lấy `.ots` cho `record_hash` — vì `record_hash` đã cuốn theo toàn bộ lịch sử qua `prev_hash_global`, nó tự nhiên là commitment cho **toàn bộ chain**, không chỉ riêng record đó. Lưu `.ots` bằng cách **INSERT 1 row `audit_anchor`** trỏ `record_id` vừa ghi (sửa 18/07/2026 — không UPDATE `audit_record`, bảng đó bất biến tuyệt đối).

_Tầng 2 (weekly, luôn chạy):_ `VerifyChainJob` mỗi Chủ Nhật tự tạo 1 OTS mới cho `record_hash` của head hiện tại (INSERT `audit_anchor` mới, `record_id` = head), kể cả khi tuần đó không có event ✅ nào — dùng làm điểm neo cho lần verify tuần sau (§5.1).

**Gửi cho buyer/seller — chỉ tại `milestone.settled`:** sau khi ghi audit record và lấy `.ots`, audit-service publish `notification.milestone_anchor_requested` với payload `{contractId, milestoneId, recipients, recordHash, otsProof, settlementSummary}` (đúng `notification-commands.yaml`, không có field nào khác). Command có `eventId` mới của chính nó; event gốc `milestone.settled` nằm ở `causationId` của envelope, không có `sourceEventId` trong payload (sửa 26/11/2026). `recipients` được propagate từ payload `milestone.settled` vì audit-service là pure consumer, không Feign ngược user-service. Notification đính proof vào email quyết toán; không gửi ở mọi event ✅ trung gian để tránh noise/spam.

**Cửa sổ tấn công còn lại:** trần cứng 7 ngày nhờ tầng 2 (luôn chạy, không phụ thuộc hoạt động platform); tuần nào có event ✅ thì cửa sổ thực tế hẹp hơn nhiều nhờ tầng 1. Không triệt tiêu hoàn toàn — giới hạn cố hữu của bất kỳ mô hình chốt-theo-mốc nào (kể cả anchor liên tục theo mili-giây cũng còn khe hở, chỉ hẹp gần bằng 0), không phải lỗi thực thi.

**Giới hạn cần nói rõ khi trình bày:** OTS chỉ giải quyết vế "bằng chứng có tồn tại độc lập ngoài platform hay không" — **không** giải quyết vế "có ai chủ động đi đối chiếu hay không". Xem cập nhật ở §6.

### 4.4 External Verifier self-service query — biến "phải có người chủ động nhìn" thành chủ động được (mới, 08/07/2026)

**Vấn đề §4.3 để lại:** OTS đảm bảo bằng chứng tồn tại độc lập, nhưng vế "phải có người chủ động đối chiếu" vẫn treo — trong kiến trúc gốc, `VerifyChainJob` (§5.1, chạy **trong** platform) là nơi duy nhất chủ động chạy phép đối chiếu. Nếu chính job đó bị Admin vô hiệu hoá/kết quả bị lờ đi thì không ai phát hiện.

**Giải pháp — cho External Verifier một watchdog độc lập, chạy NGOÀI platform:** expose `GET /api/v1/security/audit-hash?contractId=...` (**sửa 17/07/2026:** endpoint do **audit-service** serve trực tiếp — data `audit_record` là của nó; để bank-service serve thì phải Feign sang đọc hộ, thêm 1 hop vô nghĩa. Bank §3.5.1 giữ đúng 2 đường lock/unlock. Endpoint chỉ-đọc, auth nhẹ `X-Api-Key`, không cần chữ ký vì hash không phải bí mật) để tổ chức vận hành platform (Software Buyer — VICOFA/VRA/doanh nghiệp bất kỳ, **không cột cứng 1 tên**) tự query `record_hash` hiện tại của platform và đối soát với bản hash "mộc" họ đang giữ (nhận qua email anchor §4.1). Đây là lần đầu phép đối chiếu **không** phụ thuộc job nội bộ platform: verifier tự chạy được bất cứ lúc nào, bằng lịch riêng của họ, platform không can thiệp được.

**Nối vào kill switch:** nếu verifier phát hiện hash lệch → họ ký lệnh `emergency-lock` (bank-service §3.5) bằng private key của họ → đóng băng toàn hệ thống. Đường phát hiện (query) và đường phản ứng (lock) đều nằm ngoài tầm Admin — Admin không có private key nên không giả được lệnh, cũng không tắt được watchdog vì nó chạy ở hạ tầng verifier.

**Thu hẹp §6 tới đâu:** vế "phải có người chủ động nhìn" không còn phụ thuộc **duy nhất** vào job nội bộ — có thêm 1 bên ngoài chủ động nhìn được, với công cụ tự động (query API + đối soát). **Không đóng hoàn toàn:** nếu External Verifier không bao giờ query, hoặc thông đồng với Admin, thì vẫn hở — nhưng đây là bên độc lập, khác người, khác hạ tầng, khác động cơ so với Admin, nên rủi ro thấp hơn hẳn so với chỉ dựa 1 job nội bộ. Giới hạn cố hữu trusted-operator vẫn còn, chỉ nhỏ lại.

---

### 4.5 Internal read API cho ledger reconciliation (mới, 18/07/2026)

`GET /internal/v1/audit/records?contractId&sourceType&from&to` — read-only, service-to-service secret, **không route Gateway** (gateway §3.5). Caller Phase 2 duy nhất: `LedgerAuditReconciliationJob` của bank-service (bank §5b.1) — đối chiếu số tiền trong `audit_record.content` vs ledger, lấp lớp check "tiền đi đúng như record đã anchor chưa" mà chain verify (chỉ soát hash) không cover. Audit-service vẫn là writer duy nhất; API này không có đường ghi.

`GET /internal/v1/audit/contract-ids?sourceType&from&to` (mới, 23/12/2026) — cùng caller, cùng quyền: danh sách `contractId` có record `sourceType` được ghi trong kỳ `[from, to)`. Job bắt đầu từ danh sách này thay vì từ ledger: ledger mất sạch bút toán của một hợp đồng (vd restore `bank_db` từ bản cũ, governance §8c) thì hợp đồng đó vẫn được so và báo lệch.

For reconciliation-relevant records, `content` is a typed projection rather than an open JSON object: `{contractId, milestoneId?, settledAmount, seizedAmount, sourceEventId?, releaseLegs[], refundLegs[]}`. Each leg carries `{entryType, amount, sourceEventId}`. Level 2 records copy the explicit seller-release/buyer-refund legs from the canonical event; `milestone.settled` maps `actualAmount` to `settledAmount`; `milestone.cancelled_with_penalty` maps its penalty leg to `seizedAmount`. Zero is represented in audit projection where needed, but bank commands with zero are omitted.


### 4.6 Xem nhật ký bằng chứng trên FE — bên của hợp đồng và ADMIN (mới, 24/11/2026, D97)

**Vì sao:** "bằng chứng không ai sửa được" chỉ thuyết phục khi người dùng tự nhìn và tự kiểm được. §4.4 cho External Verifier kiểm bằng API; mục này cho buyer/seller kiểm hợp đồng của chính họ và cho ADMIN (người giữ quyền audit/security, data-governance §5) kiểm toàn bộ, ngay trên FE. API: `golden-flow-api.yaml` `/api/v1/audit/**` và `/api/v1/admin/audit/**`, audit-service serve, chỉ đọc (trừ dòng ghi vết bên dưới).

**Buyer/seller — tab "Bằng chứng" trong chi tiết hợp đồng:**
- Chỉ hợp đồng mình là một bên: audit-service so `X-User-Id` với `buyerId`/`sellerId` trong bản ghi `CONTRACT_SIGNED` của hợp đồng (đã có trong chain, không gọi contract-service). Không phải bên của hợp đồng, hoặc hợp đồng chưa có bản ghi nào → 404 `AUDIT_TRAIL_NOT_FOUND`, không lộ hợp đồng có tồn tại hay không.
- Thấy mọi bản ghi có `subject = (CONTRACT, contractId)`, cũ trước mới sau: loại, thời điểm, `recordHash`, `content` (đã minimal hoá §3 — chỉ ID, số liệu, hash; mọi thứ trong đó 2 bên vốn đã thấy trên màn hợp đồng). **Không** thấy `prevHashSubject`/`prevHashGlobal`, `globalSeq`, hay bản ghi của chủ thể khác (USER_PAIR — AML; SYSTEM — khoá bảo mật, key verifier, lượt xem của ADMIN).
- `currentRecordHash` (bản ghi mới nhất) làm nổi để chép và đối chiếu với email bằng chứng (§4.1).
- Nút "Kiểm tra lại" → `GET .../verification` scope `CONTRACT`: tính lại `recordHash` từng bản ghi theo công thức §3 và so `prevHashSubject` với `recordHash` của bản ghi trước cùng chủ thể. Trả `INTACT`, hoặc `BROKEN` + bản ghi đầu tiên hỏng + lý do (`RECORD_HASH_MISMATCH` = nội dung bị sửa; `SUBJECT_LINK_BROKEN` = mắt xích đứt, có dòng bị xoá/chèn).
- Lượt xem: chỉ log ứng dụng của audit-service (`event=audit_trail_viewed`), không ghi vào chain — họ xem dữ liệu của chính họ, ghi vào chain chỉ làm phình.

**ADMIN — menu "Nhật ký bằng chứng":**
- Theo hợp đồng: như bên của hợp đồng, thêm `prevHashSubject`, `prevHashGlobal`, `globalSeq`, `sourceEventId`.
- Toàn hệ thống: mọi bản ghi mọi chủ thể, mới nhất trước, phân trang, lọc theo `subjectType`. Nút "Kiểm tra toàn chuỗi" → scope `GLOBAL`: duyệt theo `globalSeq`, tính lại hash và so `prevHashGlobal` (`GLOBAL_LINK_BROKEN`). Cùng logic với `VerifyChainJob` (§5) — viết một lần, job #257 gọi lại.
- **Ghi vết lượt xem vào chain:** mỗi lần ADMIN lấy bản ghi (theo hợp đồng hoặc toàn hệ thống), audit-service ghi một bản ghi `AUDIT_VIEWED` (`subject_type = SYSTEM`, `subject_id = "SYSTEM"`, `source_event_type = audit.viewed`, `source_event_id` = UUID mới, `content = {adminUserId, scope: CONTRACT|GLOBAL, contractId?, subjectTypeFilter?, page?, export?, exportId?}`; `export` = `CSV` khi xuất tay, `WEEKLY_CSV` khi tải file tuần, D166) trong cùng transaction trước khi trả kết quả. Lý do khác log thường của data-governance §8: người cần đề phòng ở đây chính là ADMIN, mà log ứng dụng thì ADMIN sửa/xoá được không dấu vết; bản ghi trong chain thì runtime account không xoá được (chỉ `INSERT, SELECT`), còn root xoá thì gãy chuỗi. Bản ghi này thuộc chủ thể SYSTEM nên không chen vào chuỗi của hợp đồng mà buyer/seller xem. Gọi `verification` không ghi vết (không lộ nội dung).

**Giới hạn (ghi trên màn):** kiểm chuỗi phát hiện sửa nội dung và xoá/chèn ở giữa; **xoá các bản ghi mới nhất** chỉ bắt được khi so với anchor OpenTimestamps (§4.3). Khi chưa có anchor phủ bản ghi mới nhất (#256 chưa làm), kết quả trả `anchorStatus = NOT_ANCHORED` và màn ghi "chưa đóng dấu thời gian".

### 4.7 Khoá ký PDF của sàn (mới 03/12/2026, D141)

Mọi PDF rời sàn (hợp đồng đã ký, sao kê, bảng kê 02/TNDN, gói bằng chứng EUDR) được ký PDF/CMS bằng **một** khoá của sàn qua thư viện chung (contract-document-consent §5b). Chứng thư tự ký, nên người nhận phải có chỗ đối chiếu dấu vân tay **ngoài file** — kẻ sửa PDF có thể tự tạo chứng thư khác cùng tên rồi ký lại. Ba chỗ, cùng mô hình khoá External Verifier (§4.1, bổ sung 08/07):

1. **Chain (sửa 16/12/2026, D154 — khoá cố định):** audit-service (một trong các service ký) lúc khởi động tính SHA-256 dấu vân tay chứng thư đang cấu hình. Chain **chưa có** record `DOCUMENT_SIGNING_KEY_REGISTERED` nào → ghi record (nội dung: dấu vân tay, subject DN, hiệu lực từ–đến; không mang khoá riêng) và OTS-anchor; khởi động lại nhiều lần hay nhiều replica cùng lúc vẫn chỉ ra một record. Chain **đã có** record → **không ghi gì**, kể cả khi dấu vân tay khác. `VerifyChainJob` so dấu vân tay đang cấu hình với record đó; lệch → verify fail, alert như §5.2 (`notification.audit_failure_requested` tới ADMIN và các địa chỉ phía Software Buyer, song song, không qua bước duyệt).
   - **Lý do:** nếu khởi động gặp dấu vân tay lạ mà tự ghi record mới, người có quyền sửa config server thay file khoá rồi restart là chain tự công nhận khoá của họ, không ai được báo. Khoá cố định thì khoá lạ luôn là báo động.
   - Alert **không** tự kích hoạt khoá khẩn cấp: khoá PDF bị đổi chỉ làm PDF ký sau đó không tin được, tiền và chữ ký trong hệ thống không đổi. External Verifier đọc alert rồi tự quyết có ký lệnh kill switch (bank-service §3.5) hay không.
   - File khoá sinh một lần lúc deploy, nằm ngoài repo và image; `demo/reset.sh` xoá DB nhưng giữ file khoá. Chứng thư tự ký tạo với hiệu lực đủ dài cho đời dự án (10 năm).
2. **Trang công khai** "Kiểm tra chữ ký tài liệu" trên web, không cần đăng nhập, đọc `GET /api/v1/public/document-signing-certificate` (audit-service): chứng thư PEM, dấu vân tay SHA-256, hiệu lực, `recordHash` của record đăng ký; kèm hướng dẫn xem chữ ký trong Adobe/Foxit.
3. **Chân mail** gửi hợp đồng đã ký (`notification.contract_document_ready_requested` mang `signingCertificateFingerprint`).

`contract.document_generated` mang thêm `signingCertificateFingerprint`; audit-service đối chiếu với record đăng ký mới nhất khi ingest — lệch (một service bị cấu hình khoá khác) → ghi record vẫn đúng như nhận nhưng alert như §5.2. Phase 2 **không hỗ trợ đổi khoá** (known limitation). Production: chứng thư từ CA được trình đọc PDF tin cậy, kèm quy trình đổi khoá có người thứ hai xác nhận — thiết kế riêng khi làm.

### 4.8 Xuất nhật ký ra file (mới 23/12/2026, D166)

**Xuất theo tuần (tự động).** 03:00 thứ Hai (giờ Việt Nam), sau verify và digest của Chủ Nhật (§5.1), job của audit-service xuất trọn tuần vừa hết:
- Tuần = 00:00 thứ Hai tới trước 00:00 thứ Hai kế, giờ Việt Nam, theo `created_at`; mọi chủ thể, thứ tự `globalSeq`; cột giống xuất tay (`exportAuditRecords`).
- Lưu ở file-service qua `storeSystemGenerated` (`text/csv`). Tuần không vừa 10 MiB → cắt thành nhiều file theo ranh giới bản ghi, mỗi file có dòng tiêu đề riêng. Tuần không có bản ghi → vẫn 1 file chỉ có dòng tiêu đề, để nhìn vào biết job đã chạy.
- `Idempotency-Key = audit-week:<thứ Hai>:<phần>`: chạy lại không sinh file trùng. Bảng `audit_weekly_export` giữ fileId, phần, khoảng `globalSeq`, số bản ghi, SHA-256; chỉ ghi khi đủ mọi phần của tuần.
- Lưu `fileId` vào `audit_weekly_export` xong thì gọi `confirmAttached` cho từng file; chưa gọi được thì lần chạy sau gọi lại. File không được xác nhận bị file-service coi là mồ côi và xoá sau 1 tuần (file-service §7).
- Lỡ tuần (service tắt, file-service lỗi) → lần chạy sau xuất bù mọi tuần còn thiếu, từ tuần của bản ghi đầu tiên.
- Giữ vĩnh viễn như audit chain (data-governance §8): nội dung là bản sao của chain.
- ADMIN xem danh sách và tải (`listWeeklyAuditExports`, `downloadWeeklyAuditExport`). Mỗi lượt **tải** ghi một `AUDIT_VIEWED` (§4.6); xem danh sách thì không, vì chỉ có metadata.

**Xuất tay** (`exportAuditRecords`): tối đa 31 ngày mỗi lần, quá → 400. Lý do: lúc đọc, xuất tay giữ khoá chain nên bản ghi mới phải chờ; khoảng dài đã có file tuần. Job tuần không giữ khoá chain: tuần đã qua thì không còn bản ghi mới nào rơi vào.

File tuần là bản sao tiện đọc, không phải bằng chứng độc lập: đối chiếu vẫn theo `record_hash` trong file với chain và anchor (§4.1–§4.3).

## 5. Weekly Verify Job

**Chốt (02/07/2026):** không chỉ verify lúc export EUDR report (quá hiếm, phát hiện muộn) — thêm `@Scheduled` job chạy **định kỳ hàng tuần, 2-3h sáng Chủ Nhật** (giờ traffic thấp nhất, cùng convention với Outbox Poller chạy nền).

### 5.1 Thứ tự với Weekly Digest (mục 8)

Verify chạy **trước**, digest gửi **sau**, cùng 1 lần chạy tuần — không phải 2 job độc lập không biết tới nhau:

```
02:00 CN — VerifyChainJob chạy:
  1. Đọc toàn bộ audit_record theo created_at (global chain)
  2. Tính lại record_hash từng row theo công thức §3, so với record_hash đã lưu
  3. Lấy anchoredHash = `anchored_hash` mới nhất trong `audit_anchor` (event-triggered trong tuần, hoặc weekly anchor tuần trước nếu tuần này chưa có event ✅ nào) → query SELECT 1 FROM audit_record WHERE record_hash = anchoredHash. Vì record_hash phụ thuộc đệ quy vào toàn bộ lịch sử phía trước, cascade tampering ở bất kỳ điểm nào trước hoặc tại vị trí đó sẽ làm giá trị này biến mất khỏi bảng — không cần biết attacker sửa bao nhiêu dòng, chỉ 1 query là đủ
  4. Tạo OTS mới cho record_hash của head hiện tại (tầng 2, §4.3) — luôn chạy, không phụ thuộc tuần này có event ✅ hay không, dùng làm anchoredHash cho lần verify tuần sau
  5. Nếu khớp 100% ở bước 2 và anchoredHash vẫn tồn tại ở bước 3 → set flag WEEKLY_VERIFY_OK
  6. Nếu có row lệch (bước 2) hoặc anchoredHash không tìm thấy (bước 3) → set flag WEEKLY_VERIFY_FAILED, ghi lại vị trí lệch đầu tiên tìm được, hoặc note "anchored hash missing — cascade tampering" nếu bước 2 pass nhưng bước 3 fail

02:30 CN — DigestJob chạy (chỉ sau khi VerifyChainJob xong):
  - Nếu WEEKLY_VERIFY_OK → tính hash head và publish `notification.audit_digest_requested`
    tới danh sách Software Buyer contacts
  - Nếu WEEKLY_VERIFY_FAILED → KHÔNG publish digest; publish
    `notification.audit_failure_requested` theo flow alert §5.2
```

**Note quy mô (03/07/2026, ghi nhận có chủ đích, không thiết kế chi tiết — ngoài phạm vi capstone):** bước 1-2 quét toàn bảng mỗi lần chạy — chi phí O(n) theo số record trong bảng, không phải chi phí hash (SHA256 mỗi record luôn O(1), không đổi theo kích thước chain — xem cách tính ở §3). Ở quy mô vài nghìn tới vài chục nghìn record, không đáng lo. Nếu vận hành nhiều năm và bảng phình tới hàng triệu record, `VerifyChainJob` sẽ chậm dần tuyến tính theo thời gian — hướng fix (không detail ở đây) là incremental verify: lưu con trỏ `last_verified_record_id`, mỗi lần chỉ verify phần mới từ lần chạy trước thay vì quét lại từ đầu.

### 5.2 Alert Routing khi Verify Fail

**Vấn đề đã nhận diện trong session:** nếu chỉ báo Admin rồi đợi Admin điều tra mới quyết định có báo tiếp không — trường hợp chính Admin là người sửa data, Admin chỉ cần không bao giờ "điều tra xong" là chặn được cảnh báo vĩnh viễn. Không được để 1 người duy nhất làm gatekeeper.

**Chốt cơ chế:** verify fail → hệ thống **tự động bắn song song, không qua bước duyệt của ai**:

1. **Admin** — để điều tra kỹ thuật, xác định chính xác record/contract nào bị ảnh hưởng.
2. **Nhiều địa chỉ liên hệ phía Software Buyer** (hiệp hội/DN deploy) — **không chỉ 1 người** (giảm rủi ro collusion của đúng 1 cá nhân phía nhận, dù không loại trừ hoàn toàn được nếu tất cả cùng thông đồng — xem §6).

Cả 2 hướng nằm trong cùng payload `notification.audit_failure_requested`, gửi **cùng lúc, tự động qua `notification-service`**, không có bước "Admin xác nhận trước rồi mới gửi tiếp".

**Về việc báo cho buyer/seller trong từng hợp đồng cụ thể:** không báo ngay lúc verify fail (chưa xác định được contract nào bị ảnh hưởng, báo nhầm gây hoang mang). Sau khi Admin điều tra xong, khoanh vùng đúng `contract_id` bị ảnh hưởng → mới thông báo cho đúng buyer/seller của contract đó qua kênh liên lạc thông thường (không phải tự động, cần người xác nhận nội dung trước khi gửi vì đây là thông tin nhạy cảm, cần chính xác).

---

## 6. Known Limitation (ghi nhận có chủ đích, không phải điểm mù)

Toàn bộ thiết kế 3 lớp (hash chain + multi-location + email anchor) đứng trên giả định **trusted operator** đã chốt từ đầu (`services.md`, dòng cuối): _"Platform có trusted operator — bài toán trustless consensus không tồn tại."_

**Kịch bản không giải quyết được trong scope này:** nếu Admin **và** toàn bộ (hoặc đa số) người nhận cảnh báo phía Software Buyer cùng thông đồng — không có cơ chế software nào trong kiến trúc hiện tại chặn được, vì đây chính xác là bài toán trustless consensus mà blockchain giải quyết bằng cách phân tán ra nhiều node độc lập không ai kiểm soát hết, và nhóm đã quyết định không theo hướng đó (5 tháng, 3 người, không thực tế).

**2 lớp vẫn đứng vững kể cả trong kịch bản xấu nhất này:**

- Email final sau document READY gửi cho **buyer/seller thật trong từng hợp đồng cụ thể** — người này khác hoàn toàn, thời điểm khác hoàn toàn so với người nhận weekly digest. Không bị ảnh hưởng bởi collusion ở phía hiệp hội.
- Bằng chứng toán học (hash mismatch) tồn tại độc lập với việc có ai chủ động báo hay không — bất kỳ bên thứ 3 nào sau này (luật sư, chuyên gia toà chỉ định) tự chạy lại được đúng phép verify này trên dữ liệu thô, không cần platform "thông báo" mới phát hiện ra.
- OTS anchor (§4.3, bổ sung 03/07/2026) cho global commitment hash — verify được ngay cả khi platform sập hoàn toàn, không domain, không server, vì bằng chứng nằm trên Bitcoin, không nằm trong hệ thống của platform.
- **External Verifier self-service watchdog (§4.4, bổ sung 08/07/2026)** — tổ chức vận hành platform (Software Buyer, không cột cứng VICOFA) tự query hash đối soát bằng lịch riêng, ngoài tầm Admin, và có đường ký lệnh kill switch (bank-service §3.5) nếu phát hiện lệch. Đây là lần đầu phép đối chiếu chủ động **không** phụ thuộc duy nhất vào job nội bộ platform.

**Cập nhật (03/07/2026) — OTS thu hẹp limitation này, không đóng hoàn toàn, cần nói rõ ranh giới khi trình bày:** OTS chỉ giải quyết vế _"bằng chứng toán học có tồn tại độc lập ngoài platform hay không"_ — nếu Admin và toàn bộ (hoặc đa số) người nhận digest cùng thông đồng **và không ai chủ động đối chiếu** OTS proof với chain hiện tại, thì có anchor hay không cũng không tạo ra khác biệt thực tế, vì `VerifyChainJob` (§5.1 bước 3) là nơi duy nhất trong kiến trúc chủ động chạy phép đối chiếu đó — nếu chính job này bị vô hiệu hoá hoặc kết quả bị bỏ qua, OTS proof vẫn tồn tại trên Bitcoin nhưng không ai tra cứu nó. OTS không tạo ra động lực phát hiện — nó chỉ đảm bảo rằng **khi** có người chịu nhìn (luật sư, chuyên gia toà chỉ định, kiểm toán độc lập), họ nhìn được sự thật mà không cần platform "thông báo" hay "cho phép". Vế "phải có người chủ động nhìn" vẫn là giới hạn cố hữu của mô hình trusted-operator, OTS không đổi được vế này.

**Cập nhật (08/07/2026) — External Verifier watchdog thu hẹp thêm vế "phải có người chủ động nhìn", vẫn không đóng hoàn toàn:** §4.4 + kill switch (bank-service §3.5) đưa phép đối chiếu ra **ngoài** platform — một bên độc lập (Software Buyer, khác người/khác hạ tầng/khác động cơ so với Admin) tự query hash và tự đóng băng hệ thống được khi phát hiện lệch, không còn phụ thuộc **duy nhất** vào `VerifyChainJob` nội bộ. Nhưng nếu External Verifier không bao giờ chủ động query, hoặc chính họ thông đồng với Admin, thì vẫn hở — đây là bài toán trustless consensus cố hữu mà nhóm đã quyết định không giải bằng blockchain. Kill switch chuyển "người chủ động nhìn" từ **bên trong** (dễ bị Admin vô hiệu) sang **có thêm 1 bên ngoài** (khó hơn nhiều), không xoá hẳn nhu cầu "phải có người chịu nhìn".

**Khi hội đồng hỏi:** _"Đây là giới hạn cố hữu của mô hình trusted-operator mà nhóm chọn có chủ đích thay vì blockchain, phù hợp ràng buộc thời gian/nhân lực thật của dự án — không phải điểm mù bị bỏ sót. External Verifier kill switch thu hẹp lỗ hổng bằng cách đưa cả phát hiện lẫn phản ứng ra ngoài tầm Admin nội bộ."_

---

## 8. Gói bằng chứng EUDR (mới 02/12/2026 — D135, owner audit-service, code: Cường)

**Gói này hỗ trợ buyer làm tờ khai DDS, không phải DDS.** Tên hiển thị: "EUDR evidence package / DDS-supporting export". Risk assessment, mitigation và nộp DDS là việc của buyer/trader theo pháp luật EU.

**Gắn với hợp đồng, không với listing:** buyer khai cho đúng lô hàng đã mua; một listing bán cho 3 buyer ra 3 gói.

```text
contract.signed  → audit-service gọi product getContractPlotEudrEvidence(contractId)
                 → dựng gói (JSON chuẩn hoá) → packageHash → bản ghi EUDR_PACKAGE_FROZEN vào chain
                 → status FROZEN
contract.settled → thêm lượng thực giao từng đợt (từ milestone.settled đã có trong chain)
                 → sinh PDF (ký PDF/CMS bằng khoá của sàn, D141 §4.7) + GeoJSON + CSV qua file-service storeSystemGenerated
                 → bản ghi EUDR_PACKAGE_FINALIZED (hash từng file) → status FINAL
lỗi sinh file    → status GENERATION_FAILED, OPERATOR bấm sinh lại (nội dung đóng băng không đổi)
```

**Nội dung:**
- Danh sách lô + tọa độ (GeoJSON theo định dạng hệ thống thông tin EUDR: POLYGON, hoặc POINT cho lô ≤ 4 ha), tỉnh, diện tích.
- Kết quả từng lô: lớp 1 (`dataset_version`), lớp 2 (`rule_version`, ngày kiểm, năm/diện tích biến động), lớp 3 (kết luận OPERATOR, ngày), `eudrStatus` lúc đóng băng.
- Giấy tờ seller đã nộp và đã được đối chiếu: **mặc định chỉ kết quả đối chiếu + hash file**, kèm câu chữ cố định "AgriContract đã đối chiếu … không thay thế xác nhận của cơ quan nhà nước". File gốc chỉ được kèm khi seller có consent `SHARE_ORIGINAL_DOCUMENTS` cho hợp đồng đó còn hiệu lực lúc sinh (user-service §12; seller tự cam kết đã được người đứng tên đồng ý). Không kèm CCCD hay dữ liệu cá nhân khác.
- Lượng hàng thực giao từng đợt (bản FINAL).
- `packageHash`, thời điểm đóng băng, phiên bản dữ liệu, tham chiếu bản ghi chain để ai cũng kiểm được gói không bị sửa (`/api/v1/audit/**`, §4.6).

**Ai tải:** mọi thành viên của tổ chức buyer và tổ chức seller của hợp đồng, và OPERATOR. Mỗi lần tải ghi log. Buyer gửi tiếp cho cơ quan EU hay khách của họ là việc của buyer. **EU hỏi thêm giấy tờ gốc:** buyer gửi yêu cầu qua sàn, seller duyệt từng lần; duyệt → sinh bản bổ sung có file gốc, hash riêng.

`goodsTerms.traceabilitySnapshot` (milestone-escrow §2.1c) giữ nullable và không dùng ở v1: gói chỉ có sau chữ ký thứ 2, liên kết qua `contractId`.

## 7. Status — Hash Chain Design

**Chốt (02/07/2026):** 6/8 Milestone event vào chain (loại `flagged`, `milestone.settled.local-check`). Schema `AuditRecord` dual-chain (`prevHashGlobal` + `prevHashSubject` — tên cột đổi 18/07/2026 cùng subject model §3) trên cùng 1 bảng; `audit_anchor` tách riêng cho proof (18/07/2026). Mục 7+8 = cùng 1 email, 2 giá trị (bản sao ngoài platform + timestamp độc lập). 3 nơi lưu source hash (`contract-service` DB, `audit_record.source_hash`, email) phải khớp tuyệt đối; `record_hash` là chain-integrity, verify riêng (sửa semantic 18/07/2026, §4.1). Verify job chạy hàng tuần 2-3h sáng CN, trước digest. Verify fail → alert tự động song song Admin + nhiều contact Software Buyer, không qua gatekeeper 1 người. Buyer/seller từng hợp đồng chỉ được báo sau khi khoanh vùng xong, không tự động. Collusion toàn diện (Admin + hiệp hội) là known limitation có chủ đích, không phải thiếu sót.

**Chốt bổ sung (03/07/2026) — OpenTimestamps Anchor** (~~thêm cột `ots_proof` vào `audit_record`~~ — **superseded 18/07/2026:** proof nằm ở bảng append-only `audit_anchor` riêng, §3; giữ nguyên phần còn lại của chốt này)**:** Anchor lên Bitcoin qua OpenTimestamps theo sự kiện (không theo lịch cố định) cho các event ✅ trong Event Catalog (§4.3) — miễn phí, không cần ví crypto/thẻ thanh toán, dùng calendar server công khai. Gửi `.ots` cho buyer/seller chỉ tại `milestone.settled`, tránh noise email ở các bước trung gian. `VerifyChainJob` (§5.1) thêm bước 3 đối chiếu OTS proof với head hiện tại của chain — bắt được **cascade tampering** (xoá + sửa lại toàn bộ prevHash phía sau để chain tự-nhất-quán), kiểu tấn công mà verify tự-so-với-chính-nó ở bản gốc 02/07 không phát hiện được, vì nó chỉ so sánh trạng thái hiện tại với chính nó, không có điểm neo quá khứ để đối chiếu. Known Limitation §6 được thu hẹp một phần (vế "bằng chứng độc lập ngoài platform"), **không** đóng hoàn toàn — vế "phải có người chủ động đối chiếu" vẫn còn nguyên, đây là giới hạn cố hữu, không phải thiếu sót của lần bổ sung này.

**Chốt bổ sung (08/07/2026, chiều) — thêm External Verifier layer (đã review + đóng lại 13/07/2026):**
- **§2.3** — 3 `source_type` mới vào Event Catalog + `audit_record`: `EXTERNAL_VERIFIER_KEY_REGISTERED` (root-of-trust kill switch), `SECURITY_LOCK_TRIGGERED`/`SECURITY_UNLOCK_TRIGGERED` (quyết định đóng/mở băng). Cả 3 OTS-anchor như event ✅.
- **§4.1** — email anchor mở rộng: gửi fingerprint public key External Verifier lúc đăng ký/đổi key (nơi lưu thứ 3 cho root-of-trust).
- **§4.4** — External Verifier self-service query (`GET /audit-hash`, chỉ-đọc): bên ngoài platform tự đối soát hash bằng lịch riêng, nối vào kill switch (bank-service §3.5). Lần đầu phép đối chiếu chủ động không phụ thuộc **duy nhất** job nội bộ.
- **§6** — Known Limitation thu hẹp thêm (vế "phải có người chủ động nhìn"), **không** đóng hoàn toàn — External Verifier vẫn phải chịu query, và collusion Admin+verifier vẫn là giới hạn cố hữu.

**Generic hoá — KHÔNG cột cứng VICOFA:** mọi phần mới dùng "External Verifier / Software Buyer" (tổ chức mua & vận hành platform bất kỳ), không hardcode tên tổ chức. Trả lời hội đồng câu "nếu VICOFA không mua thì sao": cơ chế chạy với bất kỳ tổ chức vận hành nào, VICOFA chỉ là ví dụ minh hoạ.

**Đã đóng (13/07/2026):** đồng bộ với `bank-service-phase2-design.md` §3.5 xong — 2 `source_type` mới khớp 2 bên; review §2.3/§4.4 end-to-end xong — chain append cho External Verifier key + security lock/unlock nhất quán với 3 lớp gốc. **Sẵn sàng promote lên SDS/Architecture.**

**Cập nhật (17/07/2026):** thêm §2.4 Audit Ingestion Catalog — mọi nguồn vào chain là domain event, audit-service là writer duy nhất của `audit_record`; gom 4 `source_type` lệch catalog (`EXTERNAL_INSPECTION_REPORT`, `LEVEL2_INSPECTION_COMMISSIONED`, `STRUCTURING_REPORT`, `AML_RISK_CLEARED`); `CONTRACT_SIGNED` ingest qua `contract.signed` (payload + `signedContentHash`); endpoint `audit-hash` chuyển về audit-service (§4.4).

**Cập nhật (06/10/2026):** ingest `contract.document_generated` thành `CONTRACT_DOCUMENT_GENERATED`; record commit riêng `sourceContentHash` và `documentFileHash`. Final email được phát sau document READY, không coi PDF hash là content hash.

Hash Chain — **ĐÓNG SESSION HOÀN TOÀN**: 3 lớp gốc + lớp External Verifier (§2.3/§4.4) đều đã đóng, sẵn sàng đưa vào Architecture/SDS/TechnicalSpec chính thức.

**Bổ sung 24/11/2026 (D97, D98):** catalog thêm `milestone.buyer_received` và `CONTRACT_SETTLED`, sửa lý do `milestone.buyer_confirmed`; §4.6 — buyer/seller xem và kiểm chuỗi của hợp đồng mình, ADMIN xem và kiểm toàn bộ trên FE; lượt xem của ADMIN ghi vào chain (`AUDIT_VIEWED`, §2.4).

---

_Design session: 02/07/2026 · Bổ sung OpenTimestamps Anchor: 03/07/2026 · Cập nhật 08/07/2026 chiều (MỞ LẠI: External Verifier layer — 3 source_type mới §2.3, email anchor key fingerprint §4.1, self-service query §4.4, thu hẹp Known Limitation §6; generic hoá không cột cứng VICOFA) · Cập nhật 13/07/2026 (review §2.3/§4.4 end-to-end, đồng bộ source_type với bank-service §3.5 — đóng session hoàn toàn) · Cập nhật 17/07/2026 (§2.4 Audit Ingestion Catalog thống nhất transport + gom source_type lệch; audit-hash về audit-service) · Review pass 18/07/2026 (P0: record_hash canonical toàn field + commit prev_hash_subject; tách audit_anchor khỏi audit_record; subject_type/subject_id thay contractId sentinel) · Cập nhật 19/07/2026 (đợt 6 — 3 source_type attribution; review lần 3: `source_event_id` UNIQUE + causation/correlation trên audit_record — dedup domain event chặn nhân đôi lịch sử; anchor_request_outbox durable hoá OTS tầng 1, đúng bài Local Outbox) · Chưa code · **Sẵn sàng đưa vào Architecture/SDS/TechnicalSpec chính thức.**_
