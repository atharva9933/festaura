package com.festaura.service;

import com.festaura.dao.ResultDAO;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Image;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.properties.HorizontalAlignment;
import com.itextpdf.layout.properties.TextAlignment;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Winner certificates (PDF) carrying a unique code that anyone can check with {@link #verify(String)}. */
public class CertificateService {

    /** Everything printed on a certificate. */
    public record CertData(String code, String holder, String college, String event, int position, String festName,
                           LocalDate date) {
    }

    private static final DeviceRgb PURPLE = new DeviceRgb(0x4C, 0x1D, 0x95);
    private static final DeviceRgb MUTED = new DeviceRgb(0x6B, 0x64, 0x80);
    /** No 0/O/1/I so codes survive being read out or retyped. */
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ResultDAO resultDAO;
    private final QrPassService qr;
    private final Path outputDir;

    public CertificateService() {
        this(new ResultDAO(), new QrPassService(), Paths.get(System.getProperty("user.home"), ".festaura", "certificates"));
    }

    public CertificateService(ResultDAO resultDAO, QrPassService qr, Path outputDir) {
        this.resultDAO = resultDAO;
        this.qr = qr;
        this.outputDir = outputDir;
    }

    /** e.g. FA-CERT-2026-K7M4Q9XB */
    public static String newCode(int year) {
        StringBuilder sb = new StringBuilder("FA-CERT-").append(year).append('-');
        for (int i = 0; i < 8; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    public static String ordinal(int position) {
        return switch (position) {
            case 1 -> "First";
            case 2 -> "Second";
            case 3 -> "Third";
            default -> "Position " + position;
        };
    }

    /** Creates the certificate for a declared winner, stores it on disk and in the certificates table. */
    public IssuedCertificate issue(ResultDAO.Winner w, String eventName, String festName) {
        LocalDate today = LocalDate.now();
        String code = newCode(today.getYear());
        byte[] pdf = render(new CertData(code, w.name(), w.college(), eventName, w.position(), festName, today),
                qr.png(payloadFor(code), 200));
        try {
            Files.createDirectories(outputDir);
            Path file = outputDir.resolve(code + ".pdf");
            Files.write(file, pdf);
            resultDAO.insertCertificate(w.resultId(), w.userId(), code, file.toString());
            return new IssuedCertificate(code, pdf, file);
        } catch (IOException e) {
            throw new IllegalStateException("Could not save the certificate: " + e.getMessage(), e);
        }
    }

    public record IssuedCertificate(String code, byte[] pdf, Path file) {
    }

    /** The certificate behind a code (as printed or typed, any case), or null when there is none. */
    public ResultDAO.CertificateInfo verify(String code) {
        if (code == null || code.isBlank()) return null;
        String text = code.trim();
        if (text.toUpperCase().startsWith("FACERT|")) text = text.substring("FACERT|".length());
        return resultDAO.findCertificate(text.toUpperCase());
    }

    static String payloadFor(String code) {
        return "FACERT|" + code;
    }

    /** Renders the certificate. Pure function of its input, unit-tested directly. */
    public static byte[] render(CertData d, byte[] qrPng) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfDocument pdf = new PdfDocument(new PdfWriter(out));
             Document doc = new Document(pdf, PageSize.A4.rotate())) {
            doc.setMargins(50, 60, 40, 60);
            doc.add(new Paragraph("FestAura").setFontSize(30).setBold().setFontColor(PURPLE)
                    .setTextAlignment(TextAlignment.CENTER).setMarginBottom(0));
            doc.add(new Paragraph(d.festName()).setFontSize(13).setFontColor(MUTED)
                    .setTextAlignment(TextAlignment.CENTER).setMarginTop(0));
            doc.add(new Paragraph("CERTIFICATE OF ACHIEVEMENT").setFontSize(22).setBold()
                    .setTextAlignment(TextAlignment.CENTER).setMarginTop(24));
            doc.add(new Paragraph("This is to certify that").setFontSize(13).setFontColor(MUTED)
                    .setTextAlignment(TextAlignment.CENTER).setMarginTop(14).setMarginBottom(2));
            doc.add(new Paragraph(d.holder()).setFontSize(32).setBold().setFontColor(PURPLE)
                    .setTextAlignment(TextAlignment.CENTER).setMarginTop(0).setMarginBottom(0));
            if (d.college() != null && !d.college().isBlank()) {
                doc.add(new Paragraph(d.college()).setFontSize(13).setFontColor(MUTED)
                        .setTextAlignment(TextAlignment.CENTER).setMarginTop(0));
            }
            doc.add(new Paragraph("secured " + ordinal(d.position()) + " place in").setFontSize(15)
                    .setTextAlignment(TextAlignment.CENTER).setMarginTop(14).setMarginBottom(2));
            doc.add(new Paragraph(d.event()).setFontSize(24).setBold()
                    .setTextAlignment(TextAlignment.CENTER).setMarginTop(0));
            doc.add(new Paragraph("Issued on " + d.date().format(DateTimeFormatter.ofPattern("d MMMM yyyy")))
                    .setFontSize(11).setFontColor(MUTED).setTextAlignment(TextAlignment.CENTER).setMarginTop(16));

            if (qrPng != null && qrPng.length > 0) {
                Image img = new Image(ImageDataFactory.create(qrPng));
                img.scaleToFit(70, 70);
                doc.add(img.setHorizontalAlignment(HorizontalAlignment.CENTER).setMarginTop(8));
            }
            doc.add(new Paragraph("Certificate ID: " + d.code()).setFontSize(10).setBold()
                    .setTextAlignment(TextAlignment.CENTER).setMarginBottom(0));
            doc.add(new Paragraph("Verify this certificate in FestAura (login screen > Verify a certificate).")
                    .setFontSize(8).setFontColor(MUTED).setTextAlignment(TextAlignment.CENTER).setMarginTop(0));
        }
        return out.toByteArray();
    }
}
