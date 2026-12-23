package com.agricontract.escrow.infrastructure.web;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.dto.StatementLine;
import com.agricontract.escrow.application.dto.StatementLine.Direction;
import com.agricontract.escrow.infrastructure.TestSigningKeyInitializer;
import com.agricontract.escrow.infrastructure.TestSigningKeystore;
import com.agricontract.pdfsigning.DocumentSigningKey;
import com.agricontract.pdfsigning.PdfSignatureVerifier;
import com.agricontract.pdfsigning.PdfSigner;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EscrowStatementPdfTest {

    private static final UUID CALLER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID CONTRACT = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID REMEDY = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final Instant FROM = Instant.parse("2026-11-30T17:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-31T17:00:00Z");

    private final DocumentSigningKey key =
            DocumentSigningKey.load(TestSigningKeyInitializer.KEYSTORE.toString(), TestSigningKeystore.PASSWORD);
    private final EscrowStatementPdf pdf = new EscrowStatementPdf(new PdfSigner(key, Clock.systemUTC()));

    @Test
    void showsTheRowsWithDiacriticsTheTotalsAndAnEmbeddedFont() throws Exception {
        byte[] file = pdf.render(CALLER, FROM, TO, List.of(
                line("LOCK_BUYER_DEPOSIT", Direction.LOCKED, "50000000", null),
                line("DEPOSIT_FORFEITURE", Direction.OUT, "50000000", REMEDY),
                line("DAMAGES_COMPENSATION", Direction.OUT, "1234567.8", REMEDY),
                line("REFUND_TO_BUYER", Direction.IN, "300", null)));

        assertThat(text(file)).contains("SAO KÊ KÝ QUỸ", "Mã tài khoản: " + CALLER,
                "Từ 01/12/2026 00:00:00 đến trước 01/01/2027 00:00:00",
                "10/12/2026 10:00:00", "11111111-2222-3333-", "4444-555555555555", "66666666-7777-8888-",
                "Khoá cọc bên mua", "Khấu trừ cọc", "Bồi thường thiệt hại", "Hoàn cho bên mua", "Cọc bên mua",
                "Khoá 50.000.000,00", "Ra 50.000.000,00", "Ra 1.234.567,80", "Vào 300,00",
                "Tổng vào: 300,00 VND", "Tổng ra: 51.234.567,80 VND", "Trang 1/1");
        try (PDDocument document = Loader.loadPDF(file)) {
            for (PDPage page : document.getPages()) {
                for (COSName name : page.getResources().getFontNames()) {
                    assertThat(page.getResources().getFont(name).isEmbedded()).isTrue();
                }
            }
        }
    }

    @Test
    void isSignedWithThePlatformKeyAndAnEditShows() {
        byte[] file = pdf.render(CALLER, FROM, TO, List.of(line("LOCK_BUYER_DEPOSIT", Direction.LOCKED, "1", null)));

        PdfSignatureVerifier.Result signature = new PdfSignatureVerifier().verify(file);
        assertThat(signature.problem()).isNull();
        assertThat(signature.signerFingerprint()).isEqualTo(key.fingerprint());

        byte[] edited = file.clone();
        edited[file.length / 4] ^= 1;
        assertThat(new PdfSignatureVerifier().verify(edited).valid()).isFalse();
    }

    @Test
    void aLongStatementContinuesOnNewPagesWithoutLosingARow() throws Exception {
        List<StatementLine> lines = new ArrayList<>();
        for (int i = 1; i <= 60; i++) {
            lines.add(line("LOCK_MILESTONE", Direction.LOCKED, "1000" + String.format("%02d", i), null));
        }

        String text = text(pdf.render(CALLER, FROM, TO, lines));

        for (int i = 1; i <= 60; i++) {
            assertThat(text).contains("100.0" + String.format("%02d", i) + ",00");
        }
        assertThat(text).contains("Trang 1/4", "Trang 4/4");
        assertThat(text.split("Loại bút toán", -1)).hasSize(5);
    }

    @Test
    void anEmptyStatementHasZeroTotals() throws Exception {
        assertThat(text(pdf.render(CALLER, FROM, TO, List.of()))).contains("Tổng vào: 0,00 VND", "Tổng ra: 0,00 VND");
    }

    private static String text(byte[] file) throws Exception {
        try (PDDocument document = Loader.loadPDF(file)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }

    private static StatementLine line(String type, Direction direction, String amount, UUID remedy) {
        return new StatementLine(new StatementLedgerEntry(UUID.randomUUID(), Instant.parse("2026-12-10T03:00:00Z"),
                CONTRACT, null, CALLER, type, "BUYER_DEPOSIT", new BigDecimal(amount), remedy), direction);
    }
}
