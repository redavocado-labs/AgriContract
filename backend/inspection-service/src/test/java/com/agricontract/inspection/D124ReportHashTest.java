package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import com.agricontract.inspection.domain.model.*;
import com.agricontract.inspection.domain.service.InspectionHashes;
import com.agricontract.inspection.infrastructure.hashing.JcsCanonicalizer;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import org.junit.jupiter.api.Test;

class D124ReportHashTest {
    private final JcsCanonicalizer canonicalizer = new JcsCanonicalizer();
    private final InspectionHashes hashes = new InspectionHashes(canonicalizer);
    private static final String REPORT="6f1d2c3b-4a5e-4f60-8a71-0b2c3d4e5f60";
    private static final String CONTRACT="1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d";
    private static final String MILESTONE="2b3c4d5e-6f70-4b8c-9dae-1f2a3b4c5d6e";
    private static final String OPERATOR="3c4d5e6f-7081-4c9d-8ebf-2a3b4c5d6e7f";
    private ReportCommitment report(String org,String operator) {
        return new ReportCommitment(REPORT,CONTRACT,MILESTONE,InspectionTier.LEVEL_2,"a".repeat(64),"b".repeat(64),
                "2026-11-30T03:15:00.123456Z",new ReportCommitment.ExternalIdentity(org,operator));
    }
    @Test void officialAsciiVectorMatchesExactCanonicalBytesAndHash() {
        var report=report("Vinacontrol",OPERATOR);
        String expected="{\"actorOrSourceIdentity\":{\"confirmedByOperatorId\":\""+OPERATOR+"\",\"org\":\"Vinacontrol\"},\"contractId\":\""+CONTRACT
                +"\",\"milestoneId\":\""+MILESTONE+"\",\"reportFileHash\":\""+"a".repeat(64)+"\",\"reportId\":\""+REPORT
                +"\",\"resultHash\":\""+"b".repeat(64)+"\",\"sourceTimestamp\":\"2026-11-30T03:15:00.123456Z\",\"tier\":\"LEVEL_2\"}";
        assertThat(canonicalizer.canonicalize(report)).isEqualTo(expected.getBytes(StandardCharsets.UTF_8));
        assertThat(hashes.calculateReportHash(report)).isEqualTo("3eb65aa378a7f889e1756014916645f5c5204d02957c815c11118e6cb80d758c");
    }
    @Test void officialVietnameseQuotedVectorMatchesWithoutStringifyingIdentity() {
        var report=report("Công ty CP Giám định \"Cafecontrol\"",OPERATOR);
        assertThat(hashes.calculateReportHash(report)).isEqualTo("9c4a4c5cf2dbb1ff46f6e1992381a579fcf5d40c5af4623bd9a1a406922decc0");
        assertThat(new String(canonicalizer.canonicalize(report),StandardCharsets.UTF_8)).contains("\"org\":\"Công ty CP Giám định \\\"Cafecontrol\\\"\"");
    }
    @Test void exactCommissionUnicodeCaseWhitespaceAndOperatorAreCommitted() {
        String org="Công ty CP Giám định \"Cafecontrol\"";
        String hash=hashes.calculateReportHash(report(org,OPERATOR));
        for(String changed:new String[]{Normalizer.normalize(org,Normalizer.Form.NFD),org.toLowerCase(java.util.Locale.ROOT)," "+org,org+" "})
            assertThat(hashes.calculateReportHash(report(changed,OPERATOR))).isNotEqualTo(hash);
        assertThat(hashes.calculateReportHash(report(org,"4c4d5e6f-7081-4c9d-8ebf-2a3b4c5d6e7f"))).isNotEqualTo(hash);
        assertThat(hashes.calculateReportHash(report(org,OPERATOR))).isEqualTo(hash);
    }
    @Test void identityObjectKeyOrderDoesNotChangeCanonicalBytes() {
        String canonical=new String(canonicalizer.canonicalize(report("Vinacontrol",OPERATOR)),StandardCharsets.UTF_8);
        String reordered=canonical.replace("{\"confirmedByOperatorId\":\""+OPERATOR+"\",\"org\":\"Vinacontrol\"}",
                "{\"org\":\"Vinacontrol\",\"confirmedByOperatorId\":\""+OPERATOR+"\"}");
        assertThat(canonicalizer.canonicalizeJson(reordered)).isEqualTo(canonical.getBytes(StandardCharsets.UTF_8));
    }
    @Test void tiersCannotUseEachOthersIdentityTypes() {
        assertThatThrownBy(() -> new ReportCommitment(REPORT,CONTRACT,MILESTONE,InspectionTier.LEVEL_2,"a".repeat(64),"b".repeat(64),
                "2026-11-30T03:15:00.123456Z",OPERATOR)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReportCommitment(REPORT,CONTRACT,MILESTONE,InspectionTier.LEVEL_1_5,"a".repeat(64),"b".repeat(64),
                "2026-11-30T03:15:00.123Z",new ReportCommitment.ExternalIdentity("Vinacontrol",OPERATOR))).isInstanceOf(IllegalArgumentException.class);
    }
}
