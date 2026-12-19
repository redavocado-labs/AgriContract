package com.agricontract.pdfsigning;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.ExternalSigningSupport;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.SignatureOptions;
import org.bouncycastle.asn1.ASN1EncodableVector;
import org.bouncycastle.asn1.DERSet;
import org.bouncycastle.asn1.cms.Attribute;
import org.bouncycastle.asn1.cms.AttributeTable;
import org.bouncycastle.asn1.cms.CMSAttributes;
import org.bouncycastle.asn1.ess.ESSCertIDv2;
import org.bouncycastle.asn1.ess.SigningCertificateV2;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.IssuerSerial;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.DefaultSignedAttributeTableGenerator;
import org.bouncycastle.cms.SignerInfoGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Hashtable;
import java.util.Map;
import java.util.TimeZone;

/**
 * Signs a finished PDF with the platform key (contract-document §5b, hash-chain §4.7, D154): PAdES-B-B
 * ({@code ETSI.CAdES.detached}), an invisible signature that certifies the document with DocMDP P=1, so any later
 * change, even a form fill or annotation, makes Adobe/Foxit report the signature as broken. Call it last, after
 * rendering, and hash and store the bytes it returns (documentFileHash is over the signed bytes).
 *
 * <p>No timestamp authority: the signing time is the platform's own claim (/M from {@code clock}), a known
 * limitation of Phase 2. Thread-safe; one instance per service is enough.
 */
public final class PdfSigner {

    private static final COSName ETSI_CADES_DETACHED = COSName.getPDFName("ETSI.CAdES.detached");
    private static final TimeZone VIETNAM = TimeZone.getTimeZone("Asia/Ho_Chi_Minh");
    /** Bytes reserved for the CMS blob: an RSA-4096 signature with a short chain needs well under half of it. */
    private static final int SIGNATURE_SIZE = 16_384;
    private static final int NO_CHANGES_ALLOWED = 1;

    private final DocumentSigningKey key;
    private final Clock clock;

    public PdfSigner(DocumentSigningKey key, Clock clock) {
        this.key = key;
        this.clock = clock;
    }

    /**
     * @return the PDF with the platform signature appended as an incremental update: the original bytes are kept
     *         unchanged at the start of the result
     * @throws IllegalArgumentException when {@code pdf} is not a PDF or is already signed (a certification signature
     *         must be the first one)
     */
    public byte[] sign(byte[] pdf) {
        try (PDDocument document = load(pdf)) {
            if (!document.getSignatureDictionaries().isEmpty()) {
                throw new IllegalArgumentException("The PDF is already signed; the platform signature must be first");
            }
            PDSignature signature = new PDSignature();
            signature.setFilter(PDSignature.FILTER_ADOBE_PPKLITE);
            signature.setSubFilter(ETSI_CADES_DETACHED);
            signature.setName(key.commonName());
            signature.setSignDate(signDate());
            certify(document, signature);

            ByteArrayOutputStream out = new ByteArrayOutputStream(pdf.length + SIGNATURE_SIZE * 2 + 4096);
            try (SignatureOptions options = new SignatureOptions()) {
                options.setPreferredSignatureSize(SIGNATURE_SIZE);
                document.addSignature(signature, options);
                ExternalSigningSupport external = document.saveIncrementalForExternalSigning(out);
                external.setSignature(cms(external.getContent()));
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot sign the PDF", e);
        }
    }

    private static PDDocument load(byte[] pdf) {
        try {
            return Loader.loadPDF(pdf);
        } catch (IOException e) {
            throw new IllegalArgumentException("Not a readable PDF", e);
        }
    }

    private Calendar signDate() {
        Calendar calendar = new GregorianCalendar(VIETNAM);
        calendar.setTimeInMillis(clock.millis());
        return calendar;
    }

    /** DocMDP transform (ISO 32000-1 §12.8.2.2) and the catalog /Perms entry that make this a certification. */
    private static void certify(PDDocument document, PDSignature signature) {
        COSDictionary transformParams = new COSDictionary();
        transformParams.setItem(COSName.TYPE, COSName.getPDFName("TransformParams"));
        transformParams.setInt(COSName.P, NO_CHANGES_ALLOWED);
        transformParams.setName(COSName.V, "1.2");
        transformParams.setNeedToBeUpdated(true);

        COSDictionary reference = new COSDictionary();
        reference.setItem(COSName.TYPE, COSName.getPDFName("SigRef"));
        reference.setItem(COSName.getPDFName("TransformMethod"), COSName.DOCMDP);
        reference.setItem(COSName.getPDFName("TransformParams"), transformParams);
        reference.setNeedToBeUpdated(true);

        COSArray references = new COSArray();
        references.add(reference);
        references.setNeedToBeUpdated(true);
        signature.getCOSObject().setItem(COSName.getPDFName("Reference"), references);

        COSDictionary catalog = document.getDocumentCatalog().getCOSObject();
        COSDictionary perms = new COSDictionary();
        perms.setItem(COSName.DOCMDP, signature);
        perms.setNeedToBeUpdated(true);
        catalog.setItem(COSName.PERMS, perms);
        catalog.setNeedToBeUpdated(true);
    }

    /** Detached CAdES over the byte ranges: signing-certificate-v2 in, CMS signing-time out (PAdES uses /M). */
    private byte[] cms(InputStream content) throws IOException {
        try {
            X509Certificate certificate = key.certificate();
            X509CertificateHolder holder = new JcaX509CertificateHolder(certificate);
            ESSCertIDv2 certId = new ESSCertIDv2(Fingerprints.sha256(certificate.getEncoded()),
                    new IssuerSerial(new GeneralNames(new GeneralName(holder.getIssuer())), holder.getSerialNumber()));
            ASN1EncodableVector attributes = new ASN1EncodableVector();
            attributes.add(new Attribute(PKCSObjectIdentifiers.id_aa_signingCertificateV2,
                    new DERSet(new SigningCertificateV2(new ESSCertIDv2[]{certId}))));

            SignerInfoGenerator signerInfo = new JcaSignerInfoGeneratorBuilder(
                    new JcaDigestCalculatorProviderBuilder().build())
                    .setSignedAttributeGenerator(new PadesSignedAttributes(new AttributeTable(attributes)))
                    .build(new JcaContentSignerBuilder(key.signatureAlgorithm()).build(key.privateKey()), certificate);

            CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
            generator.addSignerInfoGenerator(signerInfo);
            generator.addCertificates(new JcaCertStore(key.chain()));
            return generator.generate(new CMSProcessableByteArray(content.readAllBytes()), false).getEncoded();
        } catch (GeneralSecurityException | OperatorCreationException | CMSException e) {
            throw new IllegalStateException("Cannot build the PDF signature", e);
        }
    }

    /** PAdES baseline forbids the CMS signing-time attribute; the claimed time is the signature dictionary's /M. */
    private static final class PadesSignedAttributes extends DefaultSignedAttributeTableGenerator {

        PadesSignedAttributes(AttributeTable attributes) {
            super(attributes);
        }

        @Override
        @SuppressWarnings({"rawtypes", "unchecked"})
        protected Hashtable createStandardAttributeTable(Map parameters) {
            Hashtable table = super.createStandardAttributeTable(parameters);
            table.remove(CMSAttributes.signingTime);
            return table;
        }
    }
}
