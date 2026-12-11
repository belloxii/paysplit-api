package com.paysplit.api.wallet;

import com.paysplit.api.user.AppUserRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.ZoneId;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WalletStatementService {
    private final AppUserRepository users;
    private final WalletAccountRepository accounts;
    private final WalletLedgerEntryRepository ledger;
    public WalletStatementService(AppUserRepository users, WalletAccountRepository accounts,
            WalletLedgerEntryRepository ledger) {
        this.users = users; this.accounts = accounts; this.ledger = ledger;
    }

    @Transactional(readOnly = true)
    public String csv(String email, LocalDate from, LocalDate to) {
        validateRange(from, to);
        UUID userId = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getId();
        Map<UUID, String> walletNames = accounts.findAllByUserIdOrderByCreatedAtAsc(userId).stream()
                .collect(Collectors.toMap(WalletAccountEntity::getId, WalletAccountEntity::getName));
        var rows = ledger.findAllByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                userId, from.atStartOfDay(ZoneOffset.UTC).toInstant(),
                to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
        StringBuilder csv = new StringBuilder("Date,Wallet,Entry Type,Amount NGN,Reference Type,Reference,Description\n");
        for (WalletLedgerEntryEntity row : rows) {
            csv.append(escape(row.getCreatedAt().toString())).append(',')
                    .append(escape(walletNames.getOrDefault(row.getWalletAccountId(), "Wallet"))).append(',')
                    .append(escape(row.getEntryType())).append(',')
                    .append(BigDecimal.valueOf(row.getAmountMinor(), 2).toPlainString()).append(',')
                    .append(escape(row.getReferenceType())).append(',')
                    .append(escape(row.getReferenceId().toString())).append(',')
                    .append(escape(row.getDescription())).append('\n');
        }
        return csv.toString();
    }


    @Transactional(readOnly = true)
    public byte[] pdf(String email, LocalDate from, LocalDate to) {
        validateRange(from, to);
        UUID userId = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)).getId();
        Map<UUID, String> walletNames = accounts.findAllByUserIdOrderByCreatedAtAsc(userId).stream()
                .collect(Collectors.toMap(WalletAccountEntity::getId, WalletAccountEntity::getName));
        var rows = ledger.findAllByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                userId, from.atStartOfDay(ZoneOffset.UTC).toInstant(),
                to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            PDPageContentStream stream = new PDPageContentStream(document, page);
            float y = 790;
            stream.beginText();
            stream.setFont(bold, 16);
            stream.newLineAtOffset(48, y);
            stream.showText("PaySplit wallet statement");
            stream.endText();
            y -= 24;
            stream.beginText();
            stream.setFont(regular, 9);
            stream.newLineAtOffset(48, y);
            stream.showText("Period: " + from + " to " + to + " | Currency: NGN");
            stream.endText();
            y -= 28;
            for (WalletLedgerEntryEntity row : rows) {
                if (y < 55) {
                    stream.close();
                    page = new PDPage(PDRectangle.A4);
                    document.addPage(page);
                    stream = new PDPageContentStream(document, page);
                    y = 790;
                }
                String wallet = walletNames.getOrDefault(row.getWalletAccountId(), "Wallet");
                String amount = BigDecimal.valueOf(row.getAmountMinor(), 2).toPlainString();
                String line = row.getCreatedAt().atZone(ZoneId.of("Africa/Lagos")).toLocalDateTime()
                        + " | " + wallet + " | " + row.getEntryType() + " | NGN " + amount;
                stream.beginText();
                stream.setFont(regular, 8);
                stream.newLineAtOffset(48, y);
                stream.showText(pdfSafe(line.length() > 112 ? line.substring(0, 112) : line));
                stream.endText();
                y -= 15;
                String description = row.getDescription();
                if (description != null && !description.isBlank()) {
                    stream.beginText();
                    stream.setFont(regular, 7);
                    stream.newLineAtOffset(58, y);
                    stream.showText(pdfSafe(description.length() > 105 ? description.substring(0, 105) : description));
                    stream.endText();
                    y -= 14;
                }
            }
            stream.close();
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to generate wallet statement PDF.", exception);
        }
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || to.isAfter(LocalDate.now(ZoneOffset.UTC))
                || from.plusDays(366).isBefore(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Choose a valid statement date range of no more than 366 days.");
        }
    }

    private String pdfSafe(String value) {
        return value.replaceAll("[^\\x20-\\x7E]", " ");
    }

    private String escape(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
