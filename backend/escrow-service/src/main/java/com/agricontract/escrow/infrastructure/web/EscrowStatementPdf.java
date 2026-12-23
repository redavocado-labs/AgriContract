package com.agricontract.escrow.infrastructure.web;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.dto.StatementLine;
import com.agricontract.escrow.application.dto.StatementLine.Direction;
import com.agricontract.pdfsigning.PdfSigner;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The statement as a readable PDF (bank-service design §5b.2): the rows and columns of the CSV with Vietnamese labels,
 * the IN and OUT totals, signed with the platform key so an edit after the download shows (D141).
 */
@Component
@RequiredArgsConstructor
public class EscrowStatementPdf {

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(VIETNAM);

    private static final Map<String, String> ENTRY_TYPES = Map.of(
            "LOCK_BUYER_DEPOSIT", "Khoá cọc bên mua",
            "LOCK_SELLER_DEPOSIT", "Khoá cọc bên bán",
            "LOCK_MILESTONE", "Khoá tiền đợt giao",
            "RELEASE_TO_SELLER", "Trả cho bên bán",
            "REFUND_TO_BUYER", "Hoàn cho bên mua",
            "DEPOSIT_FORFEITURE", "Khấu trừ cọc",
            "CONTRACTUAL_PENALTY", "Phạt vi phạm",
            "DAMAGES_COMPENSATION", "Bồi thường thiệt hại");
    private static final Map<String, String> FUNDS = Map.of(
            "BUYER_DEPOSIT", "Cọc bên mua",
            "SELLER_DEPOSIT", "Cọc bên bán",
            "MILESTONE_PAYMENT", "Tiền đợt giao");
    private static final Map<Direction, String> DIRECTIONS = Map.of(
            Direction.LOCKED, "Khoá", Direction.IN, "Vào", Direction.OUT, "Ra");

    private static final String[] HEADERS = {"Thời gian", "Mã hợp đồng", "Mã đợt giao", "Loại bút toán", "Quỹ",
            "Chiều", "Số tiền (VND)", "Mã quyết định chế tài"};
    private static final float[] WIDTHS = {90, 108, 108, 108, 76, 38, 110, 108};
    private static final int AMOUNT = 6;

    private static final PDRectangle LANDSCAPE =
            new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
    private static final float MARGIN = 48;
    private static final float TEXT = 8;
    private static final float LINE = 10;
    private static final float ROW = 2 * LINE + 4;
    private static final int UUID_BREAK = 19;

    private final PdfSigner signer;

