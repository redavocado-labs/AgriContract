package com.agricontract.pdfsigning;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;

import java.io.IOException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * Checks a PDF the way a reader does for the platform signature: exactly one signature, its byte range covering the
 * whole file except the signature itself, a certification with DocMDP P=1 (no change allowed), and the CMS signature
 * valid over those bytes. A self-signed certificate is
 * valid for whoever made it, so the caller must also compare {@link Result#signerFingerprint()} with the platform's
 * registered fingerprint (hash-chain §4.7). Never throws on a damaged file: it is reported as not valid.
 */
public final class PdfSignatureVerifier {

    /**
     * @param valid             signature intact over the whole file
     * @param signerFingerprint SHA-256 of the signer certificate, {@code AB:CD:...}; null when unreadable
     * @param claimedSigningTime the signature's /M (platform-claimed, no timestamp authority); null when unreadable
     * @param problem           why {@code valid} is false; null when valid
     */
    public record Result(boolean valid, String signerFingerprint, Instant claimedSigningTime, String problem) {

        static Result invalid(String problem) {
            return new Result(false, null, null, problem);
        }
    }

    public Result verify(byte[] pdf) {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            List<PDSignature> signatures = document.getSignatureDictionaries();
            if (signatures.size() != 1) {
                return Result.invalid("expected exactly one signature, found " + signatures.size());
            }
            PDSignature signature = signatures.getFirst();
            int[] range = signature.getByteRange();
            if (range == null || range.length != 4 || range[0] != 0 || range[1] >= range[2]
                    || (long) range[2] + range[3] != pdf.length) {
                return Result.invalid("the signature does not cover the whole file");
            }
            String certification = certificationProblem(document, signature);
            if (certification != null) {
                return Result.invalid(certification);
            }
            CMSSignedData cms = cms(signature, pdf);
            Collection<SignerInformation> signers = cms.getSignerInfos().getSigners();
            if (signers.size() != 1) {
                return Result.invalid("expected one CMS signer, found " + signers.size());
            }
            SignerInformation signer = signers.iterator().next();
            @SuppressWarnings("unchecked")
            Collection<X509CertificateHolder> matches = cms.getCertificates().getMatches(signer.getSID());
            if (matches.isEmpty()) {
                return Result.invalid("the signer certificate is not in the signature");
            }
            X509CertificateHolder certificate = matches.iterator().next();
            String fingerprint = Fingerprints.sha256Colon(certificate.getEncoded());
            Instant signedAt = signature.getSignDate() == null ? null : signature.getSignDate().toInstant();
            if (!signer.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificate))) {
                return new Result(false, fingerprint, signedAt, "the signature does not match the signed bytes");
            }
            return new Result(true, fingerprint, signedAt, null);
        } catch (Exception e) {
            // A changed byte can break the file, the CMS blob or the digest check: all mean "not intact".
            return Result.invalid("unreadable or altered: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /**
     * The platform signature certifies the document with DocMDP P=1 (PdfSigner): the catalog's /Perms /DocMDP is this
     * signature and its transform allows no change. A signature without it would let a reader accept later edits.
     */
    private static String certificationProblem(PDDocument document, PDSignature signature) {
        COSDictionary perms = document.getDocumentCatalog().getCOSObject().getCOSDictionary(COSName.PERMS);
        COSDictionary docMdp = perms == null ? null : perms.getCOSDictionary(COSName.DOCMDP);
        if (docMdp != signature.getCOSObject()) {
            return "the signature is not a certification signature (no /Perms /DocMDP)";
        }
        if (!(signature.getCOSObject().getDictionaryObject(COSName.getPDFName("Reference")) instanceof COSArray refs)) {
            return "the certification signature has no DocMDP reference";
        }
        for (int i = 0; i < refs.size(); i++) {
            if (refs.getObject(i) instanceof COSDictionary reference
                    && COSName.DOCMDP.equals(reference.getCOSName(COSName.getPDFName("TransformMethod")))) {
                COSDictionary params = reference.getCOSDictionary(COSName.getPDFName("TransformParams"));
                int permission = params == null ? -1 : params.getInt(COSName.P, 2); // ISO 32000-1: P defaults to 2
                return permission == 1 ? null : "the certification allows changes (DocMDP P=" + permission + ")";
            }
        }
        return "the certification signature has no DocMDP reference";
    }

    /** /Contents is zero-padded to the reserved size; the CMS blob is only its first DER object. */
    static CMSSignedData cms(PDSignature signature, byte[] pdf) throws IOException, CMSException {
        try (ASN1InputStream in = new ASN1InputStream(signature.getContents(pdf))) {
            return new CMSSignedData(new CMSProcessableByteArray(signature.getSignedContent(pdf)),
                    ContentInfo.getInstance(in.readObject()));
        }
    }
}
