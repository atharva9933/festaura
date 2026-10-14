package com.festaura.service;

import com.festaura.dao.CollegeDAO;
import com.festaura.dao.FaceEncodingDAO;
import com.festaura.dao.FestDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.model.College;
import com.festaura.model.Fest;
import com.festaura.model.Registration;
import com.festaura.model.User;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Image;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/** Feature 7: digital ID card (PDF) with photo, name, college, ID number, events and QR pass. */
public class IdCardService {

    private static final DeviceRgb PURPLE = new DeviceRgb(0x4C, 0x1D, 0x95);
    private static final DeviceRgb MUTED = new DeviceRgb(0x6B, 0x64, 0x80);
    private static final int MAX_EVENTS_SHOWN = 5;

    /** Everything printed on the card. */
    public record CardData(String festName, String name, String collegeName, String idNumber,
                           List<String> events, byte[] photo, byte[] qrPng) {
    }

    private final CollegeDAO collegeDAO;
    private final RegistrationDAO registrationDAO;
    private final FaceEncodingDAO faceDAO;
    private final FestDAO festDAO;
    private final QrPassService qr;
    private final Path outputDir;

    public IdCardService() {
        this(new CollegeDAO(), new RegistrationDAO(), new FaceEncodingDAO(), new FestDAO(), new QrPassService(),
                Paths.get(System.getProperty("user.home"), ".festaura", "idcards"));
    }

    public IdCardService(CollegeDAO collegeDAO, RegistrationDAO registrationDAO, FaceEncodingDAO faceDAO,
                         FestDAO festDAO, QrPassService qr, Path outputDir) {
        this.collegeDAO = collegeDAO;
        this.registrationDAO = registrationDAO;
        this.faceDAO = faceDAO;
        this.festDAO = festDAO;
        this.qr = qr;
        this.outputDir = outputDir;
    }

    public static String idNumber(int userId) {
        return String.format("FA-%06d", userId);
    }

    /** Builds the card for the participant from the database and writes it to disk; returns the file. */
    public Path generate(User participant) {
        CardData data = collect(participant);
        byte[] pdf = render(data);
        try {
            Files.createDirectories(outputDir);
            Path file = outputDir.resolve("idcard-" + participant.getUserId() + ".pdf");
            Files.write(file, pdf);
            return file;
        } catch (IOException e) {
            throw new IllegalStateException("Could not save the ID card: " + e.getMessage(), e);
        }
    }

    public CardData collect(User p) {
        String college = "-";
        if (p.getCollegeId() != null) {
            College c = collegeDAO.findById(p.getCollegeId());
            if (c != null) college = c.getCollegeName();
        }
        List<String> events = registrationDAO.findByUser(p.getUserId()).stream()
                .filter(Registration::isActive).map(Registration::getEventName).toList();
        List<Fest> fests = festDAO.findAll();
        String fest = fests.isEmpty() ? "FestAura" : fests.get(0).getFestName();
        return new CardData(fest, p.getFullName(), college, idNumber(p.getUserId()), events,
                readPhoto(faceDAO.findPhotoPath(p.getUserId())), qr.png(qr.payloadFor(p), 300));
    }

    private static byte[] readPhoto(String path) {
        if (path == null) return null;
        try {
            return Files.readAllBytes(Paths.get(path));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Renders the card to PDF bytes. Pure function of its input, so it is unit-tested directly. */
    public static byte[] render(CardData d) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfDocument pdf = new PdfDocument(new PdfWriter(out));
             Document doc = new Document(pdf, PageSize.A6)) {
            doc.setMargins(14, 14, 14, 14);

            doc.add(new Paragraph("FestAura").setFontSize(24).setBold().setFontColor(PURPLE)
                    .setTextAlignment(TextAlignment.CENTER).setMarginBottom(0));
            doc.add(new Paragraph(d.festName()).setFontSize(10).setFontColor(MUTED)
                    .setTextAlignment(TextAlignment.CENTER).setMarginTop(0));

            Table head = new Table(UnitValue.createPercentArray(new float[]{40, 60})).useAllAvailableWidth();
            Cell photoCell = new Cell().setBorder(Border.NO_BORDER);
            Image photo = image(d.photo(), 80, 95);
            if (photo != null) photoCell.add(photo); else photoCell.add(new Paragraph("No photo").setFontColor(MUTED));
            head.addCell(photoCell);
            Cell info = new Cell().setBorder(Border.NO_BORDER);
            info.add(new Paragraph(d.name()).setBold().setFontSize(14).setMarginBottom(2));
            info.add(new Paragraph(d.collegeName()).setFontSize(10).setFontColor(MUTED).setMarginBottom(6));
            info.add(new Paragraph("ID: " + d.idNumber()).setFontSize(11).setBold().setFontColor(PURPLE));
            head.addCell(info);
            doc.add(head);

            doc.add(new Paragraph("Registered events").setBold().setFontSize(10).setMarginTop(8).setMarginBottom(2));
            if (d.events().isEmpty()) {
                doc.add(new Paragraph("None yet").setFontSize(9).setFontColor(MUTED));
            } else {
                int shown = Math.min(d.events().size(), MAX_EVENTS_SHOWN);
                for (int i = 0; i < shown; i++) {
                    doc.add(new Paragraph("* " + d.events().get(i)).setFontSize(9).setMarginTop(0).setMarginBottom(0));
                }
                if (d.events().size() > shown) {
                    doc.add(new Paragraph("+ " + (d.events().size() - shown) + " more").setFontSize(9)
                            .setFontColor(MUTED));
                }
            }

            Image qr = image(d.qrPng(), 80, 80);
            if (qr != null) {
                doc.add(qr.setMarginTop(8).setHorizontalAlignment(com.itextpdf.layout.properties.HorizontalAlignment.CENTER));
            }
            doc.add(new Paragraph("Show this QR at the gate").setFontSize(8).setFontColor(MUTED)
                    .setTextAlignment(TextAlignment.CENTER));
        }
        return out.toByteArray();
    }

    private static Image image(byte[] bytes, float maxW, float maxH) {
        if (bytes == null || bytes.length == 0) return null;
        try {
            Image img = new Image(ImageDataFactory.create(bytes));
            img.scaleToFit(maxW, maxH);
            return img;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
