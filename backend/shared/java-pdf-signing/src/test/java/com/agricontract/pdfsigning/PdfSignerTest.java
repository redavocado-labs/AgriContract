package com.agricontract.pdfsigning;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdfwriter.compress.CompressParameters;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.bouncycastle.asn1.cms.CMSAttributes;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfSignerTest {

    static final Instant NOW = Instant.parse("2026-12-20T03:15:30Z");
    static final String AMOUNT = "Tien dot 1: 150000000 VND";

    @TempDir
    Path dir;
    DocumentSigningKey key;
    PdfSigner signer;
    final PdfSignatureVerifier verifier = new PdfSignatureVerifier();

    @BeforeEach
    void setUp() throws Exception {
        key = DocumentSigningKey.load(TestKeys.rsa(dir).toString(), TestKeys.PASSWORD);
        signer = new PdfSigner(key, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void signedPdfVerifiesWithThePlatformFingerprintAndClaimedTime() throws Exception {
        byte[] signed = signer.sign(contract());

        PdfSignatureVerifier.Result result = verifier.verify(signed);

        assertThat(result.problem()).isNull();
        assertThat(result.valid()).isTrue();
        assertThat(result.signerFingerprint()).isEqualTo(key.fingerprint());
        assertThat(result.claimedSigningTime()).isEqualTo(NOW);
    }

    @Test
    void signatureIsAnIncrementalUpdateThatKeepsTheRenderedBytes() throws Exception {
        byte[] original = contract();

        byte[] signed = signer.sign(original);

        assertThat(Arrays.copyOf(signed, original.length)).isEqualTo(original);
    }

    /** Renderers (openhtmltopdf, #235) save with object and xref streams by default, unlike the fixture. */
    @Test
    void aPdfWithObjectStreamsSignsAndVerifies() throws Exception {
        byte[] compressed;
        try (PDDocument document = Loader.loadPDF(contract())) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out, CompressParameters.DEFAULT_COMPRESSION);
            compressed = out.toByteArray();
        }
        assertThat(new String(compressed, StandardCharsets.ISO_8859_1)).contains("/ObjStm");

        byte[] signed = signer.sign(compressed);

        assertThat(verifier.verify(signed).valid()).isTrue();
        assertThat(Arrays.copyOf(signed, compressed.length)).isEqualTo(compressed);
        byte[] altered = signed.clone();
        altered[compressed.length / 2] ^= 0x01;
        assertThat(verifier.verify(altered).valid()).isFalse();
    }

    @Test
    void ecKeysSignToo() throws Exception {
        DocumentSigningKey ec = DocumentSigningKey.load(TestKeys.ec(dir).toString(), TestKeys.PASSWORD);

        byte[] signed = new PdfSigner(ec, Clock.fixed(NOW, ZoneOffset.UTC)).sign(contract());

        assertThat(verifier.verify(signed).valid()).isTrue();
        assertThat(verifier.verify(signed).signerFingerprint()).isEqualTo(ec.fingerprint());
    }

    @Test
    void changingOneDigitOfTheAmountBreaksTheSignature() throws Exception {
        byte[] signed = signer.sign(contract());
        int at = indexOf(signed, AMOUNT.getBytes(StandardCharsets.US_ASCII)) + "Tien dot 1: ".length();
        assertThat(signed[at]).isEqualTo((byte) '1');

        signed[at] = '9';

        PdfSignatureVerifier.Result result = verifier.verify(signed);
        assertThat(result.valid()).isFalse();
        assertThat(result.problem()).isNotNull();
    }

    @Test
    void flippingAnyByteOfTheSignedRangeBreaksTheSignature() throws Exception {
        byte[] signed = signer.sign(contract());
        int[] range = signatureOf(signed).getByteRange();

        for (int at : new int[]{0, range[1] / 2, range[1] - 1, range[2], range[2] + range[3] / 2,
                signed.length - 1}) {
            byte[] altered = signed.clone();
            altered[at] ^= 0x01;
            assertThat(verifier.verify(altered).valid()).as("byte %d flipped", at).isFalse();
        }
    }

    @Test
    void anUpdateAppendedAfterSigningIsNotCoveredByTheSignature() throws Exception {
        byte[] signed = signer.sign(contract());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = Loader.loadPDF(signed)) {
            document.getDocumentInformation().setTitle("Hop dong da sua");
            document.getDocumentInformation().getCOSObject().setNeedToBeUpdated(true);
            document.saveIncremental(out);
        }

        PdfSignatureVerifier.Result result = verifier.verify(out.toByteArray());

        assertThat(result.valid()).isFalse();
        assertThat(result.problem()).contains("does not cover the whole file");
    }

    @Test
    void anotherCertificateIsValidButHasAnotherFingerprint() throws Exception {
        DocumentSigningKey forged = DocumentSigningKey.load(TestKeys.rsa(dir).toString(), TestKeys.PASSWORD);

        byte[] signed = new PdfSigner(forged, Clock.systemUTC()).sign(contract());

        assertThat(verifier.verify(signed).valid()).isTrue();
        assertThat(verifier.verify(signed).signerFingerprint()).isNotEqualTo(key.fingerprint());
    }

    @Test
    void isPadesBaselineCertificationWithNoChangesAllowed() throws Exception {
        byte[] signed = signer.sign(contract());

        try (PDDocument document = Loader.loadPDF(signed)) {
            PDSignature signature = document.getSignatureDictionaries().getFirst();
            assertThat(signature.getFilter()).isEqualTo("Adobe.PPKLite");
            assertThat(signature.getSubFilter()).isEqualTo("ETSI.CAdES.detached");

            COSDictionary perms = document.getDocumentCatalog().getCOSObject().getCOSDictionary(COSName.PERMS);
            assertThat(perms.getCOSDictionary(COSName.DOCMDP)).isSameAs(signature.getCOSObject());
            COSArray references = (COSArray) signature.getCOSObject().getDictionaryObject(COSName.getPDFName("Reference"));
            COSDictionary reference = (COSDictionary) references.getObject(0);
            assertThat(reference.getCOSName(COSName.getPDFName("TransformMethod"))).isEqualTo(COSName.DOCMDP);
            COSDictionary params = reference.getCOSDictionary(COSName.getPDFName("TransformParams"));
            assertThat(params.getInt(COSName.P)).isEqualTo(1);

            CMSSignedData cms = PdfSignatureVerifier.cms(signature, signed);
            SignerInformation info = cms.getSignerInfos().getSigners().iterator().next();
            assertThat(info.getSignedAttributes().get(PKCSObjectIdentifiers.id_aa_signingCertificateV2)).isNotNull();
            assertThat(info.getSignedAttributes().get(CMSAttributes.signingTime)).isNull();
            // The page itself carries no visible signature widget.
            assertThat(document.getSignatureFields().getFirst().getWidgets().getFirst().getRectangle().getWidth())
                    .isZero();
        }
    }

    @Test
    void anAlreadySignedPdfIsRefused() {
        byte[] signed = signer.sign(contract());

        assertThatThrownBy(() -> signer.sign(signed)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already signed");
    }

    @Test
    void bytesThatAreNotAPdfAreRefused() {
        assertThatThrownBy(() -> signer.sign("not a pdf".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anApprovalSignatureWithoutCertificationIsNotValid() throws Exception {
        byte[] signed = otherSignature(contract(), null);

        PdfSignatureVerifier.Result result = verifier.verify(signed);

        assertThat(result.valid()).isFalse();
        assertThat(result.problem()).contains("not a certification signature");
    }

    @Test
    void aCertificationThatAllowsFormFillingIsNotValid() throws Exception {
        byte[] signed = otherSignature(contract(), 2);

        PdfSignatureVerifier.Result result = verifier.verify(signed);

        assertThat(result.valid()).isFalse();
        assertThat(result.problem()).contains("DocMDP P=2");
    }

    /** A correct CMS signature by the platform key, but no certification, or one with the given P. */
    byte[] otherSignature(byte[] pdf, Integer permission) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDSignature signature = new PDSignature();
            signature.setFilter(PDSignature.FILTER_ADOBE_PPKLITE);
            signature.setSubFilter(COSName.getPDFName("ETSI.CAdES.detached"));
            signature.setSignDate(java.util.Calendar.getInstance());
            if (permission != null) {
                COSDictionary params = new COSDictionary();
                params.setInt(COSName.P, permission);
                params.setName(COSName.V, "1.2");
                COSDictionary reference = new COSDictionary();
                reference.setItem(COSName.getPDFName("TransformMethod"), COSName.DOCMDP);
                reference.setItem(COSName.getPDFName("TransformParams"), params);
                COSArray references = new COSArray();
                references.add(reference);
                signature.getCOSObject().setItem(COSName.getPDFName("Reference"), references);
                COSDictionary perms = new COSDictionary();
                perms.setItem(COSName.DOCMDP, signature);
                document.getDocumentCatalog().getCOSObject().setItem(COSName.PERMS, perms);
                document.getDocumentCatalog().getCOSObject().setNeedToBeUpdated(true);
            }
            document.addSignature(signature, content -> {
                try {
                    var generator = new org.bouncycastle.cms.CMSSignedDataGenerator();
                    generator.addSignerInfoGenerator(new org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder(
                            new org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder().build())
                            .build(new org.bouncycastle.operator.jcajce.JcaContentSignerBuilder(
                                    key.signatureAlgorithm()).build(key.privateKey()), key.certificate()));
                    generator.addCertificates(new org.bouncycastle.cert.jcajce.JcaCertStore(key.chain()));
                    return generator.generate(new org.bouncycastle.cms.CMSProcessableByteArray(
                            content.readAllBytes()), false).getEncoded();
                } catch (Exception e) {
                    throw new java.io.IOException(e);
                }
            });
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.saveIncremental(out);
            return out.toByteArray();
        }
    }

    @Test
    void anUnsignedPdfIsNotValid() {
        assertThat(verifier.verify(contract()).valid()).isFalse();
    }

    /** One page with readable, uncompressed text, so a test can find and change a digit. */
    static byte[] contract() {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page,
                    PDPageContentStream.AppendMode.OVERWRITE, false)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(72, 700);
                content.showText(AMOUNT);
                content.endText();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out, CompressParameters.NO_COMPRESSION);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static PDSignature signatureOf(byte[] pdf) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return document.getSignatureDictionaries().getFirst();
        }
    }

    static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        throw new AssertionError("not found");
    }
}