    public byte[] render(UUID participantId, Instant from, Instant to, List<StatementLine> lines) {
        try (PDDocument document = new PDDocument()) {
            Sheet sheet = new Sheet(document, font(document, "Regular"), font(document, "Bold"));
            sheet.heading(participantId, from, to);
            for (StatementLine line : lines) {
                sheet.row(line);
            }
            sheet.totals(total(lines, Direction.IN), total(lines, Direction.OUT));
            sheet.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return signer.sign(out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot render the statement PDF", e);
        }
    }

    private static PDFont font(PDDocument document, String style) throws IOException {
        try (InputStream in = EscrowStatementPdf.class.getResourceAsStream("/fonts/LiberationSans-" + style + ".ttf")) {
            return PDType0Font.load(document, in);
        }
    }

    private static BigDecimal total(List<StatementLine> lines, Direction direction) {
        return lines.stream().filter(line -> line.direction() == direction).map(line -> line.entry().amount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 50.000.000,00 */
    private static String money(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols();
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.00", symbols).format(amount.setScale(2, RoundingMode.HALF_UP));
    }

    /** Writes top to bottom and starts a new page, with the column headers again, when the next row does not fit. */
    private static final class Sheet {

        private final PDDocument document;
        private final PDFont regular;
        private final PDFont bold;
        private final List<PDPage> pages = new ArrayList<>();
        private PDPageContentStream content;
        private float y;

        Sheet(PDDocument document, PDFont regular, PDFont bold) throws IOException {
            this.document = document;
            this.regular = regular;
            this.bold = bold;
            newPage();
        }

        void heading(UUID participantId, Instant from, Instant to) throws IOException {
            write(bold, 15, MARGIN, y, "SAO KÊ KÝ QUỸ AGRICONTRACT");
            y -= 18;
            write(regular, 9, MARGIN, y, "Mã tài khoản: " + participantId);
            y -= 13;
            write(regular, 9, MARGIN, y, "Từ " + TIME.format(from) + " đến trước " + TIME.format(to) + " (giờ Việt Nam)");
            y -= 13;
            write(regular, 9, MARGIN, y, "Số liệu theo sổ cái ký quỹ. Sao kê này không thay thế hoá đơn.");
            y -= 20;
            columnHeaders();
        }

        void row(StatementLine line) throws IOException {
            if (y - ROW < MARGIN) {
                newPage();
                columnHeaders();
            }
            StatementLedgerEntry entry = line.entry();
            String[][] cells = {
                    {TIME.format(entry.createdAt())},
                    id(entry.contractId()),
                    id(entry.milestoneId()),
                    {ENTRY_TYPES.getOrDefault(entry.entryType(), entry.entryType())},
                    {FUNDS.getOrDefault(entry.fundType(), entry.fundType())},
                    {DIRECTIONS.get(line.direction())},
                    {money(entry.amount())},
                    id(entry.remedyDecisionId())};
            float x = MARGIN;
            for (int column = 0; column < cells.length; column++) {
                for (int i = 0; i < cells[column].length; i++) {
                    cell(regular, column, x, y - i * LINE, cells[column][i]);
                }
                x += WIDTHS[column];
            }
            y -= ROW;
            rule();
        }

        void totals(BigDecimal in, BigDecimal out) throws IOException {
            if (y - 2 * LINE < MARGIN) {
                newPage();
            }
            y -= 4;
            write(bold, 10, MARGIN, y, "Tổng vào: " + money(in) + " VND");
            y -= 14;
            write(bold, 10, MARGIN, y, "Tổng ra: " + money(out) + " VND");
        }

        void finish() throws IOException {
            content.close();
            for (int i = 0; i < pages.size(); i++) {
                content = new PDPageContentStream(document, pages.get(i), PDPageContentStream.AppendMode.APPEND, true);
                write(regular, TEXT, MARGIN, MARGIN / 2, "Trang " + (i + 1) + "/" + pages.size());
                content.close();
            }
        }

        private void newPage() throws IOException {
            if (content != null) {
                content.close();
            }
            PDPage page = new PDPage(LANDSCAPE);
            document.addPage(page);
            pages.add(page);
            content = new PDPageContentStream(document, page);
            y = LANDSCAPE.getHeight() - MARGIN;
        }

        private void columnHeaders() throws IOException {
            float x = MARGIN;
            for (int column = 0; column < HEADERS.length; column++) {
                cell(bold, column, x, y, HEADERS[column]);
                x += WIDTHS[column];
            }
            y -= LINE + 4;
            rule();
        }

        /** Line above the text that starts at y. */
        private void rule() throws IOException {
            content.setLineWidth(0.4f);
            content.moveTo(MARGIN, y + LINE);
            content.lineTo(LANDSCAPE.getWidth() - MARGIN, y + LINE);
            content.stroke();
        }

        private void cell(PDFont font, int column, float x, float baseline, String text) throws IOException {
            float left = column == AMOUNT ? x + WIDTHS[column] - 10 - width(font, text) : x;
            write(font, TEXT, left, baseline, text);
        }

        private static float width(PDFont font, String text) throws IOException {
            return font.getStringWidth(text) / 1000 * TEXT;
        }

        private void write(PDFont font, float size, float x, float baseline, String text) throws IOException {
            content.beginText();
            content.setFont(font, size);
            content.newLineAtOffset(x, baseline);
            content.showText(text);
            content.endText();
        }

        /** A UUID on two lines, so the three id columns fit a page at a readable size. */
        private static String[] id(UUID id) {
            if (id == null) {
                return new String[]{"-"};
            }
            String text = id.toString();
            return new String[]{text.substring(0, UUID_BREAK), text.substring(UUID_BREAK)};
        }
    }
}
