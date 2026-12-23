package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.domain.repository.ContractSummary;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** exportMyContracts as RFC 4180 CSV, UTF-8 with a BOM so Excel reads the Vietnamese text. */
final class ContractCsv {

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String HEADER = "contract_id,created_at,status,my_role,product_name,buyer,seller,quantity,"
            + "quantity_unit,unit_price,currency,delivery_deadline\r\n";

    private ContractCsv() {
    }

    static byte[] of(String participantId, List<ContractSummary> contracts) {
        StringBuilder csv = new StringBuilder("\uFEFF").append(HEADER);
        for (ContractSummary c : contracts) {
            csv.append(row(c.contractId(),
                    DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(c.createdAt().atZone(VIETNAM)),
                    c.status().name(),
                    participantId.equals(c.buyerId()) ? "BUYER" : "SELLER",
                    text(c.productName()), text(c.buyerOrgName()), text(c.sellerOrgName()),
                    c.quantity().stripTrailingZeros().toPlainString(), text(c.quantityUnit()),
                    c.agreedPrice().setScale(2).toPlainString(), c.currency(), c.deliveryDeadline().toString()));
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String row(String... cells) {
        return Arrays.stream(cells).map(ContractCsv::quoted).collect(Collectors.joining(",", "", "\r\n"));
    }

    private static String quoted(String cell) {
        return cell.matches("(?s).*[\",\r\n].*") ? '"' + cell.replace("\"", "\"\"") + '"' : cell;
    }

    /**
     * Names are typed by the other party. A spreadsheet runs a cell that starts with one of these as a formula, so an
     * apostrophe in front keeps it text.
     */
    private static String text(String value) {
        return !value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
    }
}
