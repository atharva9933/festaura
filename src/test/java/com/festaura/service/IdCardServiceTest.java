package com.festaura.service;

import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdCardServiceTest {

    private static byte[] jpeg() throws Exception {
        BufferedImage img = new BufferedImage(200, 250, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, 200, 250);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    private static byte[] qr() {
        return new QrPassService("0123456789abcdef-card-secret".getBytes(StandardCharsets.UTF_8)).png("FA1|1|1|x", 200);
    }

    private static String text(byte[] pdf) throws Exception {
        try (PdfDocument doc = new PdfDocument(new PdfReader(new ByteArrayInputStream(pdf)))) {
            assertEquals(1, doc.getNumberOfPages(), "card must be a single page");
            return PdfTextExtractor.getTextFromPage(doc.getFirstPage());
        }
    }

    @Test
    void cardContainsIdentityEventsAndIsOnePage() throws Exception {
        var data = new IdCardService.CardData("FestAura 2026", "Asha Verma", "PICT Pune", "FA-000042",
                List.of("CodeBlitz", "Dance Off"), jpeg(), qr());
        byte[] pdf = IdCardService.render(data);

        assertTrue(new String(pdf, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF"));
        String t = text(pdf);
        assertTrue(t.contains("Asha Verma"), t);
        assertTrue(t.contains("PICT Pune"));
        assertTrue(t.contains("FA-000042"));
        assertTrue(t.contains("CodeBlitz") && t.contains("Dance Off"));
        assertTrue(t.contains("FestAura 2026"));
    }

    @Test
    void worksWithoutPhotoOrEvents() throws Exception {
        byte[] pdf = IdCardService.render(new IdCardService.CardData("FestAura", "No Photo", "-", "FA-000001",
                List.of(), null, qr()));
        String t = text(pdf);
        assertTrue(t.contains("No photo"));
        assertTrue(t.contains("None yet"));
    }

    @Test
    void corruptPhotoFallsBackInsteadOfFailing() throws Exception {
        byte[] pdf = IdCardService.render(new IdCardService.CardData("FestAura", "Bad Photo", "-", "FA-000002",
                List.of("X"), new byte[]{1, 2, 3, 4}, qr()));
        assertTrue(text(pdf).contains("Bad Photo"));
    }

    @Test
    void manyEventsAreCappedAndStillOnePage() throws Exception {
        List<String> many = IntStream.rangeClosed(1, 20).mapToObj(i -> "Event " + i).toList();
        byte[] pdf = IdCardService.render(new IdCardService.CardData("FestAura", "Busy", "-", "FA-000003",
                many, jpeg(), qr()));
        String t = text(pdf);
        assertTrue(t.contains("Event 5"));
        assertTrue(!t.contains("Event 6"));
        assertTrue(t.contains("+ 15 more"));
    }

    @Test
    void idNumberFormat() {
        assertEquals("FA-000042", IdCardService.idNumber(42));
        assertEquals("FA-123456", IdCardService.idNumber(123456));
    }
}
